package fr.propilote;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.util.UUID;

@RestController @RequestMapping("/api/files")
public class FileController {
    public record FileInfo(UUID id,String mimeType,long sizeBytes) {}
    private final JdbcTemplate db;private final TenantAccess access;private final StorageService storage;
    FileController(JdbcTemplate db,TenantAccess access,StorageService storage){this.db=db;this.access=access;this.storage=storage;}
    @PostMapping(consumes=MediaType.MULTIPART_FORM_DATA_VALUE) public FileInfo upload(@RequestPart("file") MultipartFile file) throws IOException {
        UUID org=access.org(),id=UUID.randomUUID();String path=storage.store(org,file);
        long size=storage.load(org,path).length;// les images sont réduites à l'enregistrement
        String mime=path.endsWith(".pdf")?"application/pdf":path.endsWith(".jpg")?"image/jpeg":"image/png";
        try{db.update("INSERT INTO stored_files(id,organization_id,uploaded_by,storage_path,mime_type,size_bytes) VALUES (?,?,?,?,?,?)",id,org,SecurityConfig.current().userId(),path,mime,size);}
        catch(RuntimeException ex){storage.delete(org,path);throw ex;}
        return new FileInfo(id,mime,size);
    }
    @GetMapping("/{id}") public ResponseEntity<byte[]> download(@PathVariable UUID id) throws IOException {
        var rows=db.query("SELECT storage_path,mime_type FROM stored_files WHERE organization_id=? AND id=?",(rs,n)->new String[]{rs.getString(1),rs.getString(2)},access.org(),id);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Fichier introuvable");
        byte[] bytes=storage.load(access.org(),rows.getFirst()[0]);
        db.update("INSERT INTO audit_logs(organization_id,actor_user_id,action,subject_type,subject_id) VALUES (?,?,'FILE_DOWNLOAD','FILE',?)",access.org(),SecurityConfig.current().userId(),id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(rows.getFirst()[1])).header("Content-Disposition","attachment; filename=fichier-"+id).body(bytes);
    }
}
