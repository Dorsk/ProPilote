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
    public record Member(UUID id,String displayName,String email,String role,boolean active) {}
    public record Activation(boolean active) {}
    public record Delivery(String channel,long waiting,long failed,long sent) {}
    public record Entry(String action,String actor,java.time.OffsetDateTime at) {}
    public record Review(int rating,String comment,String author,java.time.OffsetDateTime at) {}
    public record Activity(boolean emailConfigured,boolean smsConfigured,boolean googleConfigured,boolean microsoftConfigured,List<Delivery> deliveries,List<Entry> journal,List<Review> reviews) {}
    public record Module(String feature,boolean enabled,boolean available) {}
    public record Overview(String organizationName,int aiMonthlyQuota,int aiUsed,List<Member> members,List<Module> modules) {}
    public record CreateTech(@NotBlank String displayName,@Email @NotBlank String email,@Size(min=12) String password) {}
    public record FlagChange(boolean enabled) {}

    private final JdbcTemplate db;
    private final BCryptPasswordEncoder passwords;

    private final NotificationService notifications;
    private final CalendarService calendars;

    AdminController(JdbcTemplate db,BCryptPasswordEncoder passwords,NotificationService notifications,CalendarService calendars) { this.db=db;this.passwords=passwords;this.notifications=notifications;this.calendars=calendars; }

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
        List<Member> members=db.query("SELECT id,display_name,email,role,disabled_at IS NULL FROM users WHERE organization_id=? ORDER BY created_at",(rs,n)->new Member(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getBoolean(5)),org);
        List<Module> modules=db.query("SELECT feature,enabled FROM organization_feature_flags WHERE organization_id=? ORDER BY feature",(rs,n)->new Module(rs.getString(1),rs.getBoolean(2),AVAILABLE_FEATURES.contains(rs.getString(1))),org);
        return new Overview(name,quota,used==null?0:used,members,modules);
    }

    @PostMapping("/members") @Transactional public Member createTech(@Valid @RequestBody CreateTech body) {
        var actor=owner();String email=body.email().trim().toLowerCase();
        if(db.queryForObject("SELECT count(*) FROM users WHERE email=?",Integer.class,email)>0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Adresse déjà utilisée");
        UUID id=UUID.randomUUID();String displayName=body.displayName().trim();
        db.update("INSERT INTO users(id,organization_id,email,password_hash,display_name,role) VALUES (?,?,?,?,?,'TECH')",id,actor.organizationId(),email,passwords.encode(body.password()),displayName);
        audit(actor,"TEAM_MEMBER_CREATED",id);
        return new Member(id,displayName,email,"TECH",true);
    }

    /** Un technicien désactivé perd immédiatement ses accès ; son historique est conservé. */
    @PatchMapping("/members/{id}") @Transactional public void setActive(@PathVariable UUID id,@RequestBody Activation change) {
        var actor=owner();
        int count=db.update("UPDATE users SET disabled_at=CASE WHEN ? THEN NULL ELSE now() END WHERE organization_id=? AND id=? AND role='TECH'",change.active(),actor.organizationId(),id);
        if(count==0) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Technicien introuvable");
        if(!change.active()) {
            db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE organization_id=? AND user_id=? AND revoked_at IS NULL",actor.organizationId(),id);
            db.update("DELETE FROM push_subscriptions WHERE organization_id=? AND user_id=?",actor.organizationId(),id);
        }
        audit(actor,change.active()?"TEAM_MEMBER_ENABLED":"TEAM_MEMBER_DISABLED",id);
    }

    @GetMapping("/activity") public Activity activity() {
        UUID org=owner().organizationId();
        var deliveries=db.query("SELECT channel,count(*) FILTER (WHERE sent_at IS NULL AND attempts<5),count(*) FILTER (WHERE sent_at IS NULL AND attempts>=5),count(*) FILTER (WHERE sent_at IS NOT NULL) FROM notification_outbox WHERE organization_id=? GROUP BY channel ORDER BY channel",
                (rs,n)->new Delivery(rs.getString(1),rs.getLong(2),rs.getLong(3),rs.getLong(4)),org);
        var journal=db.query("SELECT a.action,u.display_name,a.created_at FROM audit_logs a LEFT JOIN users u ON u.id=a.actor_user_id WHERE a.organization_id=? ORDER BY a.created_at DESC LIMIT 30",
                (rs,n)->new Entry(rs.getString(1),rs.getString(2),rs.getObject(3,java.time.OffsetDateTime.class)),org);
        var reviews=db.query("SELECT r.rating,r.comment,b.name,r.created_at FROM reviews r JOIN bookings b ON b.id=r.booking_id WHERE r.organization_id=? ORDER BY r.created_at DESC LIMIT 20",
                (rs,n)->new Review(rs.getInt(1),rs.getString(2),rs.getString(3),rs.getObject(4,java.time.OffsetDateTime.class)),org);
        return new Activity(notifications.emailConfigured(),notifications.smsConfigured(),calendars.configured("google"),calendars.configured("microsoft"),deliveries,journal,reviews);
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
