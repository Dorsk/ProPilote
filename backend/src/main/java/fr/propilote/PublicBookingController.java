package fr.propilote;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Pages ouvertes aux particuliers : elles n'exposent que le profil public, les avis et les heures libres. */
@RestController @RequestMapping("/api/public")
public class PublicBookingController {
    public record Review(String author,int rating,String comment,OffsetDateTime createdAt) {}
    public record Page(String name,List<String> trades,String city,int slotMinutes,Double rating,int reviewCount,List<Review> reviews,List<BookingService.Slot> slots) {}
    public record Request(@NotNull OffsetDateTime startsAt,@NotBlank @Size(max=160) String name,@NotBlank @Email @Size(max=320) String email,
                          @NotBlank @Size(max=40) @Pattern(regexp="^\\+?[0-9 .()-]{6,}$") String phone,@NotBlank @Size(max=250) String address,
                          @NotBlank @Size(max=20) String postcode,@NotBlank @Size(max=120) String city,@Size(max=300) String accessNotes,
                          @NotBlank @Size(max=1000) String description) {}
    public record Created(String token) {}
    public record Tracking(String artisan,String artisanPhone,String artisanSlug,OffsetDateTime startsAt,String status,String address,int photoCount,boolean canReview,Integer rating) {}
    public record NewTime(@NotNull OffsetDateTime startsAt) {}
    public record Rating(@Min(1) @Max(5) int rating,@Size(max=1000) String comment) {}
    private static final Duration ANSWER_DELAY=Duration.ofHours(24);
    private final JdbcTemplate db;private final BookingService bookings;private final NotificationService notifications;private final ClientController clients;
    private final StorageService storage;private final String origin;
    PublicBookingController(JdbcTemplate db,BookingService bookings,NotificationService notifications,ClientController clients,StorageService storage,@Value("${app.frontend-origin}") String origin){
        this.db=db;this.bookings=bookings;this.notifications=notifications;this.clients=clients;this.storage=storage;this.origin=origin;
    }

    private Map<String,Object> published(String slug){
        var rows=db.queryForList("SELECT o.id,o.name,o.city,o.slot_minutes FROM organizations o JOIN organization_feature_flags f ON f.organization_id=o.id AND f.feature='APPOINTMENTS' AND f.enabled WHERE o.booking_slug=? AND o.booking_enabled",slug);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Page de réservation indisponible");
        return rows.getFirst();
    }

    @GetMapping("/trades") public List<String> trades(){return Trades.ALL;}

    @GetMapping("/booking/{slug}") @Transactional public Page page(@PathVariable String slug){
        var org=published(slug);UUID id=(UUID)org.get("id");
        var trades=db.queryForList("SELECT trade FROM organization_trades WHERE organization_id=? ORDER BY trade",String.class,id);
        var stats=db.queryForMap("SELECT round(avg(rating),1)::float8 AS rating,count(*)::int AS total FROM reviews WHERE organization_id=?",id);
        // Seul le prénom de l'auteur est publié.
        var reviews=db.query("SELECT split_part(b.name,' ',1),r.rating,r.comment,r.created_at FROM reviews r JOIN bookings b ON b.id=r.booking_id WHERE r.organization_id=? ORDER BY r.created_at DESC LIMIT 10",
                (rs,n)->new Review(rs.getString(1),rs.getInt(2),rs.getString(3),rs.getObject(4,OffsetDateTime.class)),id);
        return new Page((String)org.get("name"),trades,(String)org.get("city"),(int)org.get("slot_minutes"),(Double)stats.get("rating"),(int)stats.get("total"),reviews,bookings.freeSlots(id));
    }

    @PostMapping("/booking/{slug}") @Transactional public Created book(@PathVariable String slug,@Valid @RequestBody Request request,HttpServletRequest http){
        UUID org=(UUID)published(slug).get("id");
        lock(org);
        var slot=bookings.freeSlot(org,request.startsAt());
        String email=request.email().trim().toLowerCase();
        if(db.queryForObject("SELECT count(*) FROM bookings WHERE organization_id=? AND email=? AND status='PENDING'",Integer.class,org,email)>=3)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Trois demandes sont déjà en attente pour cette adresse e-mail");
        String token=Tokens.random();
        Instant start=slot.startsAt().toInstant(),deadline=deadline(start,ANSWER_DELAY);
        UUID client=clients.current(http).orElse(null),booking=UUID.randomUUID();
        try{
            db.update("INSERT INTO bookings(id,organization_id,starts_at,ends_at,name,email,phone,address,postcode,city,access_notes,description,token_hash,expires_at,client_id) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    booking,org,slot.startsAt(),slot.endsAt(),request.name().trim(),email,request.phone().trim(),request.address().trim(),request.postcode().trim(),request.city().trim(),request.accessNotes(),request.description().trim(),
                    Tokens.hash(token),deadline.atOffset(ZoneOffset.UTC),client);
        }catch(DataIntegrityViolationException ex){throw new ResponseStatusException(HttpStatus.CONFLICT,"Ce créneau n'est plus disponible");}
        ActivityLog.context(http,org,null,client,booking);
        String when=BookingService.describe(start);
        notifications.queueForOwners(org,"Nouvelle demande de rendez-vous","Demande pour "+when+".\nRépondez avant "+BookingService.describe(deadline)+" : "+origin+"/bookings",null);
        notifications.queue(org,email,"Votre demande de rendez-vous","Votre demande pour "+when+" est transmise à l'artisan.\nSuivre, déplacer ou annuler : "+origin+"/rdv/"+token,null);
        return new Created(token);
    }

    // {ref} est soit le jeton du lien reçu par e-mail, soit l'identifiant d'une demande du compte connecté.
    @GetMapping("/bookings/{ref}") @Transactional public Tracking track(@PathVariable String ref,HttpServletRequest http){return tracking(find(ref,http));}

    @PostMapping("/bookings/{ref}/cancel") @Transactional public Tracking cancel(@PathVariable String ref,HttpServletRequest http){
        var row=find(ref,http);UUID org=(UUID)row.get("organization_id"),id=(UUID)row.get("id");
        int changed=db.update("UPDATE bookings SET status='CANCELLED' WHERE id=? AND status IN ('PENDING','PROPOSED','ACCEPTED') AND starts_at>now()",id);
        if(changed==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Ce rendez-vous ne peut plus être annulé");
        bookings.releaseAppointment(org,id);
        notifications.queueForOwners(org,"Rendez-vous annulé par le client","Le rendez-vous de "+BookingService.describe(instant(row,"starts_at"))+" est annulé.",null);
        return track(ref,http);
    }

    @PostMapping("/bookings/{ref}/reschedule") @Transactional public Tracking reschedule(@PathVariable String ref,@Valid @RequestBody NewTime body,HttpServletRequest http){
        var row=find(ref,http);UUID org=(UUID)row.get("organization_id"),id=(UUID)row.get("id");
        lock(org);
        if(!List.of("PENDING","PROPOSED","ACCEPTED").contains((String)row.get("status"))||instant(row,"starts_at").isBefore(Instant.now()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Ce rendez-vous ne peut plus être déplacé");
        var slot=bookings.freeSlot(org,body.startsAt());
        bookings.releaseAppointment(org,id);
        Instant deadline=deadline(slot.startsAt().toInstant(),ANSWER_DELAY);
        try{db.update("UPDATE bookings SET starts_at=?,ends_at=?,status='PENDING',expires_at=? WHERE id=?",slot.startsAt(),slot.endsAt(),deadline.atOffset(ZoneOffset.UTC),id);}
        catch(DataIntegrityViolationException ex){throw new ResponseStatusException(HttpStatus.CONFLICT,"Ce créneau n'est plus disponible");}
        notifications.queueForOwners(org,"Demande de déplacement","Le client souhaite déplacer son rendez-vous à "+BookingService.describe(slot.startsAt().toInstant())+".\n"+origin+"/bookings",null);
        return track(ref,http);
    }

    @PostMapping("/bookings/{ref}/confirm") @Transactional public Tracking confirmProposal(@PathVariable String ref,HttpServletRequest http){
        var row=find(ref,http);
        db.queryForList("SELECT id FROM bookings WHERE id=? FOR UPDATE",row.get("id"));
        if(!"PROPOSED".equals(db.queryForObject("SELECT status FROM bookings WHERE id=?",String.class,row.get("id"))))throw new ResponseStatusException(HttpStatus.CONFLICT,"Aucune proposition en attente");
        bookings.confirm((UUID)row.get("organization_id"),(UUID)row.get("id"));
        return track(ref,http);
    }

    @PostMapping(value="/bookings/{ref}/photos",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @Transactional
    public Tracking photos(@PathVariable String ref,@RequestPart("photos") List<MultipartFile> photos,HttpServletRequest http) throws IOException {
        var row=find(ref,http);UUID org=(UUID)row.get("organization_id"),id=(UUID)row.get("id");
        db.queryForList("SELECT id FROM bookings WHERE id=? FOR UPDATE",id);
        if(!"PENDING".equals(row.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Les photos s'ajoutent tant que la demande est en attente");
        if(db.queryForObject("SELECT count(*) FROM booking_photos WHERE booking_id=?",Integer.class,id)+photos.size()>3)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Trois photos au maximum");
        for(MultipartFile photo:photos){
            String path=storage.store(org,photo);
            if(path.endsWith(".pdf")){storage.delete(org,path);throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Seules les images sont acceptées");}
            db.update("INSERT INTO booking_photos(organization_id,booking_id,storage_path) VALUES (?,?,?)",org,id,path);
        }
        return track(ref,http);
    }

    @PostMapping("/bookings/{ref}/review") @Transactional public Tracking review(@PathVariable String ref,@Valid @RequestBody Rating body,HttpServletRequest http){
        var row=find(ref,http);
        if(!tracking(row).canReview())throw new ResponseStatusException(HttpStatus.CONFLICT,"Un avis se donne une fois, après le rendez-vous");
        db.update("INSERT INTO reviews(booking_id,organization_id,rating,comment) VALUES (?,?,?,?) ON CONFLICT (booking_id) DO NOTHING",row.get("id"),row.get("organization_id"),body.rating(),body.comment());
        return track(ref,http);
    }

    private Tracking tracking(Map<String,Object> row){
        UUID id=(UUID)row.get("id");
        var rating=db.queryForList("SELECT rating FROM reviews WHERE booking_id=?",Integer.class,id);
        boolean over="ACCEPTED".equals(row.get("status"))&&instant(row,"ends_at").isBefore(Instant.now());
        return new Tracking((String)row.get("artisan"),(String)row.get("artisan_phone"),(String)row.get("booking_slug"),instant(row,"starts_at").atZone(BookingService.ZONE).toOffsetDateTime(),(String)row.get("status"),
                row.get("address")+", "+row.get("postcode")+" "+row.get("city"),db.queryForObject("SELECT count(*) FROM booking_photos WHERE booking_id=?",Integer.class,id),over&&rating.isEmpty(),rating.isEmpty()?null:rating.getFirst());
    }

    private Map<String,Object> find(String ref,HttpServletRequest http){
        String select="SELECT b.id,b.organization_id,b.starts_at,b.ends_at,b.status,b.address,b.postcode,b.city,o.name AS artisan,o.phone AS artisan_phone,o.booking_slug FROM bookings b JOIN organizations o ON o.id=b.organization_id WHERE ";
        List<Map<String,Object>> rows=List.of();
        if(ref.matches("[0-9a-f]{64}"))rows=db.queryForList(select+"b.token_hash=?",Tokens.hash(ref));
        else if(ref.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")){
            var client=clients.current(http);
            if(client.isPresent())rows=db.queryForList(select+"b.id=? AND b.client_id=?",UUID.fromString(ref),client.get());
        }
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Rendez-vous introuvable");
        var row=rows.getFirst();
        bookings.expire((UUID)row.get("organization_id"));
        ActivityLog.context(http,(UUID)row.get("organization_id"),null,clients.current(http).orElse(null),(UUID)row.get("id"));
        row.put("status",db.queryForObject("SELECT status FROM bookings WHERE id=?",String.class,row.get("id")));
        return row;
    }
    private void lock(UUID org){db.queryForObject("SELECT id FROM organizations WHERE id=? FOR UPDATE",UUID.class,org);}
    private static Instant deadline(Instant start,Duration delay){Instant limit=Instant.now().plus(delay);return limit.isAfter(start)?start:limit;}
    private static Instant instant(Map<String,Object> row,String key){return ((java.sql.Timestamp)row.get(key)).toInstant();}
}
