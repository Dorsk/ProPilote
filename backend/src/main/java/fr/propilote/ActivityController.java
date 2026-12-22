package fr.propilote;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Consultation du journal. Le propriétaire voit son entreprise ; l'exploitant de la plateforme
 * (PLATFORM_ADMIN_EMAILS) voit toutes les entreprises, sans les noms des particuliers.
 */
@RestController @RequestMapping("/api/admin")
public class ActivityController implements ApplicationRunner {
    private static final int PAGE=50,EXPORT=10000;
    public record Entry(OffsetDateTime at,String actorType,String actor,String feature,String featureLabel,String label,String organization) {}
    public record Feature(String code,String label) {}
    public record Result(List<Entry> entries,long total,int pageSize,List<Feature> features,boolean platform) {}
    public record Company(String name,String status,OffsetDateTime periodEnd,int users,OffsetDateTime createdAt) {}
    private record Filter(String where,List<Object> args,boolean all) {}

    private final JdbcTemplate db;private final String admins;
    ActivityController(JdbcTemplate db,@Value("${app.platform-admin-emails:}") String admins){this.db=db;this.admins=admins;}

    /** Le droit n'est donné qu'à des comptes qui existent déjà au démarrage : l'adresse e-mail n'est pas vérifiée. */
    @Override @Transactional public void run(ApplicationArguments args){
        db.update("UPDATE users SET platform_admin=false WHERE platform_admin");
        Arrays.stream(admins.split(",")).map(e->e.trim().toLowerCase()).filter(e->!e.isEmpty())
                .forEach(e->db.update("UPDATE users SET platform_admin=true WHERE email=?",e));
    }

    @GetMapping("/log") public Result log(@RequestParam(required=false) String feature,@RequestParam(required=false) String actor,
            @RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,@RequestParam(defaultValue="false") boolean all,@RequestParam(defaultValue="0") int page){
        var filter=filter(feature,actor,from,to,all);
        long total=db.queryForObject("SELECT count(*) FROM activity_log a"+filter.where(),Long.class,filter.args().toArray());
        var features=ActivityLog.FEATURES.entrySet().stream().map(e->new Feature(e.getKey(),e.getValue())).toList();
        return new Result(entries(filter,PAGE,Math.max(page,0)*(long)PAGE),total,PAGE,features,platformAdmin());
    }

    @GetMapping("/log/export") public ResponseEntity<byte[]> export(@RequestParam(required=false) String feature,@RequestParam(required=false) String actor,
            @RequestParam(required=false) LocalDate from,@RequestParam(required=false) LocalDate to,@RequestParam(defaultValue="false") boolean all){
        var filter=filter(feature,actor,from,to,all);
        // BOM : sans lui, Excel lit mal les accents.
        var csv=new StringBuilder("\uFEFFDate;Origine;Qui;Fonctionnalité;Action"+(all?";Entreprise":"")+"\r\n");
        for(var e:entries(filter,EXPORT,0)){
            csv.append(e.at().atZoneSameInstant(BookingService.ZONE).toLocalDateTime().withNano(0)).append(';').append(origin(e.actorType())).append(';').append(cell(e.actor()))
                    .append(';').append(cell(e.featureLabel())).append(';').append(cell(e.label()));
            if(all)csv.append(';').append(cell(e.organization()));
            csv.append("\r\n");
        }
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_TYPE,"text/csv; charset=UTF-8").header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=journal.csv")
                .body(csv.toString().getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/companies") public List<Company> companies(){
        owner();
        if(!platformAdmin())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Réservé à l'exploitant");
        return db.query("SELECT o.name,o.subscription_status,o.subscription_period_end,(SELECT count(*) FROM users u WHERE u.organization_id=o.id)::int,o.created_at FROM organizations o ORDER BY o.created_at DESC LIMIT 500",
                (rs,n)->new Company(rs.getString(1),rs.getString(2),rs.getObject(3,OffsetDateTime.class),rs.getInt(4),rs.getObject(5,OffsetDateTime.class)));
    }

    private SecurityConfig.Principal owner(){
        var principal=SecurityConfig.current();
        if(!"OWNER".equals(principal.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès réservé au propriétaire");
        return principal;
    }
    private boolean platformAdmin(){return db.queryForObject("SELECT platform_admin FROM users WHERE id=?",Boolean.class,SecurityConfig.current().userId());}

    private Filter filter(String feature,String actor,LocalDate from,LocalDate to,boolean all){
        var principal=owner();
        if(all&&!platformAdmin())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Réservé à l'exploitant");
        var where=new StringBuilder(" WHERE true");var args=new ArrayList<Object>();
        if(!all){where.append(" AND a.organization_id=?");args.add(principal.organizationId());}
        if(feature!=null&&!feature.isBlank()){where.append(" AND a.feature=?");args.add(feature);}
        if(actor!=null&&!actor.isBlank()){where.append(" AND a.actor_type=?");args.add(actor);}
        if(from!=null){where.append(" AND a.created_at>=?");args.add(from.atStartOfDay(BookingService.ZONE).toOffsetDateTime());}
        if(to!=null){where.append(" AND a.created_at<?");args.add(to.plusDays(1).atStartOfDay(BookingService.ZONE).toOffsetDateTime());}
        return new Filter(where.toString(),args,all);
    }
    private List<Entry> entries(Filter filter,int limit,long offset){
        var args=new ArrayList<>(filter.args());args.add(limit);args.add(offset);
        return db.query("SELECT a.created_at,a.actor_type,u.display_name,b.name,a.feature,a.action,o.name FROM activity_log a LEFT JOIN users u ON u.id=a.user_id LEFT JOIN bookings b ON b.id=a.booking_id LEFT JOIN organizations o ON o.id=a.organization_id"
                +filter.where()+" ORDER BY a.created_at DESC,a.id DESC LIMIT ? OFFSET ?",(rs,n)->{
            String type=rs.getString(2),who=switch(type){
                case "PRO"->rs.getString(3)==null?"Artisan":rs.getString(3);
                case "CLIENT"->filter.all()||rs.getString(4)==null?"Particulier":rs.getString(4);
                default->"Automatique";
            };
            String code=rs.getString(5);
            return new Entry(rs.getObject(1,OffsetDateTime.class),type,who,code,ActivityLog.FEATURES.getOrDefault(code,code),ActivityLog.label(rs.getString(6)),filter.all()?rs.getString(7):null);
        },args.toArray());
    }
    private static String origin(String type){return switch(type){case "PRO"->"Pro";case "CLIENT"->"Client";default->"Automatique";};}
    /** Protège des formules de tableur : un nom saisi par un particulier peut commencer par « = ». */
    private static String cell(String value){
        if(value==null)return "";
        String safe=value.matches("(?s)^[=+\\-@\\t\\r].*")?"'"+value:value;
        return "\""+safe.replace("\"","\"\"")+"\"";
    }
}
