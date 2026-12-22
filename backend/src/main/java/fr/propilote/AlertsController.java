package fr.propilote;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Réglages des alertes de l'artisan : canaux, notifications du téléphone et agendas. */
@RestController
public class AlertsController {
    public record Preferences(boolean email,boolean push,boolean sms,boolean clientSms,@Size(max=40) String smsPhone) {}
    public record Calendar(String provider,boolean configured,boolean connected,String error) {}
    public record Alerts(Preferences preferences,boolean emailConfigured,boolean smsConfigured,String pushPublicKey,String feedUrl,List<Calendar> calendars) {}
    public record Subscription(@NotBlank @Size(max=1000) String endpoint) {}
    private static final List<String> PUSH_HOSTS=List.of("fcm.googleapis.com",".push.apple.com",".push.services.mozilla.com",".notify.windows.com");
    private static final String STATE_COOKIE="calendar_state";
    private final JdbcTemplate db;private final NotificationService notifications;private final CalendarService calendars;private final PushKeys push;
    private final String origin;private final boolean secure;private final Algorithm stateKey;
    AlertsController(JdbcTemplate db,NotificationService notifications,CalendarService calendars,PushKeys push,
                     @Value("${app.frontend-origin}") String origin,@Value("${app.cookie-secure}") boolean secure,@Value("${app.jwt-secret}") String secret){
        this.db=db;this.notifications=notifications;this.calendars=calendars;this.push=push;this.origin=origin;this.secure=secure;
        this.stateKey=Algorithm.HMAC256("calendar-state:"+secret);
    }
    private SecurityConfig.Principal owner(){
        var principal=SecurityConfig.current();
        if(!"OWNER".equals(principal.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès réservé au propriétaire");
        return principal;
    }

    @GetMapping("/api/alerts") public Alerts get(){
        UUID org=owner().organizationId();
        var prefs=db.queryForObject("SELECT notify_email,notify_push,notify_sms,notify_client_sms,sms_phone FROM organizations WHERE id=?",(rs,n)->new Preferences(rs.getBoolean(1),rs.getBoolean(2),rs.getBoolean(3),rs.getBoolean(4),rs.getString(5)),org);
        String feed=db.queryForObject("SELECT calendar_feed_token FROM organizations WHERE id=?",String.class,org);
        var list=CalendarService.PROVIDERS.stream().map(provider->{
            var row=db.queryForList("SELECT last_error FROM calendar_connections WHERE organization_id=? AND provider=?",org,provider);
            return new Calendar(provider,calendars.configured(provider),!row.isEmpty(),row.isEmpty()?null:(String)row.getFirst().get("last_error"));
        }).toList();
        return new Alerts(prefs,notifications.emailConfigured(),notifications.smsConfigured(),push.publicKey(),feed==null?null:origin+"/api/public/calendar/"+feed+".ics",list);
    }
    @PutMapping("/api/alerts") @Transactional public Alerts save(@Valid @RequestBody Preferences p){
        UUID org=owner().organizationId();
        String phone=p.smsPhone()==null||p.smsPhone().isBlank()?null:p.smsPhone().trim();
        if(p.sms()&&phone==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Indiquez le numéro qui recevra les SMS");
        db.update("UPDATE organizations SET notify_email=?,notify_push=?,notify_sms=?,notify_client_sms=?,sms_phone=? WHERE id=?",p.email(),p.push(),p.sms(),p.clientSms(),phone,org);
        return get();
    }
    @PostMapping("/api/alerts/test") @Transactional public void test(){
        notifications.queueForOwners(owner().organizationId(),"Alerte de test ProPilote","Si vous lisez ce message, vos alertes fonctionnent.",null);
    }

    @PostMapping("/api/alerts/push") @Transactional public void subscribe(@Valid @RequestBody Subscription body){
        var user=SecurityConfig.current();
        // Seuls les relais des navigateurs sont acceptés : le serveur ne doit pas appeler une adresse arbitraire.
        URI uri;
        try{uri=URI.create(body.endpoint());}catch(IllegalArgumentException ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Abonnement invalide");}
        String host=uri.getHost();
        if(!"https".equals(uri.getScheme())||host==null||uri.getPort()!=-1||PUSH_HOSTS.stream().noneMatch(h->h.startsWith(".")?host.endsWith(h):host.equals(h)))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Abonnement invalide");
        db.update("INSERT INTO push_subscriptions(endpoint,organization_id,user_id) VALUES (?,?,?) ON CONFLICT (endpoint) DO UPDATE SET organization_id=excluded.organization_id,user_id=excluded.user_id",body.endpoint(),user.organizationId(),user.userId());
    }

    /** Lien d'abonnement en lecture seule pour tout agenda. Le régénérer coupe l'ancien. */
    @PostMapping("/api/alerts/feed") @Transactional public Alerts newFeed(){
        db.update("UPDATE organizations SET calendar_feed_token=? WHERE id=?",Tokens.random(),owner().organizationId());
        return get();
    }
    @GetMapping(value="/api/public/calendar/{token}.ics",produces="text/calendar;charset=UTF-8")
    public String feed(@PathVariable String token){
        var org=db.queryForList("SELECT id FROM organizations WHERE calendar_feed_token=?",UUID.class,token);
        if(org.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Agenda introuvable");
        var events=db.query("SELECT a.id,a.starts_at,a.ends_at,c.name,concat_ws(', ',a.address,nullif(concat_ws(' ',a.postcode,a.city),'')) FROM appointments a JOIN customers c ON c.id=a.customer_id AND c.organization_id=a.organization_id WHERE a.organization_id=? AND a.status<>'CANCELLED' AND a.starts_at>now()-interval '30 days' AND a.starts_at<now()+interval '180 days' ORDER BY a.starts_at LIMIT 500",
                (rs,n)->NotificationService.event(rs.getObject(1,UUID.class),rs.getObject(2,java.time.OffsetDateTime.class).toInstant(),rs.getObject(3,java.time.OffsetDateTime.class).toInstant(),"Intervention : "+rs.getString(4),rs.getString(5)),org.getFirst());
        return "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//ProPilote//FR\r\n"+events.stream().map(e->e+"\r\n").reduce("",String::concat)+"END:VCALENDAR\r\n";
    }

    @PostMapping("/api/calendar/{provider}/connect") public java.util.Map<String,String> connect(@PathVariable String provider,HttpServletResponse response){
        UUID org=owner().organizationId();
        if(!CalendarService.PROVIDERS.contains(provider)||!calendars.configured(provider))throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED,"Agenda non configuré sur ce serveur");
        String nonce=Tokens.random();
        String state=JWT.create().withClaim("org",org.toString()).withClaim("provider",provider).withClaim("nonce",Tokens.hash(nonce)).withExpiresAt(Instant.now().plusSeconds(600)).sign(stateKey);
        cookie(response,nonce,Duration.ofMinutes(10));
        return java.util.Map.of("url",calendars.authorizationUrl(provider,state).toString());
    }
    // Le cookie lie le retour au navigateur qui a lancé la connexion : un lien forgé ne peut pas rattacher un agenda.
    @GetMapping("/api/public/calendar/callback") public ResponseEntity<Void> callback(@RequestParam(required=false) String code,@RequestParam(required=false) String state,HttpServletRequest request,HttpServletResponse response){
        String result="error";
        try{
            var decoded=JWT.require(stateKey).build().verify(state);
            String nonce=Arrays.stream(request.getCookies()).filter(c->c.getName().equals(STATE_COOKIE)).findFirst().orElseThrow().getValue();
            if(code!=null&&Tokens.hash(nonce).equals(decoded.getClaim("nonce").asString())){
                calendars.connect(UUID.fromString(decoded.getClaim("org").asString()),decoded.getClaim("provider").asString(),code);
                result="connected";
            }
        }catch(Exception ex){result="error";}
        cookie(response,"",Duration.ZERO);
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION,origin+"/alerts?calendar="+result).build();
    }
    @DeleteMapping("/api/calendar/{provider}") @Transactional public Alerts disconnect(@PathVariable String provider){
        calendars.disconnect(owner().organizationId(),provider);return get();
    }
    private void cookie(HttpServletResponse response,String value,Duration age){
        // Lax : le navigateur doit renvoyer ce cookie au retour depuis Google ou Microsoft.
        response.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from(STATE_COOKIE,value).httpOnly(true).secure(secure).sameSite("Lax").path("/api/public/calendar").maxAge(age).build().toString());
    }
}
