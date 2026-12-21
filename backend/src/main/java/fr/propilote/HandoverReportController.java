package fr.propilote;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/handover-reports")
public class HandoverReportController {
    public record Check(String label,boolean done) {}
    public record Create(@NotNull UUID jobId,@NotNull List<@Valid Check> checklist,List<UUID> photoFileIds) {}
    public record Sign(@NotNull UUID signatureFileId) {}
    public record Report(UUID id,UUID jobId,List<Check> checklist,int photoCount,boolean signed,OffsetDateTime signedAt) {}
    private record Row(UUID id,UUID jobId,String checklist,String photoPaths,String signaturePath,OffsetDateTime signedAt) {}
    private final JdbcTemplate db;private final TenantAccess access;private final StorageService storage;private final ObjectMapper json;
    HandoverReportController(JdbcTemplate db,TenantAccess access,StorageService storage,ObjectMapper json){this.db=db;this.access=access;this.storage=storage;this.json=json;}
    private Row read(java.sql.ResultSet rs) throws java.sql.SQLException{return new Row(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),rs.getString(3),rs.getString(4),rs.getString(5),rs.getObject(6,OffsetDateTime.class));}
    private <T> T parse(String value,TypeReference<T> type){try{return json.readValue(value,type);}catch(Exception ex){throw new IllegalStateException("Invalid report JSON",ex);}}
    private Report dto(Row row){return new Report(row.id(),row.jobId(),parse(row.checklist(),new TypeReference<List<Check>>(){}),parse(row.photoPaths(),new TypeReference<List<String>>(){}).size(),row.signedAt()!=null,row.signedAt());}
    private String imagePath(UUID fileId){var rows=db.query("SELECT storage_path FROM stored_files WHERE organization_id=? AND id=? AND mime_type IN ('image/jpeg','image/png')",(rs,n)->rs.getString(1),access.org(),fileId);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Image introuvable");return rows.getFirst();}
    @GetMapping public List<Report> list(@RequestParam(required=false) UUID jobId){access.feature("HANDOVER_REPORTS");if(jobId!=null)access.belongs("jobs",jobId);String sql="SELECT id,job_id,checklist::text,photo_paths::text,signature_path,signed_at FROM handover_reports WHERE organization_id=?"+(jobId==null?"":" AND job_id=?")+" ORDER BY id DESC LIMIT 100";return jobId==null?db.query(sql,(rs,n)->dto(read(rs)),access.org()):db.query(sql,(rs,n)->dto(read(rs)),access.org(),jobId);}
    @PostMapping public Report create(@Valid @RequestBody Create body) throws IOException{access.feature("HANDOVER_REPORTS");access.belongs("jobs",body.jobId());if(body.checklist().isEmpty()||body.checklist().size()>30||body.checklist().stream().anyMatch(c->c.label()==null||c.label().isBlank()||c.label().length()>300))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Checklist invalide");List<UUID> ids=body.photoFileIds()==null?List.of():body.photoFileIds();if(ids.size()>3)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Trois photos maximum");List<String> paths=new ArrayList<>();for(UUID fileId:ids)paths.add(imagePath(fileId));UUID id=UUID.randomUUID();db.update("INSERT INTO handover_reports(id,organization_id,job_id,checklist,photo_paths) VALUES (?,?,?,?::jsonb,?::jsonb)",id,access.org(),body.jobId(),json.writeValueAsString(body.checklist()),json.writeValueAsString(paths));return new Report(id,body.jobId(),body.checklist(),paths.size(),false,null);}
    @PostMapping("/{id}/sign") public Report sign(@PathVariable UUID id,@Valid @RequestBody Sign body){access.feature("HANDOVER_REPORTS");String path=imagePath(body.signatureFileId());int updated=db.update("UPDATE handover_reports SET signature_path=?,signed_at=now() WHERE organization_id=? AND id=? AND signed_at IS NULL",path,access.org(),id);if(updated==0)throw new ResponseStatusException(HttpStatus.CONFLICT,"PV introuvable ou déjà signé");return dto(getRow(id));}
    private Row getRow(UUID id){var rows=db.query("SELECT id,job_id,checklist::text,photo_paths::text,signature_path,signed_at FROM handover_reports WHERE organization_id=? AND id=?",(rs,n)->read(rs),access.org(),id);if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"PV introuvable");return rows.getFirst();}
    private String safe(String value){StringBuilder out=new StringBuilder();var font=new PDType1Font(Standard14Fonts.FontName.HELVETICA);for(int i=0;i<value.length()&&out.length()<100;i++){char c=value.charAt(i);if(c=='\n'||c=='\r')c=' ';try{font.encode(String.valueOf(c));out.append(c);}catch(Exception ex){out.append('?');}}return out.toString();}
    @GetMapping(value="/{id}/pdf",produces=MediaType.APPLICATION_PDF_VALUE) public ResponseEntity<byte[]> pdf(@PathVariable UUID id) throws IOException{access.feature("HANDOVER_REPORTS");Row row=getRow(id);if(row.signaturePath()==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"PV non signé");String job=db.queryForObject("SELECT title FROM jobs WHERE organization_id=? AND id=?",String.class,access.org(),row.jobId());List<Check> checks=parse(row.checklist(),new TypeReference<List<Check>>(){});List<String> photos=parse(row.photoPaths(),new TypeReference<List<String>>(){});byte[] bytes;
        try(PDDocument document=new PDDocument()){
            PDPage page=new PDPage();document.addPage(page);try(PDPageContentStream content=new PDPageContentStream(document,page)){
                var font=new PDType1Font(Standard14Fonts.FontName.HELVETICA);content.beginText();content.setFont(font,15);content.newLineAtOffset(45,780);content.showText("PV de reception - "+safe(job));content.endText();int y=740;for(Check check:checks){content.beginText();content.setFont(font,11);content.newLineAtOffset(45,y);content.showText((check.done()?"[X] ":"[ ] ")+safe(check.label()));content.endText();y-=18;}
                var signature=PDImageXObject.createFromByteArray(document,storage.load(access.org(),row.signaturePath()),"signature");float scale=Math.min(250f/signature.getWidth(),100f/signature.getHeight());content.drawImage(signature,45,65,signature.getWidth()*scale,signature.getHeight()*scale);
            }
            for(String path:photos){PDPage photoPage=new PDPage();document.addPage(photoPage);try(PDPageContentStream content=new PDPageContentStream(document,photoPage)){var image=PDImageXObject.createFromByteArray(document,storage.load(access.org(),path),"photo");float scale=Math.min(520f/image.getWidth(),700f/image.getHeight());content.drawImage(image,45,45,image.getWidth()*scale,image.getHeight()*scale);}}
            ByteArrayOutputStream out=new ByteArrayOutputStream();document.save(out);bytes=out.toByteArray();
        }
        db.update("INSERT INTO audit_logs(organization_id,actor_user_id,action,subject_type,subject_id) VALUES (?,?,'HANDOVER_PDF_EXPORT','HANDOVER_REPORT',?)",access.org(),SecurityConfig.current().userId(),id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header("Content-Disposition","attachment; filename=pv-"+id+".pdf").body(bytes);
    }
}
