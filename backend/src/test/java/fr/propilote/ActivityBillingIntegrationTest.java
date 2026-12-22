package fr.propilote;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Journal des actions et abonnement. Stripe est remplacé par un serveur local. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches=".+")
class ActivityBillingIntegrationTest {
    private static final String ADMIN="exploitant-"+UUID.randomUUID()+"@example.test";
    private static final List<String> CALLS=Collections.synchronizedList(new ArrayList<>());
    private static volatile String subscription="";
    private static final HttpServer FAKE=fake();

    private static HttpServer fake(){
        try{
            HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            server.createContext("/",exchange->{
                String path=exchange.getRequestURI().getPath();
                CALLS.add(path+" "+java.net.URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8),StandardCharsets.UTF_8));
                byte[] bytes=(path.startsWith("/v1/subscriptions/")?subscription:"{\"url\":\"https://stripe.example/pay\"}").getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
            });
            server.start();return server;
        }catch(IOException ex){throw new IllegalStateException(ex);}
    }
    @AfterAll static void stop(){FAKE.stop(0);}

    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry){
        registry.add("spring.datasource.url",()->System.getenv("TEST_DB_URL"));
        registry.add("spring.datasource.username",()->System.getenv("TEST_DB_USER"));
        registry.add("spring.datasource.password",()->System.getenv().getOrDefault("TEST_DB_PASSWORD",""));
        registry.add("app.outbox-delay-ms",()->"3600000");
        registry.add("app.platform-admin-emails",()->ADMIN);
        registry.add("app.stripe.secret-key",()->"sk_test");
        registry.add("app.stripe.webhook-secret",()->"whsec_test");
        registry.add("app.stripe.price-id",()->"price_test");
        registry.add("app.stripe.api-url",()->"http://127.0.0.1:"+FAKE.getAddress().getPort());
    }
    @Autowired MockMvc mvc;@Autowired JdbcTemplate db;@Autowired ActivityController controller;
    private final ObjectMapper json=new ObjectMapper();
    private static int clientAddress;

    private record Owner(String token,UUID org) {}

    private String raw(MockHttpServletRequestBuilder request,int expected) throws Exception {
        String address="10.1."+(clientAddress/250)+"."+(clientAddress++%250+1);
        return mvc.perform(request.with(r->{r.setRemoteAddr(address);return r;})).andExpect(status().is(expected)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }
    private JsonNode call(MockHttpServletRequestBuilder request,int expected) throws Exception {
        String body=raw(request,expected);
        return body.startsWith("{")||body.startsWith("[")?json.readTree(body):json.nullNode();
    }
    private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request,String content){return request.contentType(MediaType.APPLICATION_JSON).content(content);}
    private static MockHttpServletRequestBuilder as(Owner owner,MockHttpServletRequestBuilder request){return request.header("Authorization","Bearer "+owner.token());}
    private Owner owner(String email) throws Exception {
        JsonNode session=call(body(post("/api/auth/register"),"{\"organizationName\":\"Atelier Journal\",\"displayName\":\"Patron\",\"email\":\""+email+"\",\"password\":\"mot-de-passe-long\"}"),200);
        return new Owner(session.get("accessToken").asText(),UUID.fromString(session.get("organizationId").asText()));
    }
    private Owner owner() throws Exception {return owner(UUID.randomUUID()+"@example.test");}

    @Test void proAndClientActionsAreFilteredAndKeptPerCompany() throws Exception {
        Owner artisan=owner(),other=owner();
        call(body(as(artisan,put("/api/admin/features/APPOINTMENTS")),"{\"enabled\":true}"),200);
        String slug=call(body(as(artisan,put("/api/availability")),"{\"enabled\":true,\"trades\":[\"Plombier\"],\"slotMinutes\":60,\"minNoticeHours\":24,\"rules\":[{\"weekday\":1,\"start\":\"09:00\",\"end\":\"18:00\"},{\"weekday\":3,\"start\":\"09:00\",\"end\":\"18:00\"}],\"closedDays\":[],\"listed\":false,\"radiusKm\":20}"),200).get("slug").asText();
        String slot=call(get("/api/public/booking/"+slug),200).get("slots").get(0).get("startsAt").asText();
        call(body(post("/api/public/booking/"+slug),"{\"startsAt\":\""+slot+"\",\"name\":\"=Camille Durand\",\"email\":\"c@example.test\",\"phone\":\"06 00 00 00 00\",\"address\":\"12 rue Exemple\",\"postcode\":\"69003\",\"city\":\"Lyon\",\"description\":\"Fuite\"}"),200);
        call(body(as(artisan,post("/api/customers")),"{}"),400);

        JsonNode all=call(as(artisan,get("/api/admin/log")),200);
        assertFalse(all.get("platform").asBoolean());
        assertEquals(4,all.get("total").asInt(),"inscription, module, disponibilités et demande ; pas l'échec ni les lectures");
        JsonNode client=call(as(artisan,get("/api/admin/log").param("actor","CLIENT")),200);
        assertEquals(1,client.get("total").asInt());
        assertEquals("Demande de rendez-vous",client.get("entries").get(0).get("label").asText());
        assertEquals("=Camille Durand",client.get("entries").get(0).get("actor").asText());
        assertEquals(3,call(as(artisan,get("/api/admin/log").param("actor","PRO")),200).get("total").asInt());
        assertEquals(1,call(as(artisan,get("/api/admin/log").param("feature","ADMIN")),200).get("total").asInt());
        assertEquals(0,call(as(artisan,get("/api/admin/log").param("to","2000-01-01")),200).get("total").asInt());
        String csv=raw(as(artisan,get("/api/admin/log/export").param("actor","CLIENT")),200);
        assertTrue(csv.contains("Client;\"'=Camille Durand\";"),csv);

        assertEquals(1,call(as(other,get("/api/admin/log")),200).get("total").asInt());
        call(as(other,get("/api/admin/log").param("all","true")),403);
        call(as(other,get("/api/admin/companies")),403);
        call(get("/api/admin/log"),403);
    }

    @Test void platformAdminSeesEverythingWithoutClientNames() throws Exception {
        Owner admin=owner(ADMIN);
        call(as(admin,get("/api/admin/log").param("all","true")),403);// droit donné au démarrage seulement
        controller.run(new DefaultApplicationArguments());
        Cookie cookie=mvc.perform(body(post("/api/client/register"),"{\"name\":\"Nom Secret\",\"email\":\""+UUID.randomUUID()+"@example.test\",\"password\":\"mot-de-passe-long\"}")
                .with(r->{r.setRemoteAddr("10.8.8.8");return r;})).andExpect(status().isOk()).andReturn().getResponse().getCookie("client_session");
        call(post("/api/client/logout").cookie(cookie),200);
        JsonNode log=call(as(admin,get("/api/admin/log").param("all","true").param("feature","ACCOUNT").param("actor","CLIENT")),200);
        assertTrue(log.get("platform").asBoolean());
        assertEquals("Déconnexion",log.get("entries").get(0).get("label").asText());
        assertEquals("Particulier",log.get("entries").get(0).get("actor").asText());
        assertTrue(call(as(admin,get("/api/admin/companies")),200).size()>0);
    }

    private MockHttpServletRequestBuilder webhook(String payload,String secret,long time) throws Exception {
        Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
        String signature=HexFormat.of().formatHex(mac.doFinal((time+"."+payload).getBytes(StandardCharsets.UTF_8)));
        return body(post("/api/public/stripe/webhook"),payload).header("Stripe-Signature","t="+time+",v1="+signature);
    }
    private String subscription(String id,String status,UUID org){
        return "{\"id\":\""+id+"\",\"customer\":\"cus_"+org.toString().substring(0,8)+"\",\"status\":\""+status+"\",\"metadata\":{\"organization_id\":\""+org+"\"},\"items\":{\"data\":[{\"current_period_end\":1900000000}]}}";
    }

    @Test void subscriptionFollowsSignedStripeEventsOnly() throws Exception {
        Owner artisan=owner();
        assertTrue(call(as(artisan,get("/api/billing")),200).get("configured").asBoolean());
        call(as(artisan,post("/api/billing/portal")),409);
        assertEquals("https://stripe.example/pay",call(as(artisan,post("/api/billing/checkout")),200).get("url").asText());
        assertTrue(CALLS.stream().anyMatch(c->c.startsWith("/v1/checkout/sessions")&&c.contains("line_items[0][price]=price_test")&&c.contains("client_reference_id="+artisan.org())));

        String id="sub_"+artisan.org().toString().substring(0,8);
        String event="{\"type\":\"customer.subscription.created\",\"data\":{\"object\":{\"id\":\""+id+"\"}}}";
        subscription=subscription(id,"active",artisan.org());
        long now=Instant.now().getEpochSecond();
        call(webhook(event,"mauvais",now),400);
        call(webhook(event,"whsec_test",now-3600),400);
        call(body(post("/api/public/stripe/webhook"),event),400);
        assertTrue(call(as(artisan,get("/api/billing")),200).get("status").isNull());
        call(webhook(event,"whsec_test",now),200);
        JsonNode billing=call(as(artisan,get("/api/billing")),200);
        assertEquals("active",billing.get("status").asText());
        assertTrue(billing.get("manageable").asBoolean());
        call(as(artisan,post("/api/billing/checkout")),409);
        call(as(artisan,post("/api/billing/portal")),200);

        // Un ancien abonnement résilié n'écrase pas l'abonnement en cours.
        subscription=subscription("sub_ancien","canceled",artisan.org());
        call(webhook(event.replace(id,"sub_ancien"),"whsec_test",now),200);
        assertEquals("active",call(as(artisan,get("/api/billing")),200).get("status").asText());
        assertEquals(1,call(as(artisan,get("/api/admin/log").param("actor","SYSTEM").param("feature","BILLING")),200).get("total").asInt());
        assertEquals(0,db.queryForObject("SELECT count(*) FROM activity_log WHERE action LIKE '%webhook%'",Integer.class));
    }
}
