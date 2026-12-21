package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/maintenance-reminders")
public class MaintenanceReminderController {
    public record Reminder(UUID id,UUID customerId,UUID jobId,OffsetDateTime dueAt,int recurrenceMonths,String status) {}
    public record Create(@NotNull UUID customerId,UUID jobId,@NotNull OffsetDateTime dueAt,@Min(1) @Max(120) int recurrenceMonths) {}
    public record StatusChange(String status) {}
    private final JdbcTemplate db;private final TenantAccess access;
    MaintenanceReminderController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    private Reminder read(java.sql.ResultSet rs) throws java.sql.SQLException{return new Reminder(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getObject(4,OffsetDateTime.class),rs.getInt(5),rs.getString(6));}
    @GetMapping public List<Reminder> list(){access.feature("MAINTENANCE_REMINDERS");return db.query("SELECT id,customer_id,job_id,due_at,recurrence_months,status FROM maintenance_reminders WHERE organization_id=? ORDER BY due_at LIMIT 300",(rs,n)->read(rs),access.org());}
    @PostMapping public Reminder create(@Valid @RequestBody Create body){access.feature("MAINTENANCE_REMINDERS");access.belongs("customers",body.customerId());access.belongs("jobs",body.jobId());UUID id=UUID.randomUUID();db.update("INSERT INTO maintenance_reminders(id,organization_id,customer_id,job_id,due_at,recurrence_months) VALUES (?,?,?,?,?,?)",id,access.org(),body.customerId(),body.jobId(),body.dueAt(),body.recurrenceMonths());return new Reminder(id,body.customerId(),body.jobId(),body.dueAt(),body.recurrenceMonths(),"PENDING");}
    @PatchMapping("/{id}") public Reminder status(@PathVariable UUID id,@RequestBody StatusChange body){access.feature("MAINTENANCE_REMINDERS");if(body.status()==null||!List.of("SENT","CANCELLED").contains(body.status()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Statut invalide");int updated=db.update("UPDATE maintenance_reminders SET status=? WHERE organization_id=? AND id=? AND status='PENDING'",body.status(),access.org(),id);if(updated==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Rappel introuvable ou déjà traité");return db.queryForObject("SELECT id,customer_id,job_id,due_at,recurrence_months,status FROM maintenance_reminders WHERE organization_id=? AND id=?",(rs,n)->read(rs),access.org(),id);}
}
