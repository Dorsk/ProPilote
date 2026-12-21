package fr.propilote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/follow-ups")
public class FollowUpController {
    public record FollowUp(UUID id,UUID quoteId,UUID customerId,OffsetDateTime dueAt,int stepDays,String status) {}
    private final JdbcTemplate db;private final TenantAccess access;
    FollowUpController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    @GetMapping public List<FollowUp> list(){access.feature("FOLLOW_UPS");return db.query("SELECT id,quote_id,customer_id,due_at,step_days,status FROM follow_ups WHERE organization_id=? ORDER BY due_at LIMIT 300",(rs,n)->new FollowUp(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getObject(4,OffsetDateTime.class),rs.getInt(5),rs.getString(6)),access.org());}
}
