package fr.propilote;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Les messages sont d'abord écrits en base, dans la même transaction que la réservation,
 * puis envoyés en tâche de fond par le canal demandé, quand celui-ci est configuré.
 */
@Service
public class NotificationService {
    @Configuration @EnableScheduling static class Scheduling {}
    private static final Logger LOG=LoggerFactory.getLogger(NotificationService.class);
    private static final DateTimeFormatter ICS=DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private final JdbcTemplate db;private final ObjectProvider<JavaMailSender> mail;private final PushKeys push;
    private final String from,smsKey,smsSender,smsUrl;private final RestClient http;
    NotificationService(JdbcTemplate db,ObjectProvider<JavaMailSender> mail,PushKeys push,@Value("${app.mail-from}") String from,
                        @Value("${app.sms.api-key}") String smsKey,@Value("${app.sms.sender}") String smsSender,@Value("${app.sms.url}") String smsUrl){
        this.db=db;this.mail=mail;this.push=push;this.from=from;this.smsKey=smsKey;this.smsSender=smsSender;this.smsUrl=smsUrl;
        var factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(5000);factory.setReadTimeout(10000);
        this.http=RestClient.builder().requestFactory(factory).build();
    }

    boolean emailConfigured(){return mail.getIfAvailable()!=null;}
    boolean smsConfigured(){return !smsKey.isBlank();}

    /** Envoi immédiat d'une pièce jointe : l'expéditeur attend de savoir si le message est parti. */
    void sendDocument(String to,List<String> copies,String replyTo,String subject,String body,String fileName,byte[] pdf) throws Exception {
        JavaMailSender sender=mail.getObject();
        var message=sender.createMimeMessage();
        var helper=new MimeMessageHelper(message,true,"UTF-8");
        helper.setFrom(from);helper.setTo(to);helper.setCc(copies.toArray(String[]::new));helper.setReplyTo(replyTo);helper.setSubject(subject);helper.setText(body);
        helper.addAttachment(fileName,new ByteArrayResource(pdf),"application/pdf");
        sender.send(message);
    }
    public void queue(UUID organizationId,String recipient,String subject,String body,String calendar){
        insert(organizationId,"EMAIL",recipient,subject,body,calendar);
    }
    private void insert(UUID organizationId,String channel,String recipient,String subject,String body,String calendar){
        db.update("INSERT INTO notification_outbox(organization_id,channel,recipient,subject,body,calendar) VALUES (?,?,?,?,?,?)",organizationId,channel,recipient,subject,body,calendar);
    }
    /** Alerte l'artisan sur chacun des canaux qu'il a activés. */
    public void queueForOwners(UUID organizationId,String subject,String body,String calendar){
        var prefs=db.queryForMap("SELECT notify_email,notify_push,notify_sms,sms_phone FROM organizations WHERE id=?",organizationId);
        if((boolean)prefs.get("notify_email"))
            for(String email:db.queryForList("SELECT email FROM users WHERE organization_id=? AND role='OWNER' AND disabled_at IS NULL",String.class,organizationId))queue(organizationId,email,subject,body,calendar);
        if((boolean)prefs.get("notify_sms")&&prefs.get("sms_phone")!=null)insert(organizationId,"SMS",(String)prefs.get("sms_phone"),subject,subject,null);
        if((boolean)prefs.get("notify_push"))
            for(String endpoint:db.queryForList("SELECT p.endpoint FROM push_subscriptions p JOIN users u ON u.id=p.user_id WHERE p.organization_id=? AND u.disabled_at IS NULL",String.class,organizationId))
                insert(organizationId,"PUSH",endpoint,subject,subject,null);
    }
    /** E-mail au particulier, doublé d'un SMS si l'artisan l'a activé (envoi payant). */
    public void queueForClient(UUID organizationId,String email,String phone,String subject,String body,String calendar){
        queue(organizationId,email,subject,body,calendar);
        if(phone!=null&&Boolean.TRUE.equals(db.queryForObject("SELECT notify_client_sms FROM organizations WHERE id=?",Boolean.class,organizationId)))
            insert(organizationId,"SMS",phone,subject,body.length()>300?body.substring(0,300):body,null);
    }

    /** Invitation lisible par Google Agenda, Outlook et Apple. */
    static String calendar(UUID id,Instant start,Instant end,String summary,String location){
        return String.join("\r\n","BEGIN:VCALENDAR","VERSION:2.0","PRODID:-//ProPilote//FR","METHOD:PUBLISH",event(id,start,end,summary,location),"END:VCALENDAR","");
    }
    static String event(UUID id,Instant start,Instant end,String summary,String location){
        return String.join("\r\n","BEGIN:VEVENT","UID:"+id+"@propilote","DTSTAMP:"+ICS.format(Instant.now()),"DTSTART:"+ICS.format(start),"DTEND:"+ICS.format(end),
                "SUMMARY:"+escape(summary),"LOCATION:"+escape(location),"END:VEVENT");
    }
    private static String escape(String value){return value.replace("\\","\\\\").replace(";","\\;").replace(",","\\,").replaceAll("\\R","\\\\n");}

    static String international(String phone){
        String digits=phone.replaceAll("[^0-9+]","");
        if(digits.startsWith("+"))return digits.substring(1).replace("+","");
        if(digits.startsWith("00"))return digits.substring(2);
        return digits.startsWith("0")?"33"+digits.substring(1):digits;
    }

    @Scheduled(fixedDelayString="${app.outbox-delay-ms:30000}")
    void send(){
        // Un canal non configuré n'est pas lu : ses messages restent en attente.
        String channels="'PUSH'"+(emailConfigured()?",'EMAIL'":"")+(smsConfigured()?",'SMS'":"");
        for(var row:db.queryForList("SELECT id,channel,recipient,subject,body,calendar FROM notification_outbox WHERE sent_at IS NULL AND attempts<5 AND channel IN ("+channels+") ORDER BY created_at LIMIT 20")){
            try{
                switch((String)row.get("channel")){case "SMS"->sms(row);case "PUSH"->push(row);default->email(row);}
                db.update("UPDATE notification_outbox SET sent_at=now(),attempts=attempts+1 WHERE id=?",row.get("id"));
            }catch(Exception ex){
                db.update("UPDATE notification_outbox SET attempts=attempts+1 WHERE id=?",row.get("id"));
                LOG.warn("Envoi impossible du message {} : {}",row.get("id"),ex.getClass().getSimpleName());
            }
        }
    }
    private void email(Map<String,Object> row) throws Exception {
        JavaMailSender sender=mail.getObject();
        var message=sender.createMimeMessage();
        var helper=new MimeMessageHelper(message,true,"UTF-8");
        helper.setFrom(from);helper.setTo((String)row.get("recipient"));helper.setSubject((String)row.get("subject"));helper.setText((String)row.get("body"));
        String calendar=(String)row.get("calendar");
        if(calendar!=null)helper.addAttachment("rendez-vous.ics",new ByteArrayResource(calendar.getBytes(StandardCharsets.UTF_8)),"text/calendar; charset=UTF-8");
        sender.send(message);
    }
    private void sms(Map<String,Object> row){
        http.post().uri(smsUrl).header("api-key",smsKey).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("sender",smsSender,"recipient",international((String)row.get("recipient")),"content",row.get("body"),"type","transactional"))
                .retrieve().toBodilessEntity();
    }
    // Notification sans contenu : le service worker affiche un texte générique, aucune donnée ne transite par le relais.
    private void push(Map<String,Object> row){
        URI endpoint=URI.create((String)row.get("recipient"));
        String token=JWT.create().withAudience(endpoint.getScheme()+"://"+endpoint.getAuthority()).withSubject("mailto:"+from)
                .withExpiresAt(Instant.now().plusSeconds(3600)).sign(Algorithm.ECDSA256(null,push.privateKey()));
        try{
            http.post().uri(endpoint).header("TTL","86400").header("Authorization","vapid t="+token+", k="+push.publicKey()).retrieve().toBodilessEntity();
        }catch(HttpClientErrorException.NotFound|HttpClientErrorException.Gone ex){
            db.update("DELETE FROM push_subscriptions WHERE endpoint=?",row.get("recipient"));
        }
    }
}
