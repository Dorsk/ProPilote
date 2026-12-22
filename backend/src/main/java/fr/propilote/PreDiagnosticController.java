package fr.propilote;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@RestController
public class PreDiagnosticController {
    public record Create(UUID customerId,UUID jobId) {}
    public record Link(UUID id,String path,OffsetDateTime expiresAt) {}
    public record Diagnostic(UUID id,UUID customerId,UUID jobId,OffsetDateTime expiresAt,String description,int photoCount,OffsetDateTime submittedAt) {}
    public record PublicStatus(boolean available) {}
    private record Row(UUID id,UUID organizationId,UUID customerId,UUID jobId,OffsetDateTime expiresAt,String description,String photoPaths,OffsetDateTime submittedAt) {}
    private final JdbcTemplate db;private final TenantAccess access;private final StorageService storage;private final ObjectMapper json;
    private final SecureRandom random=new SecureRandom();
    PreDiagnosticController(JdbcTemplate db,TenantAccess access,StorageService storage,ObjectMapper json){this.db=db;this.access=access;this.storage=storage;this.json=json;}
    private Row read(java.sql.ResultSet rs) throws java.sql.SQLException{return new Row(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),rs.getObject(4,UUID.class),rs.getObject(5,OffsetDateTime.class),rs.getString(6),rs.getString(7),rs.getObject(8,OffsetDateTime.class));}
    private List<String> paths(String value){try{return json.readValue(value,new TypeReference<List<String>>(){});}catch(Exception ex){throw new IllegalStateException("Invalid photo paths",ex);}}
    private Diagnostic dto(Row row){return new Diagnostic(row.id(),row.customerId(),row.jobId(),row.expiresAt(),row.description(),paths(row.photoPaths()).size(),row.submittedAt());}
    private String hash(String token){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}catch(Exception ex){throw new IllegalStateException(ex);}}
    @PostMapping("/api/pre-diagnostics") public Link create(@Valid @RequestBody Create body){access.feature("PRE_DIAGNOSTICS");access.belongs("customers",body.customerId());access.belongs("jobs",body.jobId());byte[] bytes=new byte[32];random.nextBytes(bytes);String token=HexFormat.of().formatHex(bytes);UUID id=UUID.randomUUID();OffsetDateTime expiry=OffsetDateTime.now().plusDays(2);db.update("INSERT INTO pre_diagnostics(id,organization_id,customer_id,job_id,token_hash,expires_at) VALUES (?,?,?,?,?,?)",id,access.org(),body.customerId(),body.jobId(),hash(token),expiry);return new Link(id,"/p/"+token,expiry);}
    @GetMapping("/api/pre-diagnostics") public List<Diagnostic> list(){access.feature("PRE_DIAGNOSTICS");return db.query("SELECT id,organization_id,customer_id,job_id,expires_at,description,photo_paths::text,submitted_at FROM pre_diagnostics WHERE organization_id=? ORDER BY expires_at DESC LIMIT 200",(rs,n)->dto(read(rs)),access.org());}
    @GetMapping("/api/public/pre-diagnostics/{token}") public PublicStatus available(@PathVariable String token){if(!token.matches("[0-9a-f]{64}"))return new PublicStatus(false);Integer count=db.queryForObject("SELECT count(*) FROM pre_diagnostics WHERE token_hash=? AND expires_at>now() AND submitted_at IS NULL",Integer.class,hash(token));return new PublicStatus(count!=null&&count>0);}
    @PostMapping(value="/api/public/pre-diagnostics/{token}",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @Transactional public PublicStatus submit(@PathVariable String token,@RequestParam @Size(min=1,max=2000) String description,@RequestPart("photos") List<MultipartFile> photos,jakarta.servlet.http.HttpServletRequest http) throws IOException {
        if(!token.matches("[0-9a-f]{64}")||description.isBlank()||description.length()>2000||photos.size()<1||photos.size()>3)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Formulaire invalide");
        var rows=db.query("SELECT id,organization_id,customer_id,job_id,expires_at,description,photo_paths::text,submitted_at FROM pre_diagnostics WHERE token_hash=? AND expires_at>now() AND submitted_at IS NULL FOR UPDATE",(rs,n)->read(rs),hash(token));
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Lien expiré ou déjà utilisé");Row row=rows.getFirst();ActivityLog.context(http,row.organizationId(),null,null,null);List<String> stored=new ArrayList<>();
        try {
            for(MultipartFile photo:photos){byte[] bytes=photo.getBytes();boolean jpeg=bytes.length>=3&&(bytes[0]&255)==255&&(bytes[1]&255)==216&&(bytes[2]&255)==255;boolean png=bytes.length>=8&&(bytes[0]&255)==137&&bytes[1]==80&&bytes[2]==78&&bytes[3]==71;if(!jpeg&&!png)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Photos JPEG ou PNG uniquement");stored.add(storage.store(row.organizationId(),photo));}
            db.update("UPDATE pre_diagnostics SET description=?,photo_paths=?::jsonb,submitted_at=now() WHERE id=? AND organization_id=?",description.trim(),json.writeValueAsString(stored),row.id(),row.organizationId());
        } catch(IOException|RuntimeException ex){for(String path:stored)storage.delete(row.organizationId(),path);throw ex;}
        return new PublicStatus(false);
    }
    @GetMapping("/api/pre-diagnostics/{id}/photos/{index}") public ResponseEntity<byte[]> photo(@PathVariable UUID id,@PathVariable int index) throws IOException {access.feature("PRE_DIAGNOSTICS");var rows=db.query("SELECT id,organization_id,customer_id,job_id,expires_at,description,photo_paths::text,submitted_at FROM pre_diagnostics WHERE organization_id=? AND id=?",(rs,n)->read(rs),access.org(),id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Pré-diagnostic introuvable");List<String> photos=paths(rows.getFirst().photoPaths());if(index<0||index>=photos.size())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Photo introuvable");String path=photos.get(index);return ResponseEntity.ok().contentType(path.endsWith(".png")?MediaType.IMAGE_PNG:MediaType.IMAGE_JPEG).header("Content-Disposition","attachment; filename=photo-"+id+"-"+index).body(storage.load(access.org(),path));}
}
