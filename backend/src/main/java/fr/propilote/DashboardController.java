package fr.propilote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Ce qui demande une action aujourd'hui. Une section est absente (null) si son module est inactif ou réservé à un autre rôle. */
@RestController
public class DashboardController {
    public record Amount(int count,BigDecimal total) {}
    public record Visit(OffsetDateTime startsAt,String customer,String place) {}
    public record Step(String code,boolean done) {}
    public record Dashboard(Integer pendingBookings,List<Visit> visits,Integer draftQuotes,Amount sentQuotes,Amount unpaid,Integer followUpsDue,Integer lowStock,List<Step> setup) {}

    private final JdbcTemplate db;private final BookingService bookings;
    DashboardController(JdbcTemplate db,BookingService bookings){this.db=db;this.bookings=bookings;}

    @GetMapping("/api/dashboard") public Dashboard get(){
        var principal=SecurityConfig.current();UUID org=principal.organizationId();boolean owner="OWNER".equals(principal.role());
        var flags=new HashSet<>(db.queryForList("SELECT feature FROM organization_feature_flags WHERE organization_id=? AND enabled",String.class,org));
        Integer pending=null;List<Visit> visits=null;
        if(flags.contains("APPOINTMENTS")){
            bookings.expire(org);
            pending=count("SELECT count(*) FROM bookings WHERE organization_id=? AND status='PENDING' AND starts_at>now()",org);
            visits=db.query("SELECT a.starts_at,c.name,concat_ws(', ',nullif(a.address,''),nullif(concat_ws(' ',a.postcode,a.city),'')) FROM appointments a JOIN customers c ON c.organization_id=a.organization_id AND c.id=a.customer_id WHERE a.organization_id=? AND a.status IN ('PLANNED','CONFIRMED') AND a.ends_at>now() ORDER BY a.starts_at LIMIT 5",
                    (rs,n)->new Visit(rs.getObject(1,OffsetDateTime.class),rs.getString(2),rs.getString(3)),org);
        }
        boolean quotes=flags.contains("QUOTES");
        return new Dashboard(pending,visits,
                quotes?count("SELECT count(*) FROM quotes WHERE organization_id=? AND status='DRAFT'",org):null,
                quotes?amount("SELECT count(*),coalesce(sum(total_incl),0) FROM quotes WHERE organization_id=? AND status='SENT'",org):null,
                owner&&flags.contains("PAYMENT_REMINDERS")?amount("SELECT count(*),coalesce(sum(amount_due),0) FROM payment_reminders WHERE organization_id=? AND status IN ('PENDING','SENT') AND due_at<=now()",org):null,
                flags.contains("FOLLOW_UPS")?count("SELECT count(*) FROM follow_ups WHERE organization_id=? AND status='PENDING' AND due_at<=now()",org):null,
                flags.contains("INVENTORY")?count("SELECT count(*) FROM inventory_items WHERE organization_id=? AND quantity<=low_stock_threshold",org):null,
                owner?setup(org,flags.contains("APPOINTMENTS")):List.of());
    }

    /** Étapes de démarrage, jusqu'au lien de réservation à partager. */
    private List<Step> setup(UUID org,boolean planning){
        var row=db.queryForMap("SELECT coalesce(siret,'')<>'' AND coalesce(address,'')<>'' AS company,logo_path IS NOT NULL AS logo,booking_enabled AS booking,"
                +"EXISTS(SELECT 1 FROM availability_rules r WHERE r.organization_id=o.id) AS slots,EXISTS(SELECT 1 FROM quotes q WHERE q.organization_id=o.id) AS quote FROM organizations o WHERE id=?",org);
        List<Step> steps=new ArrayList<>();
        steps.add(new Step("COMPANY",(boolean)row.get("company")));
        steps.add(new Step("LOGO",(boolean)row.get("logo")));
        steps.add(new Step("QUOTE",(boolean)row.get("quote")));
        steps.add(new Step("PLANNING",planning));
        steps.add(new Step("BOOKING",planning&&(boolean)row.get("slots")&&(boolean)row.get("booking")));
        return steps;
    }
    private int count(String sql,UUID org){return db.queryForObject(sql,Integer.class,org);}
    private Amount amount(String sql,UUID org){return db.queryForObject(sql,(rs,n)->new Amount(rs.getInt(1),rs.getBigDecimal(2)),org);}
}
