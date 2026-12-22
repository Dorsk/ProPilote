package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/customers")
public class CustomerController {
    public record Customer(UUID id,String name,String email,String phone,String address,String postcode,String city,boolean followUpConsent) {}
    public record Input(@NotBlank @Size(max=160) String name,@Email @Size(max=320) String email,@Size(max=40) String phone,@Size(max=250) String address,@Size(max=20) String postcode,@Size(max=120) String city,boolean followUpConsent) {}
    private static final String SELECT="SELECT id,name,email,phone,address,postcode,city,follow_up_consent FROM customers WHERE organization_id=? AND anonymized_at IS NULL";
    private final JdbcTemplate db;private final TenantAccess access;
    CustomerController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    private static Customer read(ResultSet rs) throws SQLException {return new Customer(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getBoolean(8));}

    @GetMapping public List<Customer> list(@RequestParam(required=false) String q){
        if(q==null||q.isBlank())return db.query(SELECT+" ORDER BY name LIMIT 200",(rs,n)->read(rs),access.org());
        // position() évite que % et _ saisis par l'utilisateur soient lus comme des jokers.
        return db.query(SELECT+" AND position(lower(?) IN lower(concat_ws(' ',name,email,phone,address,postcode,city)))>0 ORDER BY name LIMIT 200",(rs,n)->read(rs),access.org(),q.trim());
    }
    @PostMapping public Customer create(@Valid @RequestBody Input input){
        UUID id=UUID.randomUUID();
        db.update("INSERT INTO customers(id,organization_id,name,email,phone,address,postcode,city,follow_up_consent) VALUES (?,?,?,?,?,?,?,?,?)",id,access.org(),input.name().trim(),input.email(),input.phone(),input.address(),input.postcode(),input.city(),input.followUpConsent());
        return get(id);
    }
    @PutMapping("/{id}") @Transactional public Customer update(@PathVariable UUID id,@Valid @RequestBody Input input){
        int count=db.update("UPDATE customers SET name=?,email=?,phone=?,address=?,postcode=?,city=?,follow_up_consent=? WHERE organization_id=? AND id=? AND anonymized_at IS NULL",input.name().trim(),input.email(),input.phone(),input.address(),input.postcode(),input.city(),input.followUpConsent(),access.org(),id);
        if(count==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Client introuvable");
        // Un consentement retiré annule les relances encore en attente.
        if(!input.followUpConsent())db.update("UPDATE follow_ups SET status='CANCELLED' WHERE organization_id=? AND customer_id=? AND status='PENDING'",access.org(),id);
        return get(id);
    }
    @GetMapping("/{id}") public Customer get(@PathVariable UUID id){
        var rows=db.query(SELECT+" AND id=?",(rs,n)->read(rs),access.org(),id);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Client introuvable");
        return rows.getFirst();
    }
}
