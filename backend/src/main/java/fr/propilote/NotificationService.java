package fr.propilote;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

/**
 * Les messages sont d'abord écrits en base, dans la même transaction que la réservation,
 * puis envoyés en tâche de fond quand un serveur SMTP est configuré.
 */
@Service
public class NotificationService {
    @Configuration @EnableScheduling static class Scheduling {}
    private static final Logger LOG=LoggerFactory.getLogger(NotificationService.class);
    private static final DateTimeFormatter ICS=DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private final JdbcTemplate db;private final ObjectProvider<JavaMailSender> mail;private final String from;
    NotificationService(JdbcTemplate db,ObjectProvider<JavaMailSender> mail,@Value("${app.mail-from}") String from){this.db=db;this.mail=mail;this.from=from;}

    public void queue(UUID organizationId,String recipient,String subject,String body,String calendar){
        db.update("INSERT INTO notification_outbox(organization_id,recipient,subject,body,calendar) VALUES (?,?,?,?,?)",organizationId,recipient,subject,body,calendar);
    }
    public void queueForOwners(UUID organizationId,String subject,String body,String calendar){
        for(String email:db.queryForList("SELECT email FROM users WHERE organization_id=? AND role='OWNER'",String.class,organizationId))queue(organizationId,email,subject,body,calendar);
    }

    /** Invitation lisible par Google Agenda, Outlook et Apple. */
    static String calendar(UUID id,Instant start,Instant end,String summary,String location){
        return String.join("\r\n","BEGIN:VCALENDAR","VERSION:2.0","PRODID:-//ProPilote//FR","METHOD:PUBLISH","BEGIN:VEVENT",
                "UID:"+id+"@propilote","DTSTAMP:"+ICS.format(Instant.now()),"DTSTART:"+ICS.format(start),"DTEND:"+ICS.format(end),
                "SUMMARY:"+escape(summary),"LOCATION:"+escape(location),"END:VEVENT","END:VCALENDAR","");
    }
    private static String escape(String value){return value.replace("\\","\\\\").replace(";","\\;").replace(",","\\,").replaceAll("\\R","\\\\n");}

    @Scheduled(fixedDelay=30000)
    void send(){
        JavaMailSender sender=mail.getIfAvailable();if(sender==null)return;
        var pending=db.queryForList("SELECT id,recipient,subject,body,calendar FROM notification_outbox WHERE sent_at IS NULL AND attempts<5 ORDER BY created_at LIMIT 20");
        for(var row:pending){
            try{
                var message=sender.createMimeMessage();
                var helper=new MimeMessageHelper(message,true,"UTF-8");
                helper.setFrom(from);helper.setTo((String)row.get("recipient"));helper.setSubject((String)row.get("subject"));helper.setText((String)row.get("body"));
                String calendar=(String)row.get("calendar");
                if(calendar!=null)helper.addAttachment("rendez-vous.ics",new ByteArrayResource(calendar.getBytes(StandardCharsets.UTF_8)),"text/calendar; charset=UTF-8");
                sender.send(message);
                db.update("UPDATE notification_outbox SET sent_at=now(),attempts=attempts+1 WHERE id=?",row.get("id"));
            }catch(Exception ex){
                db.update("UPDATE notification_outbox SET attempts=attempts+1 WHERE id=?",row.get("id"));
                LOG.warn("Envoi impossible du message {} : {}",row.get("id"),ex.getClass().getSimpleName());
            }
        }
    }
}
