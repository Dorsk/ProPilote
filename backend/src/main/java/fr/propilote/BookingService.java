package fr.propilote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Règles communes aux réservations : créneaux libres et expiration des demandes. */
@Service
public class BookingService {
    static final ZoneId ZONE=ZoneId.of("Europe/Paris");
    static final int HORIZON_DAYS=28;
    private static final DateTimeFormatter WHEN=DateTimeFormatter.ofPattern("EEEE d MMMM 'à' HH:mm",Locale.FRANCE);
    public record Slot(OffsetDateTime startsAt,OffsetDateTime endsAt) {}
    private record Period(Instant start,Instant end) {boolean overlaps(Instant from,Instant to){return start.isBefore(to)&&end.isAfter(from);}}
    private final JdbcTemplate db;
    BookingService(JdbcTemplate db){this.db=db;}

    static String describe(Instant instant){return WHEN.format(instant.atZone(ZONE));}

    /** Une demande restée sans réponse libère son créneau. */
    void expire(UUID organizationId){
        db.update("UPDATE bookings SET status='EXPIRED' WHERE organization_id=? AND status='PENDING' AND expires_at<=now()",organizationId);
    }

    List<Period> busy(UUID organizationId){
        List<Period> periods=new ArrayList<>(db.query("SELECT starts_at,ends_at FROM appointments WHERE organization_id=? AND status<>'CANCELLED' AND ends_at>now()",(rs,n)->period(rs),organizationId));
        periods.addAll(db.query("SELECT starts_at,ends_at FROM bookings WHERE organization_id=? AND status IN ('PENDING','ACCEPTED') AND ends_at>now()",(rs,n)->period(rs),organizationId));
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
}
