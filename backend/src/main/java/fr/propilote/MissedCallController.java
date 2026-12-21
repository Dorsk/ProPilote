package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/missed-calls")
public class MissedCallController {
    public record Call(UUID id,UUID customerId,String callerPhone,OffsetDateTime calledAt,String transcription,String summary) {}
    public record Create(UUID customerId,@NotBlank String callerPhone,@NotNull OffsetDateTime calledAt,String transcription,String summary) {}
    private final JdbcTemplate db;private final TenantAccess access;
    MissedCallController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    private Call read(java.sql.ResultSet rs) throws java.sql.SQLException{return new Call(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getObject(4,OffsetDateTime.class),rs.getString(5),rs.getString(6));}
    @GetMapping public List<Call> list(){access.feature("MISSED_CALLS");return db.query("SELECT id,customer_id,caller_phone,called_at,transcription,summary FROM missed_calls WHERE organization_id=? ORDER BY called_at DESC LIMIT 200",(rs,n)->read(rs),access.org());}
    @PostMapping public Call create(@Valid @RequestBody Create body){access.feature("MISSED_CALLS");access.belongs("customers",body.customerId());UUID id=UUID.randomUUID();db.update("INSERT INTO missed_calls(id,organization_id,customer_id,caller_phone,called_at,transcription,summary) VALUES (?,?,?,?,?,?,?)",id,access.org(),body.customerId(),body.callerPhone().trim(),body.calledAt(),body.transcription(),body.summary());return new Call(id,body.customerId(),body.callerPhone().trim(),body.calledAt(),body.transcription(),body.summary());}
}
