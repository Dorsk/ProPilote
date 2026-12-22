package fr.propilote;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.jdbc.core.JdbcTemplate;
import java.io.IOException;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Configuration
public class SecurityConfig {
    @Bean BCryptPasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
    @Bean JwtService jwtService(@Value("${app.jwt-secret}") String secret) { return new JwtService(secret); }
    @Bean CorsConfigurationSource corsSource(@Value("${app.frontend-origin}") String origin) {
        CorsConfiguration c = new CorsConfiguration(); c.setAllowedOrigins(List.of(origin));
        c.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
        c.setAllowedHeaders(List.of("Authorization","Content-Type")); c.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource(); source.registerCorsConfiguration("/**",c); return source;
    }
    @Bean SecurityFilterChain filterChain(HttpSecurity http, JwtService jwt,JdbcTemplate db) throws Exception {
        return http.csrf(csrf -> csrf.disable()).cors(cors -> {}).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a.requestMatchers("/api/auth/**","/api/public/**","/api/client/**","/actuator/health","/v3/api-docs/**","/swagger-ui/**").permitAll()
                .requestMatchers(HttpMethod.OPTIONS,"/**").permitAll().anyRequest().authenticated())
            .addFilterBefore(new RateFilter(), org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(new JwtFilter(jwt,db), org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class)
            .build();
    }
    public record Principal(UUID userId, UUID organizationId, String role) {}
    public static final class JwtService {
        private final Algorithm algorithm;
        JwtService(String secret) { if(secret.length()<32) throw new IllegalArgumentException("JWT_SECRET must be at least 32 characters"); algorithm=Algorithm.HMAC256(secret); }
        String create(Principal p) { return JWT.create().withSubject(p.userId().toString()).withClaim("org",p.organizationId().toString()).withClaim("role",p.role()).withExpiresAt(Date.from(Instant.now().plusSeconds(900))).sign(algorithm); }
        Principal verify(String token) throws JWTVerificationException {
            var decoded=JWT.require(algorithm).build().verify(token);
            return new Principal(UUID.fromString(decoded.getSubject()),UUID.fromString(decoded.getClaim("org").asString()),decoded.getClaim("role").asString());
        }
    }
    static final class JwtFilter extends OncePerRequestFilter {
        private final JwtService jwt; private final JdbcTemplate db;
        JwtFilter(JwtService jwt,JdbcTemplate db) { this.jwt=jwt;this.db=db; }
        @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
            String header=request.getHeader("Authorization");
            if(header!=null && header.startsWith("Bearer ")) try {
                Principal p=jwt.verify(header.substring(7));
                if(db.queryForObject("SELECT count(*) FROM users WHERE id=? AND organization_id=? AND role=? AND disabled_at IS NULL",Integer.class,p.userId(),p.organizationId(),p.role())==0) throw new IllegalArgumentException("Inactive principal");
                var auth=new UsernamePasswordAuthenticationToken(p,null,List.of(new SimpleGrantedAuthority("ROLE_"+p.role())));
                auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request)); SecurityContextHolder.getContext().setAuthentication(auth);
            } catch(JWTVerificationException | IllegalArgumentException ignored) { SecurityContextHolder.clearContext(); }
            chain.doFilter(request,response);
        }
    }
    static final class RateFilter extends OncePerRequestFilter {
        private record Window(long minute,int count) {}
        private final java.util.concurrent.ConcurrentHashMap<String,Window> attempts=new java.util.concurrent.ConcurrentHashMap<>();
        @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
            String path=request.getRequestURI();if(path.equals("/api/public/stripe/webhook")){chain.doFilter(request,response);return;}
            if(path.startsWith("/api/auth/")||path.startsWith("/api/public/")||path.equals("/api/client/login")||path.equals("/api/client/register")){
                long minute=System.currentTimeMillis()/60000;String key=request.getRemoteAddr()+":"+path;
                Window w=attempts.compute(key,(k,old)->old==null||old.minute()!=minute?new Window(minute,1):new Window(minute,old.count()+1));
                if(w.count()>20){response.sendError(429,"Trop de requêtes");return;}
                if(attempts.size()>10000)attempts.entrySet().removeIf(e->e.getValue().minute()<minute-2);
            }chain.doFilter(request,response);
        }
    }
    public static Principal current() { return (Principal) SecurityContextHolder.getContext().getAuthentication().getPrincipal(); }
}
