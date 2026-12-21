package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/payment-reminders")
public class PaymentReminderController {
    public record Reminder(UUID id,UUID customerId,UUID quoteId,BigDecimal amountDue,OffsetDateTime dueAt,int level,String status) {}
    public record Create(@NotNull UUID customerId,UUID quoteId,@NotNull @DecimalMin("0.01") BigDecimal amountDue,@NotNull OffsetDateTime dueAt,@Min(1) @Max(3) int level) {}
    public record StatusChange(String status) {}
    private final JdbcTemplate db;private final TenantAccess access;
    PaymentReminderController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    private void owner(){if(!"OWNER".equals(SecurityConfig.current().role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès réservé au propriétaire");}
    private Reminder read(java.sql.ResultSet rs) throws java.sql.SQLException{return new Reminder(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getBigDecimal(4),rs.getObject(5,OffsetDateTime.class),rs.getInt(6),rs.getString(7));}
    @GetMapping public List<Reminder> list(){owner();access.feature("PAYMENT_REMINDERS");return db.query("SELECT id,customer_id,quote_id,amount_due,due_at,level,status FROM payment_reminders WHERE organization_id=? ORDER BY due_at LIMIT 300",(rs,n)->read(rs),access.org());}
    @PostMapping public Reminder create(@Valid @RequestBody Create body){owner();access.feature("PAYMENT_REMINDERS");access.belongs("customers",body.customerId());access.belongs("quotes",body.quoteId());UUID id=UUID.randomUUID();db.update("INSERT INTO payment_reminders(id,organization_id,customer_id,quote_id,amount_due,due_at,level) VALUES (?,?,?,?,?,?,?)",id,access.org(),body.customerId(),body.quoteId(),body.amountDue(),body.dueAt(),body.level());return new Reminder(id,body.customerId(),body.quoteId(),body.amountDue(),body.dueAt(),body.level(),"PENDING");}
    @PatchMapping("/{id}") public Reminder status(@PathVariable UUID id,@RequestBody StatusChange body){owner();access.feature("PAYMENT_REMINDERS");if(body.status()==null||!List.of("SENT","PAID","CANCELLED").contains(body.status()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Statut invalide");int updated=db.update("UPDATE payment_reminders SET status=? WHERE organization_id=? AND id=? AND status IN ('PENDING','SENT')",body.status(),access.org(),id);if(updated==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Rappel introuvable ou déjà clôturé");return db.queryForObject("SELECT id,customer_id,quote_id,amount_due,due_at,level,status FROM payment_reminders WHERE organization_id=? AND id=?",(rs,n)->read(rs),access.org(),id);}
}
