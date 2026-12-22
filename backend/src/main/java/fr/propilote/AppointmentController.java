package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/appointments")
public class AppointmentController {
    public record Appointment(UUID id,UUID customerId,UUID jobId,OffsetDateTime startsAt,OffsetDateTime endsAt,String postcode,String city,String status,String address) {}
    public record Input(@NotNull UUID customerId,UUID jobId,@NotNull OffsetDateTime startsAt,@NotNull OffsetDateTime endsAt,String postcode,String city) {}
    public record Status(String status) {}
    private final JdbcTemplate db;private final TenantAccess access;
    AppointmentController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    private Appointment read(java.sql.ResultSet rs) throws java.sql.SQLException{return new Appointment(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getObject(4,OffsetDateTime.class),rs.getObject(5,OffsetDateTime.class),rs.getString(6),rs.getString(7),rs.getString(8),rs.getString(9));}
    @GetMapping public List<Appointment> list(@RequestParam(required=false) OffsetDateTime from,@RequestParam(required=false) OffsetDateTime to){access.feature("APPOINTMENTS");OffsetDateTime start=from==null?OffsetDateTime.now().minusDays(7):from,end=to==null?start.plusDays(38):to;if(!end.isAfter(start)||end.isAfter(start.plusDays(93)))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Période invalide");return db.query("SELECT id,customer_id,job_id,starts_at,ends_at,postcode,city,status,address FROM appointments WHERE organization_id=? AND starts_at>=? AND starts_at<? ORDER BY starts_at LIMIT 500",(rs,n)->read(rs),access.org(),start,end);}
    @PostMapping public Appointment create(@Valid @RequestBody Input input){access.feature("APPOINTMENTS");if(!input.endsAt().isAfter(input.startsAt()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"La fin doit suivre le début");access.belongs("customers",input.customerId());access.belongs("jobs",input.jobId());UUID id=UUID.randomUUID();db.update("INSERT INTO appointments(id,organization_id,customer_id,job_id,starts_at,ends_at,postcode,city) VALUES (?,?,?,?,?,?,?,?)",id,access.org(),input.customerId(),input.jobId(),input.startsAt(),input.endsAt(),input.postcode(),input.city());return new Appointment(id,input.customerId(),input.jobId(),input.startsAt(),input.endsAt(),input.postcode(),input.city(),"PLANNED",null);}
    @PatchMapping("/{id}") public Appointment status(@PathVariable UUID id,@RequestBody Status body){access.feature("APPOINTMENTS");if(body.status()==null||!List.of("PLANNED","CONFIRMED","DONE","CANCELLED").contains(body.status()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Statut invalide");int updated=db.update("UPDATE appointments SET status=? WHERE organization_id=? AND id=?",body.status(),access.org(),id);if(updated==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Rendez-vous introuvable");return db.queryForObject("SELECT id,customer_id,job_id,starts_at,ends_at,postcode,city,status,address FROM appointments WHERE organization_id=? AND id=?",(rs,n)->read(rs),access.org(),id);}
}
