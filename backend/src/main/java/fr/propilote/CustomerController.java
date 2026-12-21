package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/customers")
public class CustomerController {
    public record Customer(UUID id,String name,String email,String phone,String postcode,String city,boolean followUpConsent) {}
    public record Input(@NotBlank String name,String email,String phone,String postcode,String city,boolean followUpConsent) {}
    private final JdbcTemplate db;private final TenantAccess access;
    CustomerController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    @GetMapping public List<Customer> list(){return db.query("SELECT id,name,email,phone,postcode,city,follow_up_consent FROM customers WHERE organization_id=? AND anonymized_at IS NULL ORDER BY name LIMIT 200",(rs,n)->new Customer(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getBoolean(7)),access.org());}
    @PostMapping public Customer create(@Valid @RequestBody Input input){UUID id=UUID.randomUUID();db.update("INSERT INTO customers(id,organization_id,name,email,phone,postcode,city,follow_up_consent) VALUES (?,?,?,?,?,?,?,?)",id,access.org(),input.name().trim(),input.email(),input.phone(),input.postcode(),input.city(),input.followUpConsent());return new Customer(id,input.name().trim(),input.email(),input.phone(),input.postcode(),input.city(),input.followUpConsent());}
    @GetMapping("/{id}") public Customer get(@PathVariable UUID id){var rows=db.query("SELECT id,name,email,phone,postcode,city,follow_up_consent FROM customers WHERE organization_id=? AND id=? AND anonymized_at IS NULL",(rs,n)->new Customer(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getBoolean(7)),access.org(),id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Client introuvable");return rows.getFirst();}
}
