package fr.propilote;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Abonnement de l'artisan à ProPilote, avec Stripe. La saisie de la carte se fait sur les pages de Stripe :
 * aucune donnée bancaire ne passe par ce serveur. Aucune fonction n'est bloquée sans abonnement.
 */
@RestController
public class BillingController {
    private static final List<String> RUNNING=List.of("active","trialing","past_due","unpaid","incomplete","paused");
    public record Billing(boolean configured,String status,OffsetDateTime periodEnd,boolean manageable) {}
    public record Redirect(String url) {}

    private final JdbcTemplate db;private final ActivityLog activity;private final RestClient http=RestClient.create();private final ObjectMapper json=new ObjectMapper();
    private final String secretKey,webhookSecret,priceId,api,origin;
    BillingController(JdbcTemplate db,ActivityLog activity,@Value("${app.stripe.secret-key:}") String secretKey,@Value("${app.stripe.webhook-secret:}") String webhookSecret,
            @Value("${app.stripe.price-id:}") String priceId,@Value("${app.stripe.api-url}") String api,@Value("${app.frontend-origin}") String origin){
        this.db=db;this.activity=activity;this.secretKey=secretKey;this.webhookSecret=webhookSecret;this.priceId=priceId;this.api=api;this.origin=origin;
    }
    private boolean configured(){return !secretKey.isBlank()&&!webhookSecret.isBlank()&&!priceId.isBlank();}

    private UUID owner(){
        var principal=SecurityConfig.current();
        if(!"OWNER".equals(principal.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès réservé au propriétaire");
        return principal.organizationId();
    }

    @GetMapping("/api/billing") public Billing billing(){
        return db.queryForObject("SELECT subscription_status,subscription_period_end,stripe_customer_id FROM organizations WHERE id=?",
                (rs,n)->new Billing(configured(),rs.getString(1),rs.getObject(2,OffsetDateTime.class),rs.getString(3)!=null),owner());
    }

    @PostMapping("/api/billing/checkout") public Redirect checkout(){
        UUID org=owner();requireConfigured();
        var row=db.queryForMap("SELECT stripe_customer_id,subscription_status FROM organizations WHERE id=?",org);
        String status=(String)row.get("subscription_status"),customer=(String)row.get("stripe_customer_id");
        if(status!=null&&RUNNING.contains(status))throw new ResponseStatusException(HttpStatus.CONFLICT,"Un abonnement existe déjà");
        var form=new LinkedMultiValueMap<String,String>();
        form.add("mode","subscription");
        form.add("line_items[0][price]",priceId);
        form.add("line_items[0][quantity]","1");
        form.add("client_reference_id",org.toString());
        form.add("subscription_data[metadata][organization_id]",org.toString());
        form.add("success_url",origin+"/settings?billing=success");
        form.add("cancel_url",origin+"/settings?billing=cancel");
        if(customer!=null)form.add("customer",customer);
        else form.add("customer_email",db.queryForObject("SELECT email FROM users WHERE id=?",String.class,SecurityConfig.current().userId()));
        return new Redirect(post("/v1/checkout/sessions",form).path("url").asText());
    }

    @PostMapping("/api/billing/portal") public Redirect portal(){
        UUID org=owner();requireConfigured();
        String customer=db.queryForObject("SELECT stripe_customer_id FROM organizations WHERE id=?",String.class,org);
        if(customer==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"Aucun abonnement");
        var form=new LinkedMultiValueMap<String,String>();
        form.add("customer",customer);form.add("return_url",origin+"/settings");
        return new Redirect(post("/v1/billing_portal/sessions",form).path("url").asText());
    }

    @PostMapping("/api/public/stripe/webhook") @Transactional
    public void webhook(@RequestBody byte[] payload,@RequestHeader(name="Stripe-Signature",required=false) String signature) throws IOException {
        requireConfigured();
        if(!signed(payload,signature))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Signature invalide");
        JsonNode event=json.readTree(payload),object=event.path("data").path("object");
        String type=event.path("type").asText();
        String subscription=type.startsWith("customer.subscription.")?object.path("id").asText()
                :type.equals("checkout.session.completed")?object.path("subscription").asText(""):"";
        if(subscription.matches("[A-Za-z0-9_]+"))refresh(subscription);
    }

    /** Les événements peuvent arriver dans le désordre : on relit toujours l'état actuel chez Stripe. */
    private void refresh(String id){
        JsonNode sub=call(()->http.get().uri(api+"/v1/subscriptions/"+id).header("Authorization","Bearer "+secretKey).retrieve().body(String.class));
        String customer=sub.path("customer").asText(""),status=sub.path("status").asText(""),reference=sub.path("metadata").path("organization_id").asText("");
        var rows=reference.matches("[0-9a-f-]{36}")?db.queryForList("SELECT id FROM organizations WHERE id=?::uuid FOR UPDATE",UUID.class,reference)
                :db.queryForList("SELECT id FROM organizations WHERE stripe_customer_id=? FOR UPDATE",UUID.class,customer);
        if(rows.isEmpty()){LoggerFactory.getLogger(BillingController.class).warn("Abonnement Stripe sans entreprise : {}",id);return;}
        long end=sub.path("current_period_end").asLong(sub.path("items").path("data").path(0).path("current_period_end").asLong(0));
        // Un ancien abonnement résilié ne doit pas écraser le nouveau.
        int changed=db.update("UPDATE organizations SET stripe_customer_id=?,stripe_subscription_id=?,subscription_status=?,subscription_period_end=? WHERE id=? AND (stripe_subscription_id IS NULL OR stripe_subscription_id=? OR ? IN ('active','trialing'))",
                customer,id,status,end==0?null:Instant.ofEpochSecond(end).atOffset(ZoneOffset.UTC),rows.getFirst(),id,status);
        if(changed>0)activity.system(rows.getFirst(),"SYSTEM subscription",null);
    }

    private boolean signed(byte[] payload,String header){
        if(header==null)return false;
        String time=null;List<String> signatures=new java.util.ArrayList<>();
        for(String part:header.split(",")){
            if(part.startsWith("t="))time=part.substring(2);
            else if(part.startsWith("v1="))signatures.add(part.substring(3));
        }
        if(time==null||!time.matches("\\d{1,12}")||Math.abs(Instant.now().getEpochSecond()-Long.parseLong(time))>300)return false;
        try{
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            mac.update((time+".").getBytes(StandardCharsets.UTF_8));
            byte[] expected=HexFormat.of().formatHex(mac.doFinal(payload)).getBytes(StandardCharsets.UTF_8);
            return signatures.stream().anyMatch(s->MessageDigest.isEqual(expected,s.getBytes(StandardCharsets.UTF_8)));
        }catch(GeneralSecurityException ex){throw new IllegalStateException(ex);}
    }

    private void requireConfigured(){if(!configured())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Paiement non configuré");}
    private JsonNode post(String path,MultiValueMap<String,String> form){
        return call(()->http.post().uri(api+path).header("Authorization","Bearer "+secretKey).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(String.class));
    }
    private JsonNode call(java.util.function.Supplier<String> request){
        try{return json.readTree(request.get());}
        catch(RestClientException|IOException ex){
            LoggerFactory.getLogger(BillingController.class).warn("Appel Stripe en échec : {}",ex.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Le service de paiement ne répond pas");
        }
    }
}
