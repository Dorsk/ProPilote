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
    public record Settings(boolean enabled,@Size(max=12) List<@NotNull String> trades,@Min(15) @Max(480) int slotMinutes,@Min(0) @Max(720) int minNoticeHours,
                           @NotNull @Size(max=40) List<@Valid @NotNull Rule> rules,@NotNull @Size(max=200) List<@NotNull LocalDate> closedDays,
                           boolean listed,@Size(max=300) String baseAddress,@DecimalMin("-90") @DecimalMax("90") Double latitude,
                           @DecimalMin("-180") @DecimalMax("180") Double longitude,@Min(1) @Max(200) Integer radiusKm) {}
    public record Availability(String slug,boolean enabled,List<String> trades,int slotMinutes,int minNoticeHours,List<Rule> rules,List<LocalDate> closedDays,
                               boolean listed,String baseAddress,Double latitude,Double longitude,int radiusKm,boolean siretFilled,List<String> availableTrades) {}
    private final JdbcTemplate db;private final TenantAccess access;private final SecureRandom random=new SecureRandom();
    AvailabilityController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}

    @GetMapping public Availability get(){
        access.feature("APPOINTMENTS");UUID org=access.org();
        var row=db.queryForMap("SELECT booking_slug,booking_enabled,slot_minutes,min_notice_hours,directory_listed,base_address,latitude,longitude,service_radius_km,siret FROM organizations WHERE id=?",org);
        var rules=db.query("SELECT weekday,start_time,end_time FROM availability_rules WHERE organization_id=? ORDER BY weekday,start_time",(rs,n)->new Rule(rs.getInt(1),rs.getObject(2,LocalTime.class),rs.getObject(3,LocalTime.class)),org);
        var closed=db.query("SELECT closed_on FROM availability_exceptions WHERE organization_id=? AND closed_on>=CURRENT_DATE ORDER BY closed_on",(rs,n)->rs.getObject(1,LocalDate.class),org);
        var trades=db.queryForList("SELECT trade FROM organization_trades WHERE organization_id=? ORDER BY trade",String.class,org);
        String siret=(String)row.get("siret");
        return new Availability((String)row.get("booking_slug"),(boolean)row.get("booking_enabled"),trades,(int)row.get("slot_minutes"),(int)row.get("min_notice_hours"),rules,closed,
                (boolean)row.get("directory_listed"),(String)row.get("base_address"),(Double)row.get("latitude"),(Double)row.get("longitude"),(int)row.get("service_radius_km"),siret!=null&&!siret.isBlank(),Trades.ALL);
    }

    @PutMapping @Transactional public Availability save(@Valid @RequestBody Settings settings){
        access.feature("APPOINTMENTS");
        if(!"OWNER".equals(SecurityConfig.current().role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès réservé au propriétaire");
        for(Rule a:settings.rules()){
            if(!a.end().isAfter(a.start()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"L'heure de fin doit suivre l'heure de début");
            for(Rule b:settings.rules())if(a!=b&&a.weekday()==b.weekday()&&a.start().isBefore(b.end())&&b.start().isBefore(a.end()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Deux plages se chevauchent");
        }
        var trades=settings.trades()==null?List.<String>of():settings.trades().stream().distinct().toList();
        if(!Trades.ALL.containsAll(trades))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Métier inconnu");
        UUID org=access.org();
        if(settings.listed()){
            String siret=db.queryForObject("SELECT siret FROM organizations WHERE id=?",String.class,org);
            if(!settings.enabled()||trades.isEmpty()||settings.latitude()==null||settings.longitude()==null||siret==null||siret.isBlank())
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Pour figurer dans l'annuaire : demandes en ligne activées, au moins un métier, une adresse de départ choisie dans la liste et un SIRET renseigné dans Administration");
        }
        String name=db.queryForObject("SELECT name FROM organizations WHERE id=? FOR UPDATE",String.class,org);
        db.update("UPDATE organizations SET booking_slug=COALESCE(booking_slug,?),booking_enabled=?,slot_minutes=?,min_notice_hours=?,directory_listed=?,base_address=?,latitude=?,longitude=?,service_radius_km=? WHERE id=?",slug(name),settings.enabled(),settings.slotMinutes(),settings.minNoticeHours(),
                settings.listed(),settings.baseAddress(),settings.latitude(),settings.longitude(),settings.radiusKm()==null?20:settings.radiusKm(),org);
        db.update("DELETE FROM organization_trades WHERE organization_id=?",org);
        for(String trade:trades)db.update("INSERT INTO organization_trades(organization_id,trade) VALUES (?,?)",org,trade);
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
