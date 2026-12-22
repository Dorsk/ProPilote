package fr.propilote;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;

@RestController @RequestMapping("/api/auth")
public class AuthController {
    public record Register(@NotBlank String organizationName,@NotBlank String displayName,@Email @NotBlank String email,@Size(min=12) String password) {}
    public record Login(@Email @NotBlank String email,@NotBlank String password) {}
    public record Session(String accessToken,UUID userId,UUID organizationId,String role) {}
    private final JdbcTemplate db; private final BCryptPasswordEncoder encoder; private final SecurityConfig.JwtService jwt; private final boolean secure;
    private final SecureRandom random=new SecureRandom();
    AuthController(JdbcTemplate db,BCryptPasswordEncoder encoder,SecurityConfig.JwtService jwt,@Value("${app.cookie-secure}") boolean secure) { this.db=db;this.encoder=encoder;this.jwt=jwt;this.secure=secure; }
    @PostMapping("/register") @Transactional public Session register(@Valid @RequestBody Register body,HttpServletRequest request,HttpServletResponse response) {
        String email=body.email().trim().toLowerCase();
        if(db.queryForObject("SELECT count(*) FROM users WHERE email=?",Integer.class,email)>0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Adresse déjà utilisée");
        UUID org=UUID.randomUUID(),user=UUID.randomUUID();
        db.update("INSERT INTO organizations(id,name) VALUES (?,?)",org,body.organizationName().trim());
        db.update("INSERT INTO users(id,organization_id,email,password_hash,display_name,role) VALUES (?,?,?,?,?,'OWNER')",user,org,email,encoder.encode(body.password()),body.displayName().trim());
        for(String flag:new String[]{"QUOTES","PRE_DIAGNOSTICS","APPOINTMENTS","FOLLOW_UPS","MISSED_CALLS","MATERIAL_RECEIPTS","INVENTORY","DOCUMENT_SUMMARIES","HANDOVER_REPORTS","MAINTENANCE_REMINDERS","PAYMENT_REMINDERS"})
            db.update("INSERT INTO organization_feature_flags(organization_id,feature,enabled) VALUES (?,?,?)",org,flag,flag.equals("QUOTES"));
        audit(org,user,"REGISTER"); ActivityLog.context(request,org,user,null,null); return session(new SecurityConfig.Principal(user,org,"OWNER"),response);
    }
    @PostMapping("/login") @Transactional public Session login(@Valid @RequestBody Login body,HttpServletRequest request,HttpServletResponse response) {
        var users=db.query("SELECT id,organization_id,password_hash,role FROM users WHERE email=? AND disabled_at IS NULL",(rs,n)->Map.of("id",rs.getObject("id",UUID.class),"org",rs.getObject("organization_id",UUID.class),"hash",rs.getString("password_hash"),"role",rs.getString("role")),body.email().trim().toLowerCase());
        if(users.isEmpty() || !encoder.matches(body.password(),(String)users.getFirst().get("hash"))) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Identifiants invalides");
        var u=users.getFirst(); UUID org=(UUID)u.get("org"),id=(UUID)u.get("id"); audit(org,id,"LOGIN"); ActivityLog.context(request,org,id,null,null); return session(new SecurityConfig.Principal(id,org,(String)u.get("role")),response);
    }
    @PostMapping("/refresh") @Transactional public Session refresh(@CookieValue(name="refresh_token",required=false) String raw,HttpServletResponse response) {
        if(raw==null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Session expirée");
        var rows=db.query("SELECT r.id,r.organization_id,r.user_id,u.role FROM refresh_tokens r JOIN users u ON u.id=r.user_id AND u.organization_id=r.organization_id WHERE r.token_hash=? AND r.revoked_at IS NULL AND u.disabled_at IS NULL AND r.expires_at>now() FOR UPDATE",(rs,n)->new Object[]{rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getString(4)},hash(raw));
        if(rows.isEmpty()) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Session expirée");
        Object[] row=rows.getFirst(); db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE id=?",row[0]); return session(new SecurityConfig.Principal((UUID)row[2],(UUID)row[1],(String)row[3]),response);
    }
    @PostMapping("/logout") @Transactional public void logout(@CookieValue(name="refresh_token",required=false) String raw,HttpServletRequest request,HttpServletResponse response) {
        if(raw!=null) db.queryForList("SELECT organization_id,user_id FROM refresh_tokens WHERE token_hash=?",hash(raw)).forEach(r->ActivityLog.context(request,(UUID)r.get("organization_id"),(UUID)r.get("user_id"),null,null));
        if(raw!=null) db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE token_hash=?",hash(raw)); cookie(response,"",Duration.ZERO);
    }
    private Session session(SecurityConfig.Principal p,HttpServletResponse response) {
        byte[] bytes=new byte[48];random.nextBytes(bytes);String raw=HexFormat.of().formatHex(bytes);
        db.update("INSERT INTO refresh_tokens(organization_id,user_id,token_hash,expires_at) VALUES (?,?,?,?)",p.organizationId(),p.userId(),hash(raw),java.sql.Timestamp.from(Instant.now().plus(Duration.ofDays(30))));
        cookie(response,raw,Duration.ofDays(30));return new Session(jwt.create(p),p.userId(),p.organizationId(),p.role());
    }
    private void cookie(HttpServletResponse response,String value,Duration age) { response.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from("refresh_token",value).httpOnly(true).secure(secure).sameSite("Strict").path("/api/auth").maxAge(age).build().toString()); }
    private String hash(String raw) { try {return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));}catch(Exception ex){throw new IllegalStateException(ex);} }
    private void audit(UUID org,UUID user,String action) {db.update("INSERT INTO audit_logs(organization_id,actor_user_id,action) VALUES (?,?,?)",org,user,action);}
}
