package fr.propilote;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Coordonnées et mentions de l'entreprise, reprises sur les devis. Réservé au propriétaire. */
@RestController @RequestMapping("/api/admin/profile")
public class OrganizationProfileController {
    public record Profile(
            @NotBlank @Size(max=160) String name,
            @Size(max=250) String address,
            @Size(max=20) String postcode,
            @Size(max=120) String city,
            @Size(max=40) String phone,
            @Email @Size(max=320) String contactEmail,
            @Pattern(regexp="^(\\d{14})?$",message="Le SIRET comporte 14 chiffres") String siret,
            @Size(max=20) String vatNumber,
            @Size(max=300) String legalInfo,
            @Size(max=500) String insuranceInfo,
            @Size(max=500) String paymentTerms,
            @Min(1) @Max(365) int quoteValidityDays,
            boolean vatExempt,
            @Email @Size(max=320) String ownerEmail,
            @Email @Size(max=320) String billingEmail) {
        public Profile {
            if(siret!=null)siret=siret.replaceAll("\\s","");
        }
    }
    private static final String SELECT="SELECT name,address,postcode,city,phone,contact_email,siret,vat_number,legal_info,insurance_info,payment_terms,quote_validity_days,vat_exempt,owner_email,billing_email FROM organizations WHERE id=?";
    private final JdbcTemplate db;
    private final StorageService storage;
    OrganizationProfileController(JdbcTemplate db,StorageService storage){this.db=db;this.storage=storage;}

    @PostMapping(value="/logo",consumes=MediaType.MULTIPART_FORM_DATA_VALUE) @Transactional
    public void uploadLogo(@RequestPart("logo") MultipartFile logo) throws IOException {
        UUID org=owner().organizationId();
        if(logo.getSize()>1_000_000)throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Logo trop volumineux (1 Mo au maximum)");
        String previous=logoPath(org),path=storage.store(org,logo);
        if(path.endsWith(".pdf")){storage.delete(org,path);throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Image PNG ou JPEG uniquement");}
        db.update("UPDATE organizations SET logo_path=? WHERE id=?",path,org);
        if(previous!=null)storage.delete(org,previous);
    }
    @GetMapping("/logo") public ResponseEntity<byte[]> logo() throws IOException {
        UUID org=owner().organizationId();String path=logoPath(org);
        if(path==null)return ResponseEntity.noContent().build();
        return ResponseEntity.ok().contentType(path.endsWith(".png")?MediaType.IMAGE_PNG:MediaType.IMAGE_JPEG).body(storage.load(org,path));
    }
    @DeleteMapping("/logo") @Transactional public void deleteLogo() throws IOException {
        UUID org=owner().organizationId();String path=logoPath(org);
        if(path==null)return;
        db.update("UPDATE organizations SET logo_path=NULL WHERE id=?",org);
        storage.delete(org,path);
    }
    private String logoPath(UUID org){return db.queryForObject("SELECT logo_path FROM organizations WHERE id=?",String.class,org);}

    static Profile load(JdbcTemplate db,java.util.UUID organizationId){
        return db.queryForObject(SELECT,(rs,n)->new Profile(rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getString(8),rs.getString(9),rs.getString(10),rs.getString(11),rs.getInt(12),rs.getBoolean(13),rs.getString(14),rs.getString(15)),organizationId);
    }
    private SecurityConfig.Principal owner(){
        var principal=SecurityConfig.current();
        if(!"OWNER".equals(principal.role()))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Accès réservé au propriétaire");
        return principal;
    }
    @GetMapping public Profile get(){return load(db,owner().organizationId());}
    @PutMapping @Transactional public Profile update(@Valid @RequestBody Profile p){
        var actor=owner();
        db.update("UPDATE organizations SET name=?,address=?,postcode=?,city=?,phone=?,contact_email=?,siret=?,vat_number=?,legal_info=?,insurance_info=?,payment_terms=?,quote_validity_days=?,vat_exempt=?,owner_email=?,billing_email=? WHERE id=?",
                p.name().trim(),p.address(),p.postcode(),p.city(),p.phone(),p.contactEmail(),p.siret(),p.vatNumber(),p.legalInfo(),p.insuranceInfo(),p.paymentTerms(),p.quoteValidityDays(),p.vatExempt(),p.ownerEmail(),p.billingEmail(),actor.organizationId());
        db.update("INSERT INTO audit_logs(organization_id,actor_user_id,action,subject_type,subject_id) VALUES (?,?,'ORGANIZATION_PROFILE_UPDATED','ORGANIZATION',?)",actor.organizationId(),actor.userId(),actor.organizationId());
        return load(db,actor.organizationId());
    }
}
