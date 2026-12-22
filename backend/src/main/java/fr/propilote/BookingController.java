package fr.propilote;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Demandes reçues par l'artisan. L'adresse exacte et les contacts ne sortent qu'après acceptation. */
@RestController @RequestMapping("/api/bookings")
public class BookingController {
    public record Booking(UUID id,OffsetDateTime startsAt,OffsetDateTime endsAt,String status,String name,String postcode,String city,String description,
                          OffsetDateTime expiresAt,String address,String accessNotes,String phone,String email) {}
    private static final String SELECT="SELECT id,starts_at,ends_at,status,name,postcode,city,description,expires_at,address,access_notes,phone,email FROM bookings WHERE organization_id=?";
    private final JdbcTemplate db;private final TenantAccess access;private final BookingService bookings;private final NotificationService notifications;
    BookingController(JdbcTemplate db,TenantAccess access,BookingService bookings,NotificationService notifications){this.db=db;this.access=access;this.bookings=bookings;this.notifications=notifications;}

    private static Booking read(ResultSet rs) throws SQLException {
        boolean accepted="ACCEPTED".equals(rs.getString(4));
        return new Booking(rs.getObject(1,UUID.class),rs.getObject(2,OffsetDateTime.class),rs.getObject(3,OffsetDateTime.class),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getObject(9,OffsetDateTime.class),
                accepted?rs.getString(10):null,accepted?rs.getString(11):null,accepted?rs.getString(12):null,accepted?rs.getString(13):null);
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

    @PostMapping("/{id}/accept") @Transactional public Booking accept(@PathVariable UUID id){
        access.feature("APPOINTMENTS");UUID org=access.org();
        var row=pending(id);
        OffsetDateTime start=row.startsAt(),end=row.endsAt();
        if(db.queryForObject("SELECT count(*) FROM appointments WHERE organization_id=? AND status<>'CANCELLED' AND starts_at<? AND ends_at>?",Integer.class,org,end,start)>0)
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Un autre rendez-vous occupe déjà ce créneau");
        var client=db.queryForMap("SELECT name,email,phone,address,postcode,city FROM bookings WHERE id=? AND organization_id=?",id,org);
        // Fiche existante reprise uniquement si l'e-mail et le téléphone correspondent tous deux.
        var known=db.queryForList("SELECT id FROM customers WHERE organization_id=? AND lower(email)=? AND phone=? AND anonymized_at IS NULL LIMIT 1",UUID.class,org,client.get("email"),client.get("phone"));
        UUID customer=known.isEmpty()?UUID.randomUUID():known.getFirst();
        if(known.isEmpty())db.update("INSERT INTO customers(id,organization_id,name,email,phone,address,postcode,city) VALUES (?,?,?,?,?,?,?,?)",customer,org,client.get("name"),client.get("email"),client.get("phone"),client.get("address"),client.get("postcode"),client.get("city"));
        UUID appointment=UUID.randomUUID();
        String place=client.get("address")+", "+client.get("postcode")+" "+client.get("city");
        db.update("INSERT INTO appointments(id,organization_id,customer_id,starts_at,ends_at,postcode,city,status,address) VALUES (?,?,?,?,?,?,?,'CONFIRMED',?)",appointment,org,customer,start,end,client.get("postcode"),client.get("city"),client.get("address"));
        db.update("UPDATE bookings SET status='ACCEPTED',appointment_id=? WHERE organization_id=? AND id=?",appointment,org,id);
        String company=db.queryForObject("SELECT name FROM organizations WHERE id=?",String.class,org);
        String when=BookingService.describe(start.toInstant());
        notifications.queue(org,(String)client.get("email"),"Rendez-vous confirmé",company+" confirme le rendez-vous de "+when+".",
                NotificationService.calendar(appointment,start.toInstant(),end.toInstant(),"Rendez-vous avec "+company,place));
        notifications.queueForOwners(org,"Rendez-vous ajouté à votre agenda","Rendez-vous de "+when+" : ouvrez la pièce jointe pour l'ajouter à votre agenda.",
                NotificationService.calendar(appointment,start.toInstant(),end.toInstant(),"Intervention : "+client.get("name"),place));
        audit("BOOKING_ACCEPTED",id);
        return one(id);
    }

    @PostMapping("/{id}/refuse") @Transactional public Booking refuse(@PathVariable UUID id){
        access.feature("APPOINTMENTS");
        var row=pending(id);
        String email=db.queryForObject("SELECT email FROM bookings WHERE id=? AND organization_id=?",String.class,id,access.org());
        db.update("UPDATE bookings SET status='REFUSED' WHERE organization_id=? AND id=?",access.org(),id);
        notifications.queue(access.org(),email,"Demande de rendez-vous refusée","L'artisan ne peut pas assurer le rendez-vous de "+BookingService.describe(row.startsAt().toInstant())+".",null);
        audit("BOOKING_REFUSED",id);
        return one(id);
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
