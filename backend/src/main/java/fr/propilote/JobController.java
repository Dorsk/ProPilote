package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/jobs")
public class JobController {
    public record Job(UUID id,UUID customerId,String title,String status,String address) {}
    public record Input(UUID customerId,@NotBlank String title,String address) {}
    public record Change(@NotBlank @jakarta.validation.constraints.Size(max=200) String title,String address,@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Pattern(regexp="OPEN|IN_PROGRESS|DONE|CANCELLED") String status) {}
    private final JdbcTemplate db;private final TenantAccess access;
    JobController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    @GetMapping public List<Job> list(){return db.query("SELECT id,customer_id,title,status,address FROM jobs WHERE organization_id=? ORDER BY created_at DESC LIMIT 200",(rs,n)->new Job(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getString(5)),access.org());}
    @PostMapping public Job create(@Valid @RequestBody Input input){if(input.customerId()==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Client obligatoire");access.belongs("customers",input.customerId());UUID id=UUID.randomUUID();db.update("INSERT INTO jobs(id,organization_id,customer_id,title,address) VALUES (?,?,?,?,?)",id,access.org(),input.customerId(),input.title().trim(),input.address());return new Job(id,input.customerId(),input.title().trim(),"OPEN",input.address());}
    @GetMapping("/{id}") public Job get(@PathVariable UUID id){var rows=db.query("SELECT id,customer_id,title,status,address FROM jobs WHERE organization_id=? AND id=?",(rs,n)->new Job(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getString(5)),access.org(),id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Chantier introuvable");return rows.getFirst();}
    @PutMapping("/{id}") public Job update(@PathVariable UUID id,@Valid @RequestBody Change change){int count=db.update("UPDATE jobs SET title=?,address=?,status=? WHERE organization_id=? AND id=?",change.title().trim(),change.address(),change.status(),access.org(),id);if(count==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Chantier introuvable");return get(id);}
}
