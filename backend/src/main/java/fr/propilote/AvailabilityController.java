package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Plages publiées par l'artisan et réglages de sa page de réservation. */
@RestController @RequestMapping("/api/availability")
public class AvailabilityController {
    public record Rule(@Min(1) @Max(7) int weekday,@NotNull LocalTime start,@NotNull LocalTime end) {}
    public record Settings(boolean enabled,@Size(max=60) String trade,@Min(15) @Max(480) int slotMinutes,@Min(0) @Max(720) int minNoticeHours,
                           @NotNull @Size(max=40) List<@Valid @NotNull Rule> rules,@NotNull @Size(max=200) List<@NotNull LocalDate> closedDays) {}
    public record Availability(String slug,boolean enabled,String trade,int slotMinutes,int minNoticeHours,List<Rule> rules,List<LocalDate> closedDays) {}
    private final JdbcTemplate db;private final TenantAccess access;private final SecureRandom random=new SecureRandom();
    AvailabilityController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}

    @GetMapping public Availability get(){
        access.feature("APPOINTMENTS");UUID org=access.org();
        var row=db.queryForMap("SELECT booking_slug,booking_enabled,booking_trade,slot_minutes,min_notice_hours FROM organizations WHERE id=?",org);
        var rules=db.query("SELECT weekday,start_time,end_time FROM availability_rules WHERE organization_id=? ORDER BY weekday,start_time",(rs,n)->new Rule(rs.getInt(1),rs.getObject(2,LocalTime.class),rs.getObject(3,LocalTime.class)),org);
        var closed=db.query("SELECT closed_on FROM availability_exceptions WHERE organization_id=? AND closed_on>=CURRENT_DATE ORDER BY closed_on",(rs,n)->rs.getObject(1,LocalDate.class),org);
        return new Availability((String)row.get("booking_slug"),(boolean)row.get("booking_enabled"),(String)row.get("booking_trade"),(int)row.get("slot_minutes"),(int)row.get("min_notice_hours"),rules,closed);
    }

    @PutMapping @Transactional public Availability save(@Valid @RequestBody Settings settings){
        access.feature("APPOINTMENTS");
        if(!"OWNER".equals(SecurityConfig.current().role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès réservé au propriétaire");
        for(Rule a:settings.rules()){
            if(!a.end().isAfter(a.start()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"L'heure de fin doit suivre l'heure de début");
            for(Rule b:settings.rules())if(a!=b&&a.weekday()==b.weekday()&&a.start().isBefore(b.end())&&b.start().isBefore(a.end()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Deux plages se chevauchent");
        }
        UUID org=access.org();
        String name=db.queryForObject("SELECT name FROM organizations WHERE id=? FOR UPDATE",String.class,org);
        db.update("UPDATE organizations SET booking_slug=COALESCE(booking_slug,?),booking_enabled=?,booking_trade=?,slot_minutes=?,min_notice_hours=? WHERE id=?",slug(name),settings.enabled(),settings.trade(),settings.slotMinutes(),settings.minNoticeHours(),org);
        db.update("DELETE FROM availability_rules WHERE organization_id=?",org);
        for(Rule rule:settings.rules())db.update("INSERT INTO availability_rules(organization_id,weekday,start_time,end_time) VALUES (?,?,?,?)",org,rule.weekday(),rule.start(),rule.end());
        db.update("DELETE FROM availability_exceptions WHERE organization_id=?",org);
        for(LocalDate day:new HashSet<>(settings.closedDays()))db.update("INSERT INTO availability_exceptions(organization_id,closed_on) VALUES (?,?)",org,day);
        return get();
    }

    private String slug(String name){
        String base=Normalizer.normalize(name,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("^-|-$","");
        if(base.length()>50)base=base.substring(0,50);
        return (base.isEmpty()?"artisan":base)+"-"+Integer.toHexString(0x100000+random.nextInt(0xefffff));
    }
}
