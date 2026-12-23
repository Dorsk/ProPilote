package fr.propilote;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.io.ByteArrayOutputStream;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Tableau de bord, logo et exemplaire figé des devis envoyés. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches=".+")
class DashboardQuoteIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry){
        registry.add("spring.datasource.url",()->System.getenv("TEST_DB_URL"));
        registry.add("spring.datasource.username",()->System.getenv("TEST_DB_USER"));
        registry.add("spring.datasource.password",()->System.getenv().getOrDefault("TEST_DB_PASSWORD",""));
        registry.add("app.upload-dir",()->"target/test-uploads");
        registry.add("app.outbox-delay-ms",()->"3600000");
    }
    @Autowired MockMvc mvc;
    private final ObjectMapper json=new ObjectMapper();
    private static int clientAddress;

    private byte[] raw(MockHttpServletRequestBuilder request,int expected) throws Exception {
        String address="10.2.0."+(clientAddress++%250+1);
        return mvc.perform(request.with(r->{r.setRemoteAddr(address);return r;})).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray();
    }
    private JsonNode call(MockHttpServletRequestBuilder request) throws Exception {return json.readTree(raw(request,200));}
    private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request,String content){return request.contentType(MediaType.APPLICATION_JSON).content(content);}
    private String owner() throws Exception {
        return "Bearer "+call(body(post("/api/auth/register"),"{\"organizationName\":\"Atelier\",\"displayName\":\"Patron\",\"email\":\""+UUID.randomUUID()+"@example.test\",\"password\":\"mot-de-passe-long\"}")).get("accessToken").asText();
    }
    private static String text(byte[] pdf) throws Exception {try(var document=Loader.loadPDF(pdf)){return new PDFTextStripper().getText(document);}}

    @Test void sentQuoteNoLongerChangesAndDashboardCountsIt() throws Exception {
        String token=owner(),other=owner();
        var image=new ByteArrayOutputStream();javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(20,10,java.awt.image.BufferedImage.TYPE_INT_RGB),"png",image);
        raw(multipart("/api/admin/profile/logo").file(new MockMultipartFile("logo","l.png","image/png",image.toByteArray())).header("Authorization",token),200);
        raw(multipart("/api/admin/profile/logo").file(new MockMultipartFile("logo","l.pdf","application/pdf","%PDF-x".getBytes())).header("Authorization",token),400);
        assertTrue(raw(get("/api/admin/profile/logo").header("Authorization",token),200).length>0);
        raw(get("/api/admin/profile/logo").header("Authorization",other),204);

        String customer=call(body(post("/api/customers"),"{\"name\":\"Ancien Nom\"}").header("Authorization",token)).get("id").asText();
        String quote=call(body(post("/api/quotes"),"{\"title\":\"Toiture\",\"customerId\":\""+customer+"\",\"vatRate\":10,\"items\":[{\"description\":\"Pose\",\"quantity\":1,\"unitPrice\":100}]}").header("Authorization",token)).get("id").asText();
        assertEquals(1,call(get("/api/dashboard").header("Authorization",token)).get("draftQuotes").asInt());
        call(body(patch("/api/quotes/"+quote+"/status"),"{\"status\":\"SENT\"}").header("Authorization",token));
        byte[] sent=raw(get("/api/quotes/"+quote+"/pdf").header("Authorization",token),200);
        // Sans serveur d'e-mail, l'envoi est refusé ; la liste reste lisible.
        raw(body(post("/api/quotes/"+quote+"/email"),"{\"email\":\"client@example.test\"}").header("Authorization",token),503);
        assertFalse(call(get("/api/quotes/email").header("Authorization",token)).get("configured").asBoolean());
        assertEquals(1,call(get("/api/quotes").header("Authorization",token)).size());
        assertTrue(text(sent).contains("Ancien Nom"));
        call(body(put("/api/customers/"+customer),"{\"name\":\"Nouveau Nom\"}").header("Authorization",token));
        assertArrayEquals(sent,raw(get("/api/quotes/"+quote+"/pdf").header("Authorization",token),200));
        raw(get("/api/quotes/"+quote+"/pdf").header("Authorization",other),404);

        JsonNode dashboard=call(get("/api/dashboard").header("Authorization",token));
        assertEquals(1,dashboard.get("sentQuotes").get("count").asInt());
        assertEquals(110,dashboard.get("sentQuotes").get("total").asDouble());
        assertTrue(dashboard.get("visits").isNull(),"module Planning inactif");
        assertEquals("LOGO",dashboard.get("setup").get(1).get("code").asText());
        assertTrue(dashboard.get("setup").get(1).get("done").asBoolean());
        assertEquals(0,call(get("/api/dashboard").header("Authorization",other)).get("sentQuotes").get("count").asInt());

        raw(delete("/api/admin/profile/logo").header("Authorization",token),200);
        raw(get("/api/admin/profile/logo").header("Authorization",token),204);
    }

    @Test void everyModuleSectionIsFilledWhenEnabled() throws Exception {
        String token=owner();
        for(String feature:new String[]{"APPOINTMENTS","PAYMENT_REMINDERS","FOLLOW_UPS","INVENTORY"})
            call(body(put("/api/admin/features/"+feature),"{\"enabled\":true}").header("Authorization",token));
        JsonNode dashboard=call(get("/api/dashboard").header("Authorization",token));
        for(String field:new String[]{"pendingBookings","followUpsDue","lowStock"})assertEquals(0,dashboard.get(field).asInt(-1),field);
        assertEquals(0,dashboard.get("unpaid").get("count").asInt());
        assertTrue(dashboard.get("visits").isArray());
    }
}
