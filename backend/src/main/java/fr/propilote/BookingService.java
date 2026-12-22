package fr.propilote;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Règles communes aux réservations : créneaux libres, confirmation, expiration et rappels. */
@Service
public class BookingService {
    static final ZoneId ZONE=ZoneId.of("Europe/Paris");
    static final int HORIZON_DAYS=28;
    private static final DateTimeFormatter WHEN=DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH:mm",Locale.FRANCE);
    public record Slot(OffsetDateTime startsAt,OffsetDateTime endsAt) {}
    private record Period(Instant start,Instant end) {boolean overlaps(Instant from,Instant to){return start.isBefore(to)&&end.isAfter(from);}}
    private final JdbcTemplate db;private final CalendarService calendars;private final NotificationService notifications;private final String origin;private final ActivityLog activity;
    BookingService(ActivityLog activity,JdbcTemplate db,CalendarService calendars,NotificationService notifications,@Value("${app.frontend-origin}") String origin){this.activity=activity;this.db=db;this.calendars=calendars;this.notifications=notifications;this.origin=origin;}

    static String describe(Instant instant){return WHEN.format(instant.atZone(ZONE));}

    /** Une demande restée sans réponse libère son créneau. */
    void expire(UUID organizationId){
        db.queryForList("UPDATE bookings SET status='EXPIRED' WHERE organization_id=? AND status IN ('PENDING','PROPOSED') AND expires_at<=now() RETURNING id",UUID.class,organizationId)
                .forEach(id->activity.system(organizationId,"SYSTEM expired",id));
    }

    private List<Period> busy(UUID organizationId){
        List<Period> periods=new ArrayList<>(db.query("SELECT starts_at,ends_at FROM appointments WHERE organization_id=? AND status<>'CANCELLED' AND ends_at>now()",(rs,n)->period(rs),organizationId));
        periods.addAll(db.query("SELECT starts_at,ends_at FROM bookings WHERE organization_id=? AND status IN ('PENDING','PROPOSED','ACCEPTED') AND ends_at>now()",(rs,n)->period(rs),organizationId));
        Instant now=Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        for(var external:calendars.busy(organizationId,now,now.plus(Duration.ofDays(HORIZON_DAYS+1))))periods.add(new Period(external.start(),external.end()));
        return periods;
    }
    private static Period period(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Period(rs.getObject(1,OffsetDateTime.class).toInstant(),rs.getObject(2,OffsetDateTime.class).toInstant());
    }

    List<Slot> freeSlots(UUID organizationId){
        expire(organizationId);
        var settings=db.queryForMap("SELECT slot_minutes,min_notice_hours FROM organizations WHERE id=?",organizationId);
        int minutes=(int)settings.get("slot_minutes");
        Instant earliest=Instant.now().plus(Duration.ofHours((int)settings.get("min_notice_hours")));
        var rules=db.query("SELECT weekday,start_time,end_time FROM availability_rules WHERE organization_id=? ORDER BY weekday,start_time",
                (rs,n)->new AvailabilityController.Rule(rs.getInt(1),rs.getObject(2,LocalTime.class),rs.getObject(3,LocalTime.class)),organizationId);
        var closed=new HashSet<>(db.query("SELECT closed_on FROM availability_exceptions WHERE organization_id=?",(rs,n)->rs.getObject(1,LocalDate.class),organizationId));
        var busy=busy(organizationId);
        List<Slot> slots=new ArrayList<>();
        LocalDate today=LocalDate.now(ZONE);
        for(int offset=0;offset<HORIZON_DAYS;offset++){
            LocalDate day=today.plusDays(offset);
            if(closed.contains(day))continue;
            for(var rule:rules){
                if(rule.weekday()!=day.getDayOfWeek().getValue())continue;
                // Calcul en minutes depuis minuit : LocalTime repasserait à 00:00 après 23:59.
                int end=rule.end().toSecondOfDay()/60;
                for(int from=rule.start().toSecondOfDay()/60;from+minutes<=end;from+=minutes){
                    ZonedDateTime start=day.atTime(LocalTime.ofSecondOfDay(from*60L)).atZone(ZONE);
                    Instant begin=start.toInstant(),finish=begin.plus(Duration.ofMinutes(minutes));
                    if(begin.isBefore(earliest)||busy.stream().anyMatch(p->p.overlaps(begin,finish)))continue;
                    slots.add(new Slot(start.toOffsetDateTime(),finish.atZone(ZONE).toOffsetDateTime()));
                }
            }
        }
        return slots;
    }

    Slot freeSlot(UUID organizationId,OffsetDateTime startsAt){
        return freeSlots(organizationId).stream().filter(s->s.startsAt().toInstant().equals(startsAt.toInstant())).findFirst()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"Ce créneau n'est plus disponible"));
    }

    /** Transforme une demande en rendez-vous : fiche client, planning et messages. L'appelant a verrouillé la ligne. */
    void confirm(UUID org,UUID id){
        var client=db.queryForMap("SELECT name,email,phone,address,postcode,city,starts_at,ends_at FROM bookings WHERE id=? AND organization_id=?",id,org);
        OffsetDateTime start=((java.sql.Timestamp)client.get("starts_at")).toInstant().atOffset(ZoneOffset.UTC),end=((java.sql.Timestamp)client.get("ends_at")).toInstant().atOffset(ZoneOffset.UTC);
        if(db.queryForObject("SELECT count(*) FROM appointments WHERE organization_id=? AND status<>'CANCELLED' AND starts_at<? AND ends_at>?",Integer.class,org,end,start)>0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Un autre rendez-vous occupe déjà ce créneau");
        // Fiche existante reprise uniquement si l'e-mail et le téléphone correspondent tous deux.
        var known=db.queryForList("SELECT id FROM customers WHERE organization_id=? AND lower(email)=? AND phone=? AND anonymized_at IS NULL LIMIT 1",UUID.class,org,client.get("email"),client.get("phone"));
        UUID customer=known.isEmpty()?UUID.randomUUID():known.getFirst();
        if(known.isEmpty())db.update("INSERT INTO customers(id,organization_id,name,email,phone,address,postcode,city) VALUES (?,?,?,?,?,?,?,?)",customer,org,client.get("name"),client.get("email"),client.get("phone"),client.get("address"),client.get("postcode"),client.get("city"));
        UUID appointment=UUID.randomUUID();
        String place=client.get("address")+", "+client.get("postcode")+" "+client.get("city");
        db.update("INSERT INTO appointments(id,organization_id,customer_id,starts_at,ends_at,postcode,city,status,address) VALUES (?,?,?,?,?,?,?,'CONFIRMED',?)",appointment,org,customer,start,end,client.get("postcode"),client.get("city"),client.get("address"));
        db.update("UPDATE bookings SET status='ACCEPTED',appointment_id=?,reminded_at=NULL WHERE organization_id=? AND id=?",appointment,org,id);
        String company=db.queryForObject("SELECT name FROM organizations WHERE id=?",String.class,org);
        String when=describe(start.toInstant());
        notifications.queueForClient(org,(String)client.get("email"),(String)client.get("phone"),"Rendez-vous confirmé",company+" confirme le rendez-vous de "+when+".",
                NotificationService.calendar(appointment,start.toInstant(),end.toInstant(),"Rendez-vous avec "+company,place));
        notifications.queueForOwners(org,"Rendez-vous ajouté à votre agenda","Rendez-vous de "+when+" : ouvrez la pièce jointe pour l'ajouter à votre agenda.",
                NotificationService.calendar(appointment,start.toInstant(),end.toInstant(),"Intervention : "+client.get("name"),place));
    }

    /** Annule le rendez-vous du planning lié à une demande, avant annulation ou déplacement. */
    void releaseAppointment(UUID org,UUID bookingId){
        db.update("UPDATE appointments SET status='CANCELLED' WHERE organization_id=? AND id=(SELECT appointment_id FROM bookings WHERE organization_id=? AND id=?)",org,org,bookingId);
        db.update("UPDATE bookings SET appointment_id=NULL WHERE organization_id=? AND id=?",org,bookingId);
    }

    /** Rappel envoyé dans les 24 heures qui précèdent un rendez-vous confirmé. */
    @Scheduled(fixedDelayString="${app.outbox-delay-ms:30000}") @Transactional
    void remind(){
        for(var row:db.queryForList("""
                SELECT b.id,b.organization_id,b.email,b.phone,b.starts_at,o.name AS artisan FROM bookings b JOIN organizations o ON o.id=b.organization_id
                WHERE b.status='ACCEPTED' AND b.reminded_at IS NULL AND b.starts_at>now() AND b.starts_at<=now()+interval '24 hours'
                FOR UPDATE OF b SKIP LOCKED LIMIT 50""")){
            notifications.queueForClient((UUID)row.get("organization_id"),(String)row.get("email"),(String)row.get("phone"),"Rappel de votre rendez-vous",
                    "Rappel : "+row.get("artisan")+" vient "+describe(((java.sql.Timestamp)row.get("starts_at")).toInstant())+". Pour annuler ou déplacer, utilisez le lien de suivi reçu par e-mail.",null);
            db.update("UPDATE bookings SET reminded_at=now() WHERE id=?",row.get("id"));
            activity.system((UUID)row.get("organization_id"),"SYSTEM reminder",(UUID)row.get("id"));
        }
    }
}
