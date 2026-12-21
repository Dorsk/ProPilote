package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/material-receipts")
public class MaterialReceiptController {
    public record Receipt(UUID id,UUID jobId,UUID fileId,BigDecimal totalAmount,OffsetDateTime createdAt) {}
    public record Create(@NotNull UUID fileId,UUID jobId,@DecimalMin("0.00") BigDecimal totalAmount) {}
    private final JdbcTemplate db;private final TenantAccess access;
    MaterialReceiptController(JdbcTemplate db,TenantAccess access){this.db=db;this.access=access;}
    private Receipt read(java.sql.ResultSet rs) throws java.sql.SQLException{return new Receipt(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getBigDecimal(4),rs.getObject(5,OffsetDateTime.class));}
    @GetMapping public List<Receipt> list(@RequestParam(required=false) UUID jobId){access.feature("MATERIAL_RECEIPTS");if(jobId!=null)access.belongs("jobs",jobId);String sql="SELECT r.id,r.job_id,f.id,r.total_amount,r.created_at FROM material_receipts r JOIN stored_files f ON f.organization_id=r.organization_id AND f.storage_path=r.file_path WHERE r.organization_id=?"+(jobId==null?"":" AND r.job_id=?")+" ORDER BY r.created_at DESC LIMIT 200";return jobId==null?db.query(sql,(rs,n)->read(rs),access.org()):db.query(sql,(rs,n)->read(rs),access.org(),jobId);}
    @PostMapping public Receipt create(@Valid @RequestBody Create body){access.feature("MATERIAL_RECEIPTS");access.belongs("jobs",body.jobId());var paths=db.query("SELECT storage_path FROM stored_files WHERE organization_id=? AND id=?",(rs,n)->rs.getString(1),access.org(),body.fileId());if(paths.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Fichier introuvable");UUID id=UUID.randomUUID();db.update("INSERT INTO material_receipts(id,organization_id,job_id,file_path,total_amount) VALUES (?,?,?,?,?)",id,access.org(),body.jobId(),paths.getFirst(),body.totalAmount());return db.queryForObject("SELECT r.id,r.job_id,f.id,r.total_amount,r.created_at FROM material_receipts r JOIN stored_files f ON f.organization_id=r.organization_id AND f.storage_path=r.file_path WHERE r.organization_id=? AND r.id=?",(rs,n)->read(rs),access.org(),id);}
}
