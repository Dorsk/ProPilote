package fr.propilote;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/document-summaries")
public class DocumentSummaryController {
    public record Summary(UUID id,UUID jobId,UUID fileId,JsonNode summary,OffsetDateTime createdAt) {}
    public record Create(@NotNull UUID jobId,@NotNull UUID fileId) {}
    private final JdbcTemplate db;private final TenantAccess access;private final StorageService storage;private final AiOrchestratorService ai;private final ObjectMapper json;
    DocumentSummaryController(JdbcTemplate db,TenantAccess access,StorageService storage,AiOrchestratorService ai,ObjectMapper json){this.db=db;this.access=access;this.storage=storage;this.ai=ai;this.json=json;}
    private Summary read(java.sql.ResultSet rs) throws java.sql.SQLException{try{return new Summary(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getObject(3,UUID.class),json.readTree(rs.getString(4)),rs.getObject(5,OffsetDateTime.class));}catch(IOException ex){throw new java.sql.SQLException(ex);}}
    @GetMapping public List<Summary> list(@RequestParam(required=false) UUID jobId){access.feature("DOCUMENT_SUMMARIES");if(jobId!=null)access.belongs("jobs",jobId);String sql="SELECT d.id,d.job_id,f.id,d.summary::text,d.created_at FROM document_summaries d JOIN stored_files f ON f.organization_id=d.organization_id AND f.storage_path=d.file_path WHERE d.organization_id=?"+(jobId==null?"":" AND d.job_id=?")+" ORDER BY d.created_at DESC LIMIT 100";return jobId==null?db.query(sql,(rs,n)->read(rs),access.org()):db.query(sql,(rs,n)->read(rs),access.org(),jobId);}
    @PostMapping @Transactional public Summary create(@Valid @RequestBody Create body) throws IOException{access.feature("DOCUMENT_SUMMARIES");access.belongs("jobs",body.jobId());var files=db.query("SELECT storage_path,mime_type FROM stored_files WHERE organization_id=? AND id=?",(rs,n)->new String[]{rs.getString(1),rs.getString(2)},access.org(),body.fileId());if(files.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Fichier introuvable");String[] file=files.getFirst();if(!file[1].equals("application/pdf"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"PDF requis");String text;try(var pdf=Loader.loadPDF(storage.load(access.org(),file[0]))){text=new PDFTextStripper().getText(pdf);}if(text.isBlank())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"PDF sans texte extractible");String summary=ai.summarizePdf(access.org(),text);UUID id=UUID.randomUUID();db.update("INSERT INTO document_summaries(id,organization_id,job_id,file_path,summary) VALUES (?,?,?,?,?::jsonb)",id,access.org(),body.jobId(),file[0],summary);return db.queryForObject("SELECT d.id,d.job_id,f.id,d.summary::text,d.created_at FROM document_summaries d JOIN stored_files f ON f.organization_id=d.organization_id AND f.storage_path=d.file_path WHERE d.organization_id=? AND d.id=?",(rs,n)->read(rs),access.org(),id);}
}
