package fr.propilote;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Annuaire : artisans d'un métier dont la zone couvre l'adresse, avec leurs créneaux libres. Classement par distance. */
@RestController @RequestMapping("/api/public/directory")
public class DirectoryController {
    public record Artisan(String slug,String name,List<String> trades,String city,double distanceKm,double latitude,double longitude,Double rating,int reviewCount,List<BookingService.Slot> slots) {}
    private static final int RESULTS=30,DAYS=6;
    private final JdbcTemplate db;private final BookingService bookings;
    DirectoryController(JdbcTemplate db,BookingService bookings){this.db=db;this.bookings=bookings;}

    @GetMapping @Transactional public List<Artisan> search(@RequestParam String trade,@RequestParam double lat,@RequestParam double lon,
            @RequestParam(required=false) LocalDate day,@RequestParam(defaultValue="ANY") String moment){
        if(!Trades.ALL.contains(trade)||Math.abs(lat)>90||Math.abs(lon)>180||!List.of("ANY","MORNING","AFTERNOON").contains(moment))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Recherche invalide");
        LocalDate from=day==null?LocalDate.now(BookingService.ZONE):day,to=from.plusDays(DAYS);
        // Distance orthodromique (formule de haversine), suffisante à l'échelle d'une zone d'intervention.
        var candidates=db.queryForList("""
                SELECT * FROM (
                  SELECT o.id,o.booking_slug,o.name,o.city,o.service_radius_km,o.latitude,o.longitude,
                    12742*asin(sqrt(power(sin(radians(o.latitude-?)/2),2)+cos(radians(?))*cos(radians(o.latitude))*power(sin(radians(o.longitude-?)/2),2))) AS distance
                  FROM organizations o
                  JOIN organization_feature_flags f ON f.organization_id=o.id AND f.feature='APPOINTMENTS' AND f.enabled
                  JOIN organization_trades t ON t.organization_id=o.id AND t.trade=?
                  WHERE o.directory_listed AND o.booking_enabled AND o.latitude IS NOT NULL AND o.longitude IS NOT NULL AND o.siret<>''
                ) found WHERE distance<=service_radius_km ORDER BY distance LIMIT ?""",lat,lat,lon,trade,RESULTS);
        List<Artisan> results=new ArrayList<>();
        for(var row:candidates){
            UUID id=(UUID)row.get("id");
            var slots=bookings.freeSlots(id).stream().filter(slot->{
                var start=slot.startsAt().atZoneSameInstant(BookingService.ZONE);
                if(start.toLocalDate().isBefore(from)||!start.toLocalDate().isBefore(to))return false;
                return moment.equals("ANY")||(moment.equals("MORNING")==(start.getHour()<12));
            }).toList();
            if(slots.isEmpty())continue;
            var stats=db.queryForMap("SELECT round(avg(rating),1)::float8 AS rating,count(*)::int AS total FROM reviews WHERE organization_id=?",id);
            results.add(new Artisan((String)row.get("booking_slug"),(String)row.get("name"),db.queryForList("SELECT trade FROM organization_trades WHERE organization_id=? ORDER BY trade",String.class,id),
                    (String)row.get("city"),Math.round((double)row.get("distance")*10)/10.0,
                    approximate(row.get("latitude")),approximate(row.get("longitude")),(Double)stats.get("rating"),(int)stats.get("total"),slots));
        }
        // Les artisans libres le jour demandé passent devant, puis la distance.
        results.sort(Comparator.<Artisan,Boolean>comparing(a->a.slots().stream().noneMatch(s->s.startsAt().toLocalDate().equals(from))).thenComparingDouble(Artisan::distanceKm));
        return results;
    }
    /** Position publique arrondie au centième de degré (environ 1 km) : le point de départ peut être un domicile. */
    private static double approximate(Object coordinate){return Math.round((double)coordinate*100)/100.0;}
}
