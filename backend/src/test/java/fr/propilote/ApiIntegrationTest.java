package fr.propilote;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Parcours API sur un vrai PostgreSQL. Ignoré si TEST_DB_URL est absent.
 * La base visée reçoit des données de test : ne jamais pointer vers une base utile.
 */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches=".+")
class ApiIntegrationTest {
    @DynamicPropertySource static void database(DynamicPropertyRegistry registry){
        registry.add("spring.datasource.url",()->System.getenv("TEST_DB_URL"));
        registry.add("spring.datasource.username",()->System.getenv("TEST_DB_USER"));
        registry.add("spring.datasource.password",()->System.getenv().getOrDefault("TEST_DB_PASSWORD",""));
        registry.add("app.upload-dir",()->"target/test-uploads");
    }
    @Autowired MockMvc mvc;
    @Autowired org.springframework.jdbc.core.JdbcTemplate db;
    private final ObjectMapper json=new ObjectMapper();

    private record Account(String token,Cookie refresh) {}

    private Account register() throws Exception {
        var response=mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"organizationName\":\"Plomberie Test\",\"displayName\":\"Patron\",\"email\":\""+UUID.randomUUID()+"@example.test\",\"password\":\"mot-de-passe-long\"}"))
                .andExpect(status().isOk()).andReturn().getResponse();
        return new Account(json.readTree(response.getContentAsString()).get("accessToken").asText(),response.getCookie("refresh_token"));
    }
    private static MockHttpServletRequestBuilder as(Account account,MockHttpServletRequestBuilder request){return request.header("Authorization","Bearer "+account.token());}
    private JsonNode send(Account account,MockHttpServletRequestBuilder request,String body) throws Exception {
        var result=mvc.perform(as(account,request).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    @Test void refreshTokenCanOnlyBeUsedOnce() throws Exception {
        Account account=register();
        mvc.perform(post("/api/auth/refresh").cookie(account.refresh())).andExpect(status().isOk());
        mvc.perform(post("/api/auth/refresh").cookie(account.refresh())).andExpect(status().isUnauthorized());
    }

    @Test void anotherOrganizationCannotReadOrEditData() throws Exception {
        Account owner=register(),stranger=register();
        String customer=send(owner,post("/api/customers"),"{\"name\":\"Madame Durand\",\"followUpConsent\":false}").get("id").asText();
        String job=send(owner,post("/api/jobs"),"{\"customerId\":\""+customer+"\",\"title\":\"Salle de bain\"}").get("id").asText();
        String quote=send(owner,post("/api/quotes"),"{\"title\":\"Devis\",\"customerId\":\""+customer+"\",\"items\":[{\"description\":\"Pose\",\"quantity\":1,\"unitPrice\":10}]}").get("id").asText();

        mvc.perform(as(stranger,get("/api/customers/"+customer))).andExpect(status().isNotFound());
        mvc.perform(as(stranger,get("/api/jobs/"+job))).andExpect(status().isNotFound());
        mvc.perform(as(stranger,get("/api/quotes/"+quote+"/pdf"))).andExpect(status().isNotFound());
        mvc.perform(as(stranger,put("/api/customers/"+customer)).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Pirate\"}")).andExpect(status().isNotFound());
        mvc.perform(as(stranger,put("/api/jobs/"+job)).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Pirate\",\"status\":\"DONE\"}")).andExpect(status().isNotFound());
        mvc.perform(as(stranger,get("/api/customers").param("q","Durand"))).andExpect(jsonPath("$.length()").value(0));
    }

    @Test void ownerEditsAndSearchesCustomersAndJobs() throws Exception {
        Account owner=register();
        String customer=send(owner,post("/api/customers"),"{\"name\":\"Durand\",\"city\":\"Lyon\"}").get("id").asText();
        send(owner,put("/api/customers/"+customer),"{\"name\":\"Durand\",\"city\":\"Nantes\"}");
        mvc.perform(as(owner,get("/api/customers").param("q","nant"))).andExpect(jsonPath("$[0].city").value("Nantes"));
        mvc.perform(as(owner,get("/api/customers").param("q","%"))).andExpect(jsonPath("$.length()").value(0));
        String job=send(owner,post("/api/jobs"),"{\"customerId\":\""+customer+"\",\"title\":\"Cuisine\"}").get("id").asText();
        send(owner,put("/api/jobs/"+job),"{\"title\":\"Cuisine\",\"status\":\"DONE\"}");
        mvc.perform(as(owner,get("/api/jobs/"+job))).andExpect(jsonPath("$.status").value("DONE"));
        mvc.perform(as(owner,put("/api/jobs/"+job)).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Cuisine\",\"status\":\"AUTRE\"}")).andExpect(status().isBadRequest());
    }

    @Test void technicianCannotReachAdministration() throws Exception {
        Account owner=register();
        String email=UUID.randomUUID()+"@example.test";
        send(owner,post("/api/admin/members"),"{\"displayName\":\"Tech\",\"email\":\""+email+"\",\"password\":\"mot-de-passe-long\"}");
        var login=mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{\"email\":\""+email+"\",\"password\":\"mot-de-passe-long\"}")).andReturn().getResponse();
        Account tech=new Account(json.readTree(login.getContentAsString()).get("accessToken").asText(),null);
        mvc.perform(as(tech,get("/api/admin"))).andExpect(status().isForbidden());
        mvc.perform(as(tech,get("/api/admin/profile"))).andExpect(status().isForbidden());
    }

    @Test void quotePdfShowsCompanyClientAndCompleteLongLines() throws Exception {
        Account owner=register();
        send(owner,put("/api/admin/profile"),"{\"name\":\"Plomberie Martin\",\"address\":\"3 rue des Lilas\",\"siret\":\"123 456 789 00012\",\"insuranceInfo\":\"Décennale Exemple n° 42\",\"quoteValidityDays\":30,\"vatExempt\":true}");
        String customer=send(owner,post("/api/customers"),"{\"name\":\"Madame Durand\",\"address\":\"8 avenue Foch\"}").get("id").asText();
        String longLine="Dépose et remplacement complet de la robinetterie 🚿 ".repeat(8)+"FIN-DE-LIGNE";
        String items="{\"description\":\""+longLine+"\",\"quantity\":2,\"unitPrice\":1234.5}"+",{\"description\":\"Pose\",\"quantity\":1,\"unitPrice\":1}".repeat(60);
        String quote=send(owner,post("/api/quotes"),"{\"title\":\"Rénovation\",\"customerId\":\""+customer+"\",\"items\":["+items+"]}").get("id").asText();
        byte[] pdf=mvc.perform(as(owner,get("/api/quotes/"+quote+"/pdf"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        try(var document=Loader.loadPDF(pdf)){
            String text=new PDFTextStripper().getText(document).replace(' ',' ');
            for(String expected:new String[]{"Plomberie Martin","12345678900012","Décennale Exemple n° 42","Madame Durand","8 avenue Foch","FIN-DE-LIGNE","1 234,50 €","2 469,00 €","Total TTC","article 293 B","Bon pour accord"})
                assertTrue(text.contains(expected),"absent du PDF : "+expected);
            assertTrue(document.getNumberOfPages()>1);
            java.nio.file.Files.write(java.nio.file.Path.of("target/devis-test.pdf"),pdf);
        }
    }

    private String publishedPage(Account owner) throws Exception {
        send(owner,put("/api/admin/features/APPOINTMENTS"),"{\"enabled\":true}");
        StringBuilder rules=new StringBuilder();
        for(int day=1;day<=7;day++)rules.append(day>1?",":"").append("{\"weekday\":").append(day).append(",\"start\":\"09:00\",\"end\":\"12:00\"}");
        return send(owner,put("/api/availability"),"{\"enabled\":true,\"trades\":[\"Plombier\"],\"slotMinutes\":60,\"minNoticeHours\":24,\"rules\":["+rules+"],\"closedDays\":[]}").get("slug").asText();
    }
    private JsonNode slots(String slug) throws Exception {
        return json.readTree(mvc.perform(get("/api/public/booking/"+slug)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("slots");
    }
    private static String request(String startsAt){
        return "{\"startsAt\":\""+startsAt+"\",\"name\":\"Camille\",\"email\":\"camille@example.test\",\"phone\":\"06 00 00 00 00\",\"address\":\"12 rue Exemple\",\"postcode\":\"69003\",\"city\":\"Lyon\",\"description\":\"Fuite\"}";
    }
    private MockHttpServletRequestBuilder book(String slug,String startsAt){return post("/api/public/booking/"+slug).contentType(MediaType.APPLICATION_JSON).content(request(startsAt));}

    @Test void bookedSlotIsHiddenAndContactsStayPrivateUntilAccepted() throws Exception {
        Account owner=register(),stranger=register();
        String slug=publishedPage(owner);
        JsonNode before=slots(slug);
        String start=before.get(0).get("startsAt").asText();
        String token=json.readTree(mvc.perform(book(slug,start)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("token").asText();

        assertTrue(slots(slug).size()==before.size()-1,"le créneau demandé doit disparaître");
        mvc.perform(book(slug,start)).andExpect(status().isConflict());

        mvc.perform(as(owner,get("/api/bookings"))).andExpect(jsonPath("$[0].city").value("Lyon"))
                .andExpect(jsonPath("$[0].address").doesNotExist()).andExpect(jsonPath("$[0].phone").doesNotExist()).andExpect(jsonPath("$[0].email").doesNotExist());
        String id=json.readTree(mvc.perform(as(owner,get("/api/bookings"))).andReturn().getResponse().getContentAsString()).get(0).get("id").asText();
        send(stranger,put("/api/admin/features/APPOINTMENTS"),"{\"enabled\":true}");
        mvc.perform(as(stranger,post("/api/bookings/"+id+"/accept"))).andExpect(status().isNotFound());

        mvc.perform(as(owner,post("/api/bookings/"+id+"/accept"))).andExpect(status().isOk()).andExpect(jsonPath("$.address").value("12 rue Exemple"));
        mvc.perform(as(owner,post("/api/bookings/"+id+"/refuse"))).andExpect(status().isConflict());
        mvc.perform(as(owner,get("/api/appointments").param("to",java.time.OffsetDateTime.now().plusDays(31).toString()))).andExpect(jsonPath("$[0].address").value("12 rue Exemple"));
        mvc.perform(as(owner,get("/api/customers"))).andExpect(jsonPath("$[0].name").value("Camille"));
        mvc.perform(get("/api/public/bookings/"+token)).andExpect(jsonPath("$.status").value("ACCEPTED"));

        mvc.perform(post("/api/public/bookings/"+token+"/cancel")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertTrue(slots(slug).size()==before.size(),"l'annulation doit libérer le créneau");
        assertTrue(db.queryForObject("SELECT count(*) FROM notification_outbox WHERE recipient='camille@example.test' AND calendar LIKE '%BEGIN:VEVENT%'",Integer.class)>=1);
    }

    @Test void onlyPublishedSlotsCanBeBooked() throws Exception {
        Account owner=register();
        String slug=publishedPage(owner);
        mvc.perform(book(slug,java.time.OffsetDateTime.now().plusDays(3).withHour(3).toString())).andExpect(status().isConflict());
        mvc.perform(get("/api/public/booking/inconnu")).andExpect(status().isNotFound());
        mvc.perform(as(owner,put("/api/availability")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\":true,\"slotMinutes\":60,\"minNoticeHours\":24,\"rules\":[{\"weekday\":1,\"start\":\"09:00\",\"end\":\"12:00\"},{\"weekday\":1,\"start\":\"11:00\",\"end\":\"13:00\"}],\"closedDays\":[]}")).andExpect(status().isBadRequest());
        send(owner,put("/api/admin/features/APPOINTMENTS"),"{\"enabled\":false}");
        mvc.perform(get("/api/public/booking/"+slug)).andExpect(status().isNotFound());
    }
}

