package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/** Demandes reçues par l'artisan. L'adresse exacte et les contacts ne sortent qu'après acceptation. */
@RestController @RequestMapping("/api/bookings")
public class BookingController {
    public record Booking(UUID id,OffsetDateTime startsAt,OffsetDateTime endsAt,String status,String name,String postcode,String city,String description,
                          OffsetDateTime expiresAt,String address,String accessNotes,String phone,String email,int photoCount) {}
    public record Proposal(@NotNull OffsetDateTime startsAt) {}
    private static final String SELECT="SELECT id,starts_at,ends_at,status,name,postcode,city,description,expires_at,address,access_notes,phone,email,(SELECT count(*) FROM booking_photos p WHERE p.booking_id=bookings.id) FROM bookings WHERE organization_id=?";
    private final JdbcTemplate db;private final TenantAccess access;private final BookingService bookings;private final NotificationService notifications;
    private final StorageService storage;private final String origin;
    BookingController(JdbcTemplate db,TenantAccess access,BookingService bookings,NotificationService notifications,StorageService storage,@Value("${app.frontend-origin}") String origin){
        this.db=db;this.access=access;this.bookings=bookings;this.notifications=notifications;this.storage=storage;this.origin=origin;
    }

    private static Booking read(ResultSet rs) throws SQLException {
        boolean accepted="ACCEPTED".equals(rs.getString(4));
        return new Booking(rs.getObject(1,UUID.class),rs.getObject(2,OffsetDateTime.class),rs.getObject(3,OffsetDateTime.class),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getObject(9,OffsetDateTime.class),
                accepted?rs.getString(10):null,accepted?rs.getString(11):null,accepted?rs.getString(12):null,accepted?rs.getString(13):null,rs.getInt(14));
    }
    private Booking one(UUID id){
        var rows=db.query(SELECT+" AND id=?",(rs,n)->read(rs),access.org(),id);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Demande introuvable");
        return rows.getFirst();
    }

    @GetMapping @Transactional public List<Booking> list(){
        access.feature("APPOINTMENTS");bookings.expire(access.org());
        return db.query(SELECT+" AND ends_at>now()-interval '7 days' ORDER BY (status<>'PENDING'),starts_at LIMIT 200",(rs,n)->read(rs),access.org());
    }

    /** Créneaux que l'artisan peut proposer à la place. */
    @GetMapping("/slots") @Transactional public List<BookingService.Slot> slots(){access.feature("APPOINTMENTS");return bookings.freeSlots(access.org());}

    @PostMapping("/{id}/accept") @Transactional public Booking accept(@PathVariable UUID id){
        access.feature("APPOINTMENTS");
        pending(id);
        bookings.confirm(access.org(),id);
        audit("BOOKING_ACCEPTED",id);
        return one(id);
    }

    @PostMapping("/{id}/refuse") @Transactional public Booking refuse(@PathVariable UUID id){
        access.feature("APPOINTMENTS");
        var row=pending(id);
        var client=db.queryForMap("SELECT email,phone FROM bookings WHERE id=? AND organization_id=?",id,access.org());
        db.update("UPDATE bookings SET status='REFUSED' WHERE organization_id=? AND id=?",access.org(),id);
        notifications.queueForClient(access.org(),(String)client.get("email"),(String)client.get("phone"),"Demande de rendez-vous refusée","L'artisan ne peut pas assurer le rendez-vous de "+BookingService.describe(row.startsAt().toInstant())+".",null);
        audit("BOOKING_REFUSED",id);
        return one(id);
    }

    @PostMapping("/{id}/propose") @Transactional public Booking propose(@PathVariable UUID id,@Valid @RequestBody Proposal body){
        access.feature("APPOINTMENTS");UUID org=access.org();
        db.queryForObject("SELECT id FROM organizations WHERE id=? FOR UPDATE",UUID.class,org);
        pending(id);
        var slot=bookings.freeSlot(org,body.startsAt());
        Instant deadline=Instant.now().plus(Duration.ofHours(48));
        if(deadline.isAfter(slot.startsAt().toInstant()))deadline=slot.startsAt().toInstant();
        var client=db.queryForMap("SELECT email,phone FROM bookings WHERE id=?",id);
        try{db.update("UPDATE bookings SET starts_at=?,ends_at=?,status='PROPOSED',expires_at=? WHERE organization_id=? AND id=?",slot.startsAt(),slot.endsAt(),deadline.atOffset(ZoneOffset.UTC),org,id);}
        catch(DataIntegrityViolationException ex){throw new ResponseStatusException(HttpStatus.CONFLICT,"Ce créneau n'est plus disponible");}
        notifications.queueForClient(org,(String)client.get("email"),(String)client.get("phone"),"Autre créneau proposé",
                "L'artisan vous propose "+BookingService.describe(slot.startsAt().toInstant())+". Acceptez ou annulez avec le lien de suivi reçu par e-mail.",null);
        audit("BOOKING_PROPOSED",id);
        return one(id);
    }

    @GetMapping("/{id}/photos/{index}") public ResponseEntity<byte[]> photo(@PathVariable UUID id,@PathVariable int index) throws IOException {
        access.feature("APPOINTMENTS");
        var paths=db.queryForList("SELECT storage_path FROM booking_photos WHERE organization_id=? AND booking_id=? ORDER BY storage_path",String.class,access.org(),id);
        if(index<0||index>=paths.size())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Photo introuvable");
        String path=paths.get(index);
        return ResponseEntity.ok().contentType(path.endsWith(".png")?MediaType.IMAGE_PNG:MediaType.IMAGE_JPEG).body(storage.load(access.org(),path));
    }

    private Booking pending(UUID id){
        bookings.expire(access.org());
        db.queryForList("SELECT id FROM bookings WHERE organization_id=? AND id=? FOR UPDATE",access.org(),id);
        Booking row=one(id);
        if(!row.status().equals("PENDING"))throw new ResponseStatusException(HttpStatus.CONFLICT,"Cette demande n'est plus en attente");
        return row;
    }
    private void audit(String action,UUID id){
        db.update("INSERT INTO audit_logs(organization_id,actor_user_id,action,subject_type,subject_id) VALUES (?,?,?,'BOOKING',?)",access.org(),SecurityConfig.current().userId(),action,id);
    }
}
