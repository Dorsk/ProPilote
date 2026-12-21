package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/inventory")
public class InventoryController {
    public record Item(UUID id,String name,String sku,String location,BigDecimal quantity,BigDecimal lowStockThreshold,boolean lowStock) {}
    public record Create(@NotBlank String name,String sku,@NotBlank String location,@NotNull @DecimalMin("0.00") BigDecimal quantity,@NotNull @DecimalMin("0.00") BigDecimal lowStockThreshold) {}
    public record Movement(@NotNull BigDecimal delta,UUID jobId) {}
    private final JdbcTemplate db;private final TenantAccess access;
    InventoryController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    private Item read(java.sql.ResultSet rs) throws java.sql.SQLException{BigDecimal quantity=rs.getBigDecimal(5),threshold=rs.getBigDecimal(6);return new Item(rs.getObject(1,UUID.class),rs.getString(2),rs.getString(3),rs.getString(4),quantity,threshold,quantity.compareTo(threshold)<=0);}
    @GetMapping("/items") public List<Item> list(@RequestParam(required=false) String location){access.feature("INVENTORY");if(location!=null&&!List.of("TRUCK","DEPOT").contains(location))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Emplacement invalide");String sql="SELECT id,name,sku,location,quantity,low_stock_threshold FROM inventory_items WHERE organization_id=?"+(location==null?"":" AND location=?")+" ORDER BY name LIMIT 500";return location==null?db.query(sql,(rs,n)->read(rs),access.org()):db.query(sql,(rs,n)->read(rs),access.org(),location);}
    @PostMapping("/items") public Item create(@Valid @RequestBody Create input){access.feature("INVENTORY");if(!List.of("TRUCK","DEPOT").contains(input.location()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Emplacement invalide");UUID id=UUID.randomUUID();db.update("INSERT INTO inventory_items(id,organization_id,name,sku,location,quantity,low_stock_threshold) VALUES (?,?,?,?,?,?,?)",id,access.org(),input.name().trim(),input.sku(),input.location(),input.quantity(),input.lowStockThreshold());return new Item(id,input.name().trim(),input.sku(),input.location(),input.quantity(),input.lowStockThreshold(),input.quantity().compareTo(input.lowStockThreshold())<=0);}
    @PostMapping("/items/{id}/movements") @Transactional public Item move(@PathVariable UUID id,@Valid @RequestBody Movement input){access.feature("INVENTORY");if(input.delta().signum()==0)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Variation nulle");access.belongs("jobs",input.jobId());int updated=db.update("UPDATE inventory_items SET quantity=quantity+? WHERE organization_id=? AND id=? AND quantity+?>=0",input.delta(),access.org(),id,input.delta());if(updated==0)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Article introuvable ou quantité insuffisante");db.update("INSERT INTO inventory_movements(organization_id,inventory_item_id,job_id,changed_by,delta) VALUES (?,?,?,?,?)",access.org(),id,input.jobId(),SecurityConfig.current().userId(),input.delta());return db.queryForObject("SELECT id,name,sku,location,quantity,low_stock_threshold FROM inventory_items WHERE organization_id=? AND id=?",(rs,n)->read(rs),access.org(),id);}
}
