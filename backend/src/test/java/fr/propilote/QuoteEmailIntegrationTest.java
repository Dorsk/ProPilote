package fr.propilote;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import java.util.Properties;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Envoi d'un devis par e-mail, avec un serveur d'envoi simulé. */
@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches=".+")
class QuoteEmailIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry){
        registry.add("spring.datasource.url",()->System.getenv("TEST_DB_URL"));
        registry.add("spring.datasource.username",()->System.getenv("TEST_DB_USER"));
        registry.add("spring.datasource.password",()->System.getenv().getOrDefault("TEST_DB_PASSWORD",""));
        registry.add("app.upload-dir",()->"target/test-uploads");
        registry.add("app.outbox-delay-ms",()->"3600000");
    }
    @Autowired MockMvc mvc;
    @MockitoBean JavaMailSender mail;
    private final ObjectMapper json=new ObjectMapper();

    private JsonNode call(MockHttpServletRequestBuilder request,String token,String content,int expected) throws Exception {
        if(token!=null)request.header("Authorization",token);
        if(content!=null)request.contentType(MediaType.APPLICATION_JSON).content(content);
        return json.readTree(mvc.perform(request.with(r->{r.setRemoteAddr("10.3.0.1");return r;})).andExpect(status().is(expected)).andReturn().getResponse().getContentAsByteArray());
    }

    @Test void quoteBecomesSentOnlyWhenTheEmailLeaves() throws Exception {
        String token="Bearer "+call(post("/api/auth/register"),null,"{\"organizationName\":\"Atelier\",\"displayName\":\"Patron\",\"email\":\""+UUID.randomUUID()+"@example.test\",\"password\":\"mot-de-passe-long\"}",200).get("accessToken").asText();
        String customer=call(post("/api/customers"),token,"{\"name\":\"Camille\",\"email\":\"camille@example.test\"}",200).get("id").asText();
        String id=call(post("/api/quotes"),token,"{\"title\":\"Toiture\",\"customerId\":\""+customer+"\",\"items\":[{\"description\":\"Pose\",\"quantity\":1,\"unitPrice\":100}]}",200).get("id").asText();
        assertEquals("camille@example.test",call(get("/api/quotes"),token,null,200).get(0).get("clientEmail").asText());
        when(mail.createMimeMessage()).thenAnswer(i->new MimeMessage(Session.getInstance(new Properties())));
        String to="{\"email\":\"camille@example.test\"}";

        doThrow(new MailSendException("refusé")).when(mail).send(any(MimeMessage.class));
        call(post("/api/quotes/"+id+"/email"),token,to,502);
        assertEquals("DRAFT",call(get("/api/quotes/"+id),token,null,200).get("status").asText());

        reset(mail);
        when(mail.createMimeMessage()).thenAnswer(i->new MimeMessage(Session.getInstance(new Properties())));
        assertEquals("SENT",call(post("/api/quotes/"+id+"/email"),token,to,200).get("status").asText());
        var sent=org.mockito.ArgumentCaptor.forClass(MimeMessage.class);
        verify(mail).send(sent.capture());
        assertEquals(1,sent.getValue().getRecipients(Message.RecipientType.CC).length,"sans réglage : l'adresse du compte");

        var profile=(com.fasterxml.jackson.databind.node.ObjectNode)call(get("/api/admin/profile"),token,null,200);
        profile.put("ownerEmail","patron@example.test").put("billingEmail","compta@example.test");
        call(put("/api/admin/profile"),token,profile.toString(),200);
        clearInvocations(mail);
        call(post("/api/quotes/"+id+"/email"),token,to,200);
        verify(mail).send(sent.capture());
        assertEquals("[compta@example.test, patron@example.test]",java.util.Arrays.toString(sent.getValue().getRecipients(Message.RecipientType.CC)));
    }
}
