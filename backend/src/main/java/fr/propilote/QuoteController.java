package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController @RequestMapping("/api/quotes")
public class QuoteController {
    public record Item(@NotBlank @Size(max=500) String description,@NotNull @DecimalMin("0.01") @Digits(integer=10,fraction=2) BigDecimal quantity,@NotNull @DecimalMin("0.00") @Digits(integer=10,fraction=2) BigDecimal unitPrice) {}
    public record Input(@NotBlank @Size(max=200) String title,String sourceText,UUID customerId,UUID jobId,@DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer=3,fraction=2) BigDecimal vatRate,@NotEmpty List<@Valid Item> items) {}
    public record Quote(UUID id,int number,String title,String sourceText,UUID customerId,UUID jobId,String status,BigDecimal totalAmount,BigDecimal vatRate,BigDecimal vatAmount,BigDecimal totalIncl,List<Item> items) {}
    public record Summary(UUID id,int number,String title,String status,BigDecimal totalAmount,BigDecimal vatRate,BigDecimal vatAmount,BigDecimal totalIncl,String clientEmail) {}
    public record Delivery(@NotBlank @Email @Size(max=320) String email) {}
    public record Mailing(boolean configured,List<String> copies) {}
    private static final int DAILY_EMAILS=50;
    public record StatusChange(String status) {}
    private final JdbcTemplate db;private final AiOrchestratorService ai;private final QuotePdfService pdf;private final TenantAccess access;private final NotificationService notifications;
    QuoteController(JdbcTemplate db,AiOrchestratorService ai,QuotePdfService pdf,TenantAccess access,StorageService storage,NotificationService notifications){this.notifications=notifications;this.storage=storage;this.db=db;this.ai=ai;this.pdf=pdf;this.access=access;}
    private UUID org(){return access.org();}
    private final StorageService storage;
    private void enabled(){access.feature("QUOTES");}
    private QuotePricing.Totals totals(Input input){
        QuotePricing.Totals result=QuotePricing.calculate(input.items(),input.vatRate());
        if(result.excl().compareTo(new BigDecimal("9999999999.99"))>0 || result.incl().compareTo(new BigDecimal("9999999999.99"))>0)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Montant du devis trop élevé");
        return result;
    }
    private void validateLinks(Input input){
        access.belongs("customers",input.customerId());access.belongs("jobs",input.jobId());
        if(input.customerId()!=null && input.jobId()!=null){
            Integer count=db.queryForObject("SELECT count(*) FROM jobs WHERE organization_id=? AND id=? AND customer_id=?",Integer.class,org(),input.jobId(),input.customerId());
            if(count==null||count==0)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Le chantier ne correspond pas au client");
        }
    }
    private void writeItems(UUID id,List<Item> items){int position=1;for(Item item:items)db.update("INSERT INTO quote_items(organization_id,quote_id,position,description,quantity,unit_price) VALUES (?,?,?,?,?,?)",org(),id,position++,item.description().trim(),item.quantity(),item.unitPrice());}
    @PostMapping @Transactional public Quote create(@Valid @RequestBody Input input){
        enabled();validateLinks(input);QuotePricing.Totals sum=totals(input);UUID id=UUID.randomUUID();
        db.queryForObject("SELECT id FROM organizations WHERE id=? FOR UPDATE",UUID.class,org());
        int number=db.queryForObject("SELECT COALESCE(max(quote_number),0)+1 FROM quotes WHERE organization_id=?",Integer.class,org());
        db.update("INSERT INTO quotes(id,organization_id,quote_number,customer_id,job_id,title,source_text,total_amount,vat_rate,vat_amount,total_incl,created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",id,org(),number,input.customerId(),input.jobId(),input.title().trim(),input.sourceText(),sum.excl(),sum.rate(),sum.vat(),sum.incl(),SecurityConfig.current().userId());
        writeItems(id,input.items());return get(id);
    }
    @GetMapping public List<Summary> list(){enabled();return db.query("SELECT q.id,q.quote_number,q.title,q.status,q.total_amount,q.vat_rate,q.vat_amount,q.total_incl,c.email FROM quotes q LEFT JOIN jobs j ON j.organization_id=q.organization_id AND j.id=q.job_id LEFT JOIN customers c ON c.organization_id=q.organization_id AND c.id=COALESCE(q.customer_id,j.customer_id) WHERE q.organization_id=? ORDER BY q.created_at DESC LIMIT 100",(rs,n)->new Summary(rs.getObject(1,UUID.class),rs.getInt(2),rs.getString(3),rs.getString(4),rs.getBigDecimal(5),rs.getBigDecimal(6),rs.getBigDecimal(7),rs.getBigDecimal(8),rs.getString(9)),org());}
    @GetMapping("/email") public Mailing mailing(){enabled();return new Mailing(notifications.emailConfigured(),copies());}
    /** En copie de chaque devis : l'artisan (à défaut, l'adresse du compte propriétaire) et la facturation. */
    private List<String> copies(){
        var company=OrganizationProfileController.load(db,org());
        String personal=company.ownerEmail()!=null&&!company.ownerEmail().isBlank()?company.ownerEmail()
                :db.queryForObject("SELECT email FROM users WHERE organization_id=? AND role='OWNER' AND disabled_at IS NULL ORDER BY created_at LIMIT 1",String.class,org());
        var copies=new java.util.TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
        copies.add(personal.trim());
        if(company.billingEmail()!=null&&!company.billingEmail().isBlank())copies.add(company.billingEmail().trim());
        return List.copyOf(copies);
    }
    @PostMapping("/extract") public String extract(@RequestBody Map<String,String> request){enabled();String text=request.getOrDefault("text","").trim();if(text.isEmpty()||text.length()>10000)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Note invalide");return ai.extractQuoteDraft(org(),text);}
    @GetMapping("/{id}") public Quote get(@PathVariable UUID id){
        enabled();var rows=db.query("SELECT id,quote_number,title,source_text,customer_id,job_id,status,total_amount,vat_rate,vat_amount,total_incl FROM quotes WHERE organization_id=? AND id=?",(rs,n)->new Quote(rs.getObject(1,UUID.class),rs.getInt(2),rs.getString(3),rs.getString(4),rs.getObject(5,UUID.class),rs.getObject(6,UUID.class),rs.getString(7),rs.getBigDecimal(8),rs.getBigDecimal(9),rs.getBigDecimal(10),rs.getBigDecimal(11),List.of()),org(),id);
        if(rows.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Devis introuvable");Quote q=rows.getFirst();
        List<Item> items=db.query("SELECT description,quantity,unit_price FROM quote_items WHERE organization_id=? AND quote_id=? ORDER BY position",(rs,n)->new Item(rs.getString(1),rs.getBigDecimal(2),rs.getBigDecimal(3)),org(),id);
        return new Quote(q.id(),q.number(),q.title(),q.sourceText(),q.customerId(),q.jobId(),q.status(),q.totalAmount(),q.vatRate(),q.vatAmount(),q.totalIncl(),items);
    }
    @PutMapping("/{id}") @Transactional public Quote update(@PathVariable UUID id,@Valid @RequestBody Input input){
        enabled();var statuses=db.query("SELECT status FROM quotes WHERE organization_id=? AND id=? FOR UPDATE",(rs,n)->rs.getString(1),org(),id);
        if(statuses.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Devis introuvable");
        if(!statuses.getFirst().equals("DRAFT"))throw new ResponseStatusException(HttpStatus.CONFLICT,"Seul un brouillon peut être modifié");
        validateLinks(input);QuotePricing.Totals sum=totals(input);
        db.update("UPDATE quotes SET customer_id=?,job_id=?,title=?,source_text=?,total_amount=?,vat_rate=?,vat_amount=?,total_incl=?,updated_at=now() WHERE organization_id=? AND id=?",input.customerId(),input.jobId(),input.title().trim(),input.sourceText(),sum.excl(),sum.rate(),sum.vat(),sum.incl(),org(),id);
        db.update("DELETE FROM quote_items WHERE organization_id=? AND quote_id=?",org(),id);writeItems(id,input.items());return get(id);
    }
    @GetMapping(value="/{id}/pdf",produces=MediaType.APPLICATION_PDF_VALUE) public ResponseEntity<byte[]> pdf(@PathVariable UUID id) throws java.io.IOException {
        Quote quote=get(id);
        byte[] frozen=db.queryForObject("SELECT sent_pdf FROM quotes WHERE organization_id=? AND id=?",byte[].class,org(),id);
        byte[] content=frozen!=null?frozen:render(quote,false);
        db.update("INSERT INTO audit_logs(organization_id,actor_user_id,action,subject_type,subject_id) VALUES (?,?, 'QUOTE_PDF_EXPORT','QUOTE',?)",org(),SecurityConfig.current().userId(),id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header("Content-Disposition","attachment; filename=devis-"+quote.number()+".pdf").body(content);
    }
    /** À l'envoi, le devis est daté du jour ; avant, de sa création. */
    private byte[] render(Quote quote,boolean sending) throws java.io.IOException {
        UUID id=quote.id();
        var clients=db.query("SELECT c.name,c.address,c.postcode,c.city,c.email,c.phone FROM quotes q LEFT JOIN jobs j ON j.organization_id=q.organization_id AND j.id=q.job_id JOIN customers c ON c.organization_id=q.organization_id AND c.id=COALESCE(q.customer_id,j.customer_id) WHERE q.organization_id=? AND q.id=?",(rs,n)->new QuotePdfService.Client(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6)),org(),id);
        var worksites=db.queryForList("SELECT j.address FROM quotes q JOIN jobs j ON j.organization_id=q.organization_id AND j.id=q.job_id WHERE q.organization_id=? AND q.id=?",String.class,org(),id);
        var zone=java.time.ZoneId.of("Europe/Paris");
        var issuedOn=sending?java.time.LocalDate.now(zone):db.queryForObject("SELECT created_at FROM quotes WHERE organization_id=? AND id=?",java.time.OffsetDateTime.class,org(),id).atZoneSameInstant(zone).toLocalDate();
        String logo=db.queryForObject("SELECT logo_path FROM organizations WHERE id=?",String.class,org());
        return pdf.render(quote,OrganizationProfileController.load(db,org()),clients.isEmpty()?null:clients.getFirst(),worksites.isEmpty()?null:worksites.getFirst(),issuedOn,
                logo==null?null:storage.load(org(),logo));
    }
    private void setStatus(UUID id,String next,byte[] sentPdf){
        db.update("UPDATE quotes SET status=?,updated_at=now() WHERE organization_id=? AND id=?",next,org(),id);
        if(next.equals("SENT"))db.update("UPDATE quotes SET sent_at=now(),sent_pdf=? WHERE organization_id=? AND id=?",sentPdf,org(),id);
        if(next.equals("SENT") && db.queryForObject("SELECT count(*) FROM organization_feature_flags WHERE organization_id=? AND feature='FOLLOW_UPS' AND enabled",Integer.class,org())>0){
            for(int days:new int[]{4,10,21})db.update("INSERT INTO follow_ups(organization_id,quote_id,customer_id,due_at,step_days) SELECT q.organization_id,q.id,q.customer_id,now() + (? * interval '1 day'),? FROM quotes q JOIN customers c ON c.organization_id=q.organization_id AND c.id=q.customer_id WHERE q.organization_id=? AND q.id=? AND c.follow_up_consent=true",days,days,org(),id);
        }
        if(next.equals("ACCEPTED")||next.equals("REJECTED"))db.update("UPDATE follow_ups SET status='CANCELLED' WHERE organization_id=? AND quote_id=? AND status='PENDING'",org(),id);
    }
    /** Envoie le PDF au client. Un brouillon passe alors à « envoyé » ; si l'envoi échoue, rien ne change. */
    @PostMapping("/{id}/email") @Transactional public Quote email(@PathVariable UUID id,@Valid @RequestBody Delivery delivery) throws java.io.IOException {
        enabled();
        if(!notifications.emailConfigured())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"L'envoi d'e-mails n'est pas configuré");
        db.queryForObject("SELECT id FROM organizations WHERE id=? FOR UPDATE",UUID.class,org());
        Quote quote=get(id);
        if(quote.status().equals("REJECTED"))throw new ResponseStatusException(HttpStatus.CONFLICT,"Ce devis a été refusé");
        if(db.queryForObject("SELECT count(*) FROM audit_logs WHERE organization_id=? AND action='QUOTE_EMAILED' AND created_at>now()-interval '1 day'",Integer.class,org())>=DAILY_EMAILS)
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Limite d'envois atteinte pour aujourd'hui");
        boolean draft=quote.status().equals("DRAFT");
        byte[] frozen=db.queryForObject("SELECT sent_pdf FROM quotes WHERE organization_id=? AND id=?",byte[].class,org(),id);
        byte[] content=frozen!=null?frozen:render(quote,draft);
        var company=OrganizationProfileController.load(db,org());
        String replyTo=company.contactEmail()!=null&&!company.contactEmail().isBlank()?company.contactEmail()
                :db.queryForObject("SELECT email FROM users WHERE id=?",String.class,SecurityConfig.current().userId());
        String number=String.format("%06d",quote.number());
        try{
            notifications.sendDocument(delivery.email().trim(),copies().stream().filter(copy->!copy.equalsIgnoreCase(delivery.email().trim())).toList(),replyTo,"Devis n° "+number+" - "+company.name(),
                    "Bonjour,\n\nVeuillez trouver ci-joint notre devis n° "+number+" : "+quote.title()+".\n\nPour toute question, répondez à ce message.\n\nCordialement,\n"+company.name(),
                    "devis-"+number+".pdf",content);
        }catch(Exception ex){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"L'e-mail n'est pas parti. Vérifiez l'adresse et réessayez.");}
        if(draft)setStatus(id,"SENT",content);
        db.update("INSERT INTO audit_logs(organization_id,actor_user_id,action,subject_type,subject_id) VALUES (?,?,'QUOTE_EMAILED','QUOTE',?)",org(),SecurityConfig.current().userId(),id);
        return get(id);
    }
    @PatchMapping("/{id}/status") @Transactional public Quote changeStatus(@PathVariable UUID id,@RequestBody StatusChange change) throws java.io.IOException {
        enabled();var statuses=db.query("SELECT status FROM quotes WHERE organization_id=? AND id=? FOR UPDATE",(rs,n)->rs.getString(1),org(),id);
        if(statuses.isEmpty())throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Devis introuvable");
        Quote current=get(id);String next=change.status();if(next==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Statut obligatoire");
        boolean valid=(current.status().equals("DRAFT")&&next.equals("SENT"))||(current.status().equals("SENT")&&(next.equals("ACCEPTED")||next.equals("REJECTED")));
        if(!valid)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Transition de statut invalide");
        setStatus(id,next,next.equals("SENT")?render(get(id),true):null);
        db.update("INSERT INTO audit_logs(organization_id,actor_user_id,action,subject_type,subject_id) VALUES (?,?,'QUOTE_STATUS_CHANGED','QUOTE',?)",org(),SecurityConfig.current().userId(),id);
        return get(id);
    }
}
