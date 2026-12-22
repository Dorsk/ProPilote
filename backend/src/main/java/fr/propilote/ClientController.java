package fr.propilote;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Comptes facultatifs des particuliers, séparés des comptes artisans.
 * Seules les demandes faites en étant connecté sont rattachées au compte : l'adresse e-mail n'est pas vérifiée.
 */
@RestController @RequestMapping("/api/client")
public class ClientController {
    private static final String COOKIE="client_session";
    private static final Duration LIFETIME=Duration.ofDays(30);
    public record Register(@NotBlank @Size(max=160) String name,@NotBlank @Email @Size(max=320) String email,@Size(min=12,max=72) String password) {}
    public record Login(@NotBlank String email,@NotBlank String password) {}
    public record Profile(@NotBlank @Size(max=160) String name,@Size(max=40) String phone,@Size(max=250) String address,@Size(max=20) String postcode,@Size(max=120) String city) {}
    public record Account(String email,String name,String phone,String address,String postcode,String city) {}
    public record Booking(UUID id,String artisan,OffsetDateTime startsAt,String status,String address) {}
    private final JdbcTemplate db;private final BCryptPasswordEncoder encoder;private final boolean secure;
    ClientController(JdbcTemplate db,BCryptPasswordEncoder encoder,@Value("${app.cookie-secure}") boolean secure){this.db=db;this.encoder=encoder;this.secure=secure;}

    Optional<UUID> current(HttpServletRequest request){
        if(request.getCookies()==null)return Optional.empty();
        return Arrays.stream(request.getCookies()).filter(c->c.getName().equals(COOKIE)).findFirst()
                .flatMap(c->db.queryForList("SELECT client_id FROM client_sessions WHERE token_hash=? AND expires_at>now()",UUID.class,Tokens.hash(c.getValue())).stream().findFirst());
    }
    private UUID required(HttpServletRequest request){
        return current(request).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Connexion requise"));
    }

    @PostMapping("/register") @Transactional public Account register(@Valid @RequestBody Register body,HttpServletRequest request,HttpServletResponse response){
        String email=body.email().trim().toLowerCase();
        UUID id=UUID.randomUUID();
        int created=db.update("INSERT INTO client_accounts(id,email,password_hash,name) VALUES (?,?,?,?) ON CONFLICT (email) DO NOTHING",id,email,encoder.encode(body.password()),body.name().trim());
        if(created==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Adresse déjà utilisée");
        ActivityLog.context(request,null,null,id,null);open(id,response);return account(id);
    }
    @PostMapping("/login") @Transactional public Account login(@Valid @RequestBody Login body,HttpServletRequest request,HttpServletResponse response){
        var rows=db.queryForList("SELECT id,password_hash FROM client_accounts WHERE email=?",body.email().trim().toLowerCase());
        if(rows.isEmpty()||!encoder.matches(body.password(),(String)rows.getFirst().get("password_hash")))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Identifiants invalides");
        UUID id=(UUID)rows.getFirst().get("id");ActivityLog.context(request,null,null,id,null);open(id,response);return account(id);
    }
    @PostMapping("/logout") @Transactional public void logout(HttpServletRequest request,HttpServletResponse response){
        current(request).ifPresent(id->{ActivityLog.context(request,null,null,id,null);db.update("DELETE FROM client_sessions WHERE client_id=?",id);});
        cookie(response,"",Duration.ZERO);
    }
    @GetMapping("/me") public Account me(HttpServletRequest request){return account(required(request));}
    @PutMapping("/me") @Transactional public Account update(@Valid @RequestBody Profile body,HttpServletRequest request){
        UUID id=required(request);
        ActivityLog.context(request,null,null,id,null);
        db.update("UPDATE client_accounts SET name=?,phone=?,address=?,postcode=?,city=? WHERE id=?",body.name().trim(),body.phone(),body.address(),body.postcode(),body.city(),id);
        return account(id);
    }
    /** Suppression du compte : les rendez-vous restent chez les artisans, sans lien avec le compte. */
    @DeleteMapping("/me") @Transactional public void delete(HttpServletRequest request,HttpServletResponse response){
        UUID id=required(request);
        ActivityLog.context(request,null,null,id,null);
        db.update("DELETE FROM client_accounts WHERE id=?",id);
        cookie(response,"",Duration.ZERO);
    }
    @GetMapping("/bookings") public List<Booking> bookings(HttpServletRequest request){
        return db.query("SELECT b.id,o.name,b.starts_at,b.status,b.address,b.postcode,b.city FROM bookings b JOIN organizations o ON o.id=b.organization_id WHERE b.client_id=? ORDER BY b.starts_at DESC LIMIT 100",
                (rs,n)->new Booking(rs.getObject(1,UUID.class),rs.getString(2),rs.getObject(3,OffsetDateTime.class),rs.getString(4),rs.getString(5)+", "+rs.getString(6)+" "+rs.getString(7)),required(request));
    }

    private Account account(UUID id){
        return db.queryForObject("SELECT email,name,phone,address,postcode,city FROM client_accounts WHERE id=?",(rs,n)->new Account(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6)),id);
    }
    private void open(UUID id,HttpServletResponse response){
        String token=Tokens.random();
        db.update("DELETE FROM client_sessions WHERE expires_at<now()");
        db.update("INSERT INTO client_sessions(token_hash,client_id,expires_at) VALUES (?,?,?)",Tokens.hash(token),id,java.sql.Timestamp.from(Instant.now().plus(LIFETIME)));
        cookie(response,token,LIFETIME);
    }
    private void cookie(HttpServletResponse response,String value,Duration age){
        response.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from(COOKIE,value).httpOnly(true).secure(secure).sameSite("Strict").path("/api").maxAge(age).build().toString());
    }
}
