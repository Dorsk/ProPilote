package fr.propilote;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Annuaire, comptes particuliers, avis, alertes et agendas. Google et le service SMS sont remplacés par un serveur local. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches=".+")
class FullBookingIntegrationTest {
    private static final List<String> CALLS=Collections.synchronizedList(new ArrayList<>());
    private static volatile String busy="[]";
    private static final HttpServer FAKE=fake();

    private static HttpServer fake(){
        try{
            HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            server.createContext("/",exchange->{
                String path=exchange.getRequestURI().getPath();
                CALLS.add(exchange.getRequestMethod()+" "+path+" "+new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
                String body=path.equals("/token")?"{\"access_token\":\"a\",\"refresh_token\":\"r\"}"
                        :path.equals("/freeBusy")?"{\"calendars\":{\"primary\":{\"busy\":"+busy+"}}}":"{\"id\":\"evt-1\"}";
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type","application/json");
                exchange.sendResponseHeaders(200,bytes.length);exchange.getResponseBody().write(bytes);exchange.close();
            });
            server.start();return server;
        }catch(IOException ex){throw new IllegalStateException(ex);}
    }
    @AfterAll static void stop(){FAKE.stop(0);}

    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry){
        String url="http://127.0.0.1:"+FAKE.getAddress().getPort();
        registry.add("spring.datasource.url",()->System.getenv("TEST_DB_URL"));
        registry.add("spring.datasource.username",()->System.getenv("TEST_DB_USER"));
        registry.add("spring.datasource.password",()->System.getenv().getOrDefault("TEST_DB_PASSWORD",""));
        registry.add("app.upload-dir",()->"target/test-uploads");
        registry.add("app.outbox-delay-ms",()->"3600000");
        registry.add("app.sms.api-key",()->"test-key");
        registry.add("app.sms.url",()->url+"/sms");
        registry.add("app.calendar.google.client-id",()->"id");
        registry.add("app.calendar.google.client-secret",()->"secret");
        registry.add("app.calendar.google.token-url",()->url+"/token");
        registry.add("app.calendar.google.api-url",()->url);
    }
    @Autowired MockMvc mvc;@Autowired JdbcTemplate db;
    @Autowired CalendarService calendars;@Autowired NotificationService notifications;@Autowired BookingService bookings;
    private final ObjectMapper json=new ObjectMapper();
    private static int clientAddress;

    private record Artisan(String token,String slug,UUID org) {}

    @BeforeEach void reset(){busy="[]";CALLS.clear();}

    // Chaque requête vient d'une adresse différente : la limitation de débit n'est pas le sujet de ces tests.
    private JsonNode call(MockHttpServletRequestBuilder request,int expected) throws Exception {
        String address="10.0."+(clientAddress/250)+"."+(clientAddress++%250+1);
        var response=mvc.perform(request.with(r->{r.setRemoteAddr(address);return r;})).andExpect(status().is(expected)).andReturn().getResponse();
        String body=response.getContentAsString(StandardCharsets.UTF_8);
        return body.startsWith("{")||body.startsWith("[")?json.readTree(body):json.nullNode();
    }
    private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request,String content){return request.contentType(MediaType.APPLICATION_JSON).content(content);}
    private static MockHttpServletRequestBuilder as(Artisan artisan,MockHttpServletRequestBuilder request){return request.header("Authorization","Bearer "+artisan.token());}

    private Artisan artisan(String trade,double latitude) throws Exception {
        String email=UUID.randomUUID()+"@example.test";
        JsonNode session=call(body(post("/api/auth/register"),"{\"organizationName\":\"Atelier Test\",\"displayName\":\"Patron\",\"email\":\""+email+"\",\"password\":\"mot-de-passe-long\"}"),200);
        Artisan draft=new Artisan(session.get("accessToken").asText(),null,UUID.fromString(session.get("organizationId").asText()));
        call(body(as(draft,put("/api/admin/features/APPOINTMENTS")),"{\"enabled\":true}"),200);
        call(body(as(draft,put("/api/admin/profile")),"{\"name\":\"Atelier Test\",\"siret\":\"12345678900012\",\"quoteValidityDays\":30}"),200);
        StringBuilder rules=new StringBuilder();
        for(int day=1;day<=7;day++)rules.append(day>1?",":"").append("{\"weekday\":").append(day).append(",\"start\":\"09:00\",\"end\":\"18:00\"}");
        JsonNode saved=call(body(as(draft,put("/api/availability")),"{\"enabled\":true,\"trades\":[\""+trade+"\"],\"slotMinutes\":60,\"minNoticeHours\":24,\"rules\":["+rules+"],\"closedDays\":[],\"listed\":true,\"latitude\":"+latitude+",\"longitude\":4.85,\"radiusKm\":20}"),200);
        return new Artisan(draft.token(),saved.get("slug").asText(),draft.org());
    }
    private JsonNode slots(Artisan artisan) throws Exception {return call(get("/api/public/booking/"+artisan.slug()),200).get("slots");}
    private String bookingBody(String startsAt){
        return "{\"startsAt\":\""+startsAt+"\",\"name\":\"Camille Durand\",\"email\":\""+UUID.randomUUID()+"@example.test\",\"phone\":\"06 00 00 00 00\",\"address\":\"12 rue Exemple\",\"postcode\":\"69003\",\"city\":\"Lyon\",\"description\":\"Fuite\"}";
    }
    private String book(Artisan artisan,int slot) throws Exception {
        return call(body(post("/api/public/booking/"+artisan.slug()),bookingBody(slots(artisan).get(slot).get("startsAt").asText())),200).get("token").asText();
    }
    private String bookingId(Artisan artisan) throws Exception {return call(as(artisan,get("/api/bookings")),200).get(0).get("id").asText();}

    @Test void directoryOnlyReturnsMatchingTradeAndArea() throws Exception {
        double here=-40+Math.random();// zone isolée des autres données de test
        Artisan plumber=artisan("Plombier",here);artisan("Maçon",here);artisan("Plombier",here+2);
        JsonNode found=call(get("/api/public/directory").param("trade","Plombier").param("lat",""+here).param("lon","4.85"),200);
        assertEquals(1,found.size());
        assertEquals(plumber.slug(),found.get(0).get("slug").asText());
        assertEquals(Math.round(here*100)/100.0,found.get(0).get("latitude").asDouble(),"position publique arrondie");
        call(get("/api/public/directory").param("trade","Inconnu").param("lat","0").param("lon","0"),400);
    }

    @Test void clientAccountOnlySeesItsOwnBookings() throws Exception {
        Artisan artisan=artisan("Plombier",45);
        Cookie[] sessions=new Cookie[2];
        for(int i=0;i<2;i++){
            sessions[i]=mvc.perform(body(post("/api/client/register"),"{\"name\":\"Client\",\"email\":\""+UUID.randomUUID()+"@example.test\",\"password\":\"mot-de-passe-long\"}")
                    .with(r->{r.setRemoteAddr("10.9.9.9");return r;})).andExpect(status().isOk()).andReturn().getResponse().getCookie("client_session");
        }
        call(body(post("/api/public/booking/"+artisan.slug()).cookie(sessions[0]),bookingBody(slots(artisan).get(0).get("startsAt").asText())),200);
        JsonNode mine=call(get("/api/client/bookings").cookie(sessions[0]),200);
        assertEquals(1,mine.size());
        String id=mine.get(0).get("id").asText();
        assertEquals(0,call(get("/api/client/bookings").cookie(sessions[1]),200).size());
        call(get("/api/public/bookings/"+id).cookie(sessions[1]),404);
        call(get("/api/public/bookings/"+id),404);
        call(get("/api/public/bookings/"+id).cookie(sessions[0]),200);
        call(get("/api/client/bookings"),401);
        call(get("/api/bookings").cookie(sessions[0]),403);
        call(delete("/api/client/me").cookie(sessions[0]),200);
        call(get("/api/client/bookings").cookie(sessions[0]),401);
    }

    @Test void proposalRescheduleReminderAndReview() throws Exception {
        Artisan artisan=artisan("Peintre",45);
        String token=book(artisan,0),id=bookingId(artisan);
        String other=slots(artisan).get(3).get("startsAt").asText();
        assertEquals("PROPOSED",call(body(as(artisan,post("/api/bookings/"+id+"/propose")),"{\"startsAt\":\""+other+"\"}"),200).get("status").asText());
        assertEquals("ACCEPTED",call(post("/api/public/bookings/"+token+"/confirm"),200).get("status").asText());
        call(post("/api/public/bookings/"+token+"/confirm"),409);
        String later=slots(artisan).get(5).get("startsAt").asText();
        assertEquals("PENDING",call(body(post("/api/public/bookings/"+token+"/reschedule"),"{\"startsAt\":\""+later+"\"}"),200).get("status").asText());
        assertEquals(0,db.queryForObject("SELECT count(*) FROM appointments WHERE organization_id=? AND status<>'CANCELLED'",Integer.class,artisan.org()));

        call(as(artisan,post("/api/bookings/"+id+"/accept")),200);
        call(body(post("/api/public/bookings/"+token+"/review"),"{\"rating\":5}"),409);
        db.update("UPDATE bookings SET starts_at=now()+interval '2 hours',ends_at=now()+interval '3 hours' WHERE organization_id=?",artisan.org());
        bookings.remind();bookings.remind();
        assertEquals(1,db.queryForObject("SELECT count(*) FROM notification_outbox WHERE organization_id=? AND subject='Rappel de votre rendez-vous'",Integer.class,artisan.org()));
        db.update("UPDATE bookings SET starts_at=now()-interval '3 hours',ends_at=now()-interval '2 hours' WHERE organization_id=?",artisan.org());
        assertEquals(5,call(body(post("/api/public/bookings/"+token+"/review"),"{\"rating\":5,\"comment\":\"Parfait\"}"),200).get("rating").asInt());
        call(body(post("/api/public/bookings/"+token+"/review"),"{\"rating\":1}"),409);
        JsonNode page=call(get("/api/public/booking/"+artisan.slug()),200);
        assertEquals(1,page.get("reviewCount").asInt());
        assertEquals("Camille",page.get("reviews").get(0).get("author").asText());
    }

    @Test void photosAreLimitedAndPrivateToTheArtisan() throws Exception {
        Artisan artisan=artisan("Couvreur",45),stranger=artisan("Couvreur",45);
        String token=book(artisan,0),id=bookingId(artisan);
        var image=new ByteArrayOutputStream();javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",image);
        var photo=new MockMultipartFile("photos","a.png","image/png",image.toByteArray());
        assertEquals(1,call(multipart("/api/public/bookings/"+token+"/photos").file(photo),200).get("photoCount").asInt());
        call(multipart("/api/public/bookings/"+token+"/photos").file(photo).file(photo).file(photo),400);
        call(multipart("/api/public/bookings/"+token+"/photos").file(new MockMultipartFile("photos","a.pdf","application/pdf","nope".getBytes())),400);
        call(as(artisan,get("/api/bookings/"+id+"/photos/0")),200);
        call(as(stranger,get("/api/bookings/"+id+"/photos/0")),404);
    }

    @Test void smsAndConnectedCalendarAreUsed() throws Exception {
        Artisan artisan=artisan("Menuisier",45);
        call(body(as(artisan,put("/api/alerts")),"{\"email\":true,\"push\":true,\"sms\":true,\"clientSms\":false,\"smsPhone\":\"06 11 22 33 44\"}"),200);
        call(body(as(artisan,post("/api/alerts/push")),"{\"endpoint\":\"https://evil.example/x\"}"),400);

        var response=mvc.perform(as(artisan,post("/api/calendar/google/connect"))).andExpect(status().isOk()).andReturn().getResponse();
        String url=json.readTree(response.getContentAsString()).get("url").asText();
        String state=java.net.URLDecoder.decode(url.replaceAll(".*[?&]state=([^&]+).*","$1"),StandardCharsets.UTF_8);
        // Sans le cookie du navigateur d'origine, le retour est refusé.
        mvc.perform(get("/api/public/calendar/callback").param("code","c").param("state",state)).andExpect(header().string("Location",org.hamcrest.Matchers.endsWith("calendar=error")));
        mvc.perform(get("/api/public/calendar/callback").param("code","c").param("state",state).cookie(response.getCookie("calendar_state")))
                .andExpect(header().string("Location",org.hamcrest.Matchers.endsWith("calendar=connected")));
        assertTrue(!db.queryForObject("SELECT refresh_token FROM calendar_connections WHERE organization_id=?",String.class,artisan.org()).equals("r"),"le jeton doit être chiffré");

        String token=book(artisan,0);
        call(as(artisan,post("/api/bookings/"+bookingId(artisan)+"/accept")),200);
        calendars.synchronize();
        assertTrue(CALLS.stream().anyMatch(c->c.startsWith("POST /calendars/primary/events")&&c.contains("Intervention : Camille Durand")));
        call(post("/api/public/bookings/"+token+"/cancel"),200);
        calendars.synchronize();
        assertTrue(CALLS.stream().anyMatch(c->c.startsWith("DELETE /calendars/primary/events/evt-1")));
        notifications.send();
        assertTrue(CALLS.stream().anyMatch(c->c.startsWith("POST /sms")&&c.contains("\"recipient\":\"33611223344\"")));

        // Une heure occupée dans l'agenda n'est plus proposée.
        JsonNode before=slots(artisan);
        busy="[{\"start\":\""+before.get(0).get("startsAt").asText()+"\",\"end\":\""+before.get(0).get("endsAt").asText()+"\"}]";
        call(as(artisan,delete("/api/calendar/google")),200);
        mvc.perform(get("/api/public/calendar/callback").param("code","c").param("state",state).cookie(response.getCookie("calendar_state")));
        assertEquals(before.size()-1,slots(artisan).size());
    }

    @Test void feedAndDisabledTechnician() throws Exception {
        Artisan artisan=artisan("Carreleur",45);
        book(artisan,0);call(as(artisan,post("/api/bookings/"+bookingId(artisan)+"/accept")),200);
        String feed=call(as(artisan,post("/api/alerts/feed")),200).get("feedUrl").asText();
        mvc.perform(get(feed.substring(feed.indexOf("/api/")))).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("BEGIN:VEVENT")));

        String email=UUID.randomUUID()+"@example.test",login="{\"email\":\""+email+"\",\"password\":\"mot-de-passe-long\"}";
        String id=call(body(as(artisan,post("/api/admin/members")),"{\"displayName\":\"Tech\",\"email\":\""+email+"\",\"password\":\"mot-de-passe-long\"}"),200).get("id").asText();
        String tech=call(body(post("/api/auth/login"),login),200).get("accessToken").asText();
        call(body(as(artisan,patch("/api/admin/members/"+id)),"{\"active\":false}"),200);
        call(get("/api/customers").header("Authorization","Bearer "+tech),403);
        call(body(post("/api/auth/login"),login),401);
        assertTrue(call(as(artisan,get("/api/admin/log")),200).get("total").asInt()>0);
        call(get("/api/admin/log").header("Authorization","Bearer "+tech),403);
    }
}
