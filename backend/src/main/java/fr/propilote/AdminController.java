package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/admin")
public class AdminController {
    private static final List<String> AVAILABLE_FEATURES=List.of("QUOTES","APPOINTMENTS","INVENTORY","MAINTENANCE_REMINDERS","PAYMENT_REMINDERS","FOLLOW_UPS","MISSED_CALLS","MATERIAL_RECEIPTS","PRE_DIAGNOSTICS","DOCUMENT_SUMMARIES","HANDOVER_REPORTS");
    public record Member(UUID id,String displayName,String email,String role) {}
    public record Module(String feature,boolean enabled,boolean available) {}
    public record Overview(String organizationName,int aiMonthlyQuota,int aiUsed,List<Member> members,List<Module> modules) {}
    public record CreateTech(@NotBlank String displayName,@Email @NotBlank String email,@Size(min=12) String password) {}
    public record FlagChange(boolean enabled) {}

    private final JdbcTemplate db;
    private final BCryptPasswordEncoder passwords;

    AdminController(JdbcTemplate db,BCryptPasswordEncoder passwords) { this.db=db;this.passwords=passwords; }

    private SecurityConfig.Principal owner() {
        var principal=SecurityConfig.current();
        if(!"OWNER".equals(principal.role())) throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès réservé au propriétaire");
        return principal;
    }

    @GetMapping public Overview overview() {
        UUID org=owner().organizationId();
        String name=db.queryForObject("SELECT name FROM organizations WHERE id=?",String.class,org);
        int quota=db.queryForObject("SELECT ai_monthly_quota FROM organizations WHERE id=?",Integer.class,org);
        Integer used=db.queryForObject("SELECT COALESCE((SELECT request_count FROM ai_usage WHERE organization_id=? AND month_start=?),0)",Integer.class,org,LocalDate.now().withDayOfMonth(1));
        List<Member> members=db.query("SELECT id,display_name,email,role FROM users WHERE organization_id=? ORDER BY created_at",(rs,n)->new Member(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4)),org);
        List<Module> modules=db.query("SELECT feature,enabled FROM organization_feature_flags WHERE organization_id=? ORDER BY feature",(rs,n)->new Module(rs.getString(1),rs.getBoolean(2),AVAILABLE_FEATURES.contains(rs.getString(1))),org);
        return new Overview(name,quota,used==null?0:used,members,modules);
    }

    @PostMapping("/members") @Transactional public Member createTech(@Valid @RequestBody CreateTech body) {
        var actor=owner();String email=body.email().trim().toLowerCase();
        if(db.queryForObject("SELECT count(*) FROM users WHERE email=?",Integer.class,email)>0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Adresse déjà utilisée");
        UUID id=UUID.randomUUID();String displayName=body.displayName().trim();
        db.update("INSERT INTO users(id,organization_id,email,password_hash,display_name,role) VALUES (?,?,?,?,?,'TECH')",id,actor.organizationId(),email,passwords.encode(body.password()),displayName);
        audit(actor,"TEAM_MEMBER_CREATED",id);
        return new Member(id,displayName,email,"TECH");
    }

    @PutMapping("/features/{feature}") @Transactional public Module setFeature(@PathVariable String feature,@RequestBody FlagChange change) {
        var actor=owner();
        if(!AVAILABLE_FEATURES.contains(feature)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Module indisponible");
        int count=db.update("UPDATE organization_feature_flags SET enabled=? WHERE organization_id=? AND feature=?",change.enabled(),actor.organizationId(),feature);
        if(count==0) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Module introuvable");
        audit(actor,"FEATURE_FLAG_CHANGED",null);
        return new Module(feature,change.enabled(),true);
    }

    private void audit(SecurityConfig.Principal actor,String action,UUID subject) {
        db.update("INSERT INTO audit_logs(organization_id,actor_user_id,action,subject_type,subject_id) VALUES (?,?,?,?,?)",actor.organizationId(),actor.userId(),action,subject==null?"FEATURE":"USER",subject);
    }
}
