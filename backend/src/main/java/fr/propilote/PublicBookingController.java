package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Pages ouvertes aux particuliers, sans compte : elles n'exposent que le profil public et les heures libres. */
@RestController @RequestMapping("/api/public")
public class PublicBookingController {
    public record Page(String name,String trade,String city,int slotMinutes,List<BookingService.Slot> slots) {}
    public record Request(@NotNull OffsetDateTime startsAt,@NotBlank @Size(max=160) String name,@NotBlank @Email @Size(max=320) String email,
                          @NotBlank @Size(max=40) @Pattern(regexp="^\\+?[0-9 .()-]{6,}$") String phone,@NotBlank @Size(max=250) String address,
                          @NotBlank @Size(max=20) String postcode,@NotBlank @Size(max=120) String city,@Size(max=300) String accessNotes,
                          @NotBlank @Size(max=1000) String description) {}
    public record Created(String token) {}
    public record Tracking(String artisan,String artisanPhone,OffsetDateTime startsAt,String status,String address) {}
    private static final Duration ANSWER_DELAY=Duration.ofHours(24);
    private final JdbcTemplate db;private final BookingService bookings;private final NotificationService notifications;private final String origin;
    private final SecureRandom random=new SecureRandom();
    PublicBookingController(JdbcTemplate db,BookingService bookings,NotificationService notifications,@Value("${app.frontend-origin}") String origin){this.db=db;this.bookings=bookings;this.notifications=notifications;this.origin=origin;}

    private Map<String,Object> published(String slug){
        var rows=db.queryForList("SELECT o.id,o.name,o.booking_trade,o.city,o.slot_minutes FROM organizations o JOIN organization_feature_flags f ON f.organization_id=o.id AND f.feature='APPOINTMENTS' AND f.enabled WHERE o.booking_slug=? AND o.booking_enabled",slug);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Page de réservation indisponible");
        return rows.getFirst();
    }

    @GetMapping("/booking/{slug}") @Transactional public Page page(@PathVariable String slug){
        var org=published(slug);
        return new Page((String)org.get("name"),(String)org.get("booking_trade"),(String)org.get("city"),(int)org.get("slot_minutes"),bookings.freeSlots((UUID)org.get("id")));
    }

    @PostMapping("/booking/{slug}") @Transactional public Created book(@PathVariable String slug,@Valid @RequestBody Request request){
        UUID org=(UUID)published(slug).get("id");
        db.queryForObject("SELECT id FROM organizations WHERE id=? FOR UPDATE",UUID.class,org);
        var slot=bookings.freeSlots(org).stream().filter(s->s.startsAt().toInstant().equals(request.startsAt().toInstant())).findFirst()
                .orElseThrow(()->new ResponseStatusException(HttpStatus.CONFLICT,"Ce créneau n'est plus disponible"));
        String email=request.email().trim().toLowerCase();
        if(db.queryForObject("SELECT count(*) FROM bookings WHERE organization_id=? AND email=? AND status='PENDING'",Integer.class,org,email)>=3)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Trois demandes sont déjà en attente pour cette adresse e-mail");
        byte[] bytes=new byte[32];random.nextBytes(bytes);String token=HexFormat.of().formatHex(bytes);
        Instant start=slot.startsAt().toInstant(),deadline=Instant.now().plus(ANSWER_DELAY);
        if(deadline.isAfter(start))deadline=start;
        try{
            db.update("INSERT INTO bookings(organization_id,starts_at,ends_at,name,email,phone,address,postcode,city,access_notes,description,token_hash,expires_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    org,slot.startsAt(),slot.endsAt(),request.name().trim(),email,request.phone().trim(),request.address().trim(),request.postcode().trim(),request.city().trim(),request.accessNotes(),request.description().trim(),hash(token),deadline.atOffset(ZoneOffset.UTC));
        }catch(DataIntegrityViolationException ex){throw new ResponseStatusException(HttpStatus.CONFLICT,"Ce créneau n'est plus disponible");}
        String when=BookingService.describe(start);
        notifications.queueForOwners(org,"Nouvelle demande de rendez-vous","Demande pour "+when+".\nRépondez avant "+BookingService.describe(deadline)+" : "+origin+"/bookings",null);
        notifications.queue(org,email,"Votre demande de rendez-vous","Votre demande pour "+when+" est transmise à l'artisan.\nSuivre ou annuler : "+origin+"/rdv/"+token,null);
        return new Created(token);
    }

    @GetMapping("/bookings/{token}") @Transactional public Tracking track(@PathVariable String token){
        var row=find(token);
        return new Tracking((String)row.get("artisan"),(String)row.get("artisan_phone"),instant(row,"starts_at").atZone(BookingService.ZONE).toOffsetDateTime(),(String)row.get("status"),row.get("address")+", "+row.get("postcode")+" "+row.get("city"));
    }

    @PostMapping("/bookings/{token}/cancel") @Transactional public Tracking cancel(@PathVariable String token){
        var row=find(token);UUID org=(UUID)row.get("organization_id");
        int changed=db.update("UPDATE bookings SET status='CANCELLED' WHERE id=? AND status IN ('PENDING','ACCEPTED') AND starts_at>now()",row.get("id"));
        if(changed==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Ce rendez-vous ne peut plus être annulé");
        if(row.get("appointment_id")!=null)db.update("UPDATE appointments SET status='CANCELLED' WHERE organization_id=? AND id=?",org,row.get("appointment_id"));
        notifications.queueForOwners(org,"Rendez-vous annulé par le client","Le rendez-vous de "+BookingService.describe(instant(row,"starts_at"))+" est annulé.",null);
        return track(token);
    }

    private Map<String,Object> find(String token){
        var rows=db.queryForList("SELECT b.id,b.organization_id,b.appointment_id,b.starts_at,b.status,b.address,b.postcode,b.city,o.name AS artisan,o.phone AS artisan_phone FROM bookings b JOIN organizations o ON o.id=b.organization_id WHERE b.token_hash=?",hash(token));
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Rendez-vous introuvable");
        bookings.expire((UUID)rows.getFirst().get("organization_id"));
        var row=rows.getFirst();
        row.put("status",db.queryForObject("SELECT status FROM bookings WHERE id=?",String.class,row.get("id")));
        return row;
    }
    private static Instant instant(Map<String,Object> row,String key){return ((java.sql.Timestamp)row.get(key)).toInstant();}
    private static String hash(String raw){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));}catch(Exception ex){throw new IllegalStateException(ex);}}
}
