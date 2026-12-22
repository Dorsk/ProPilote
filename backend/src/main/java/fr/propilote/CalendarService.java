package fr.propilote;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agendas Google et Outlook : les heures occupées retirent des créneaux, les rendez-vous confirmés sont ajoutés.
 * Inactif tant que l'identifiant et le secret OAuth du fournisseur ne sont pas configurés.
 */
@Service
public class CalendarService {
    public record Busy(Instant start,Instant end) {}
    private record Cached(Instant until,List<Busy> periods) {}
    private static final Logger LOG=LoggerFactory.getLogger(CalendarService.class);
    static final List<String> PROVIDERS=List.of("google","microsoft");
    private static final Map<String,String> SCOPES=Map.of(
            "google","https://www.googleapis.com/auth/calendar.events.freebusy https://www.googleapis.com/auth/calendar.events",
            "microsoft","offline_access Calendars.ReadWrite");
    private final JdbcTemplate db;private final Environment env;private final RestClient http;
    private final SecretKeySpec key;private final SecureRandom random=new SecureRandom();
    private final Map<String,Cached> cache=new ConcurrentHashMap<>();

    CalendarService(JdbcTemplate db,Environment env){
        this.db=db;this.env=env;
        var factory=new SimpleClientHttpRequestFactory();factory.setConnectTimeout(4000);factory.setReadTimeout(6000);
        this.http=RestClient.builder().requestFactory(factory).build();
        try{this.key=new SecretKeySpec(MessageDigest.getInstance("SHA-256").digest(("calendar:"+env.getRequiredProperty("app.jwt-secret")).getBytes(StandardCharsets.UTF_8)),"AES");}
        catch(Exception ex){throw new IllegalStateException(ex);}
    }

    private String setting(String provider,String name){return env.getProperty("app.calendar."+provider+"."+name,"");}
    boolean configured(String provider){return !setting(provider,"client-id").isBlank()&&!setting(provider,"client-secret").isBlank();}
    private String redirectUri(){return env.getRequiredProperty("app.frontend-origin")+"/api/public/calendar/callback";}

    URI authorizationUrl(String provider,String state){
        var url=UriComponentsBuilder.fromUriString(setting(provider,"auth-url"))
                .queryParam("client_id","{id}").queryParam("redirect_uri","{redirect}").queryParam("response_type","code")
                .queryParam("scope","{scope}").queryParam("state","{state}");
        if(provider.equals("google"))url.queryParam("access_type","offline").queryParam("prompt","consent");
        return url.encode().build(Map.of("id",setting(provider,"client-id"),"redirect",redirectUri(),"scope",SCOPES.get(provider),"state",state));
    }

    private JsonNode token(String provider,String grant,String field,String value){
        var form=new LinkedMultiValueMap<String,String>();
        form.add("client_id",setting(provider,"client-id"));form.add("client_secret",setting(provider,"client-secret"));
        form.add("grant_type",grant);form.add(field,value);
        if(grant.equals("authorization_code"))form.add("redirect_uri",redirectUri());
        return http.post().uri(setting(provider,"token-url")).contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(JsonNode.class);
    }

    void connect(UUID organizationId,String provider,String code){
        JsonNode answer=token(provider,"authorization_code","code",code);
        String refresh=answer==null?"":answer.path("refresh_token").asText("");
        if(refresh.isBlank())throw new IllegalStateException("Aucun jeton de rafraîchissement reçu");
        db.update("INSERT INTO calendar_connections(organization_id,provider,refresh_token) VALUES (?,?,?) ON CONFLICT (organization_id,provider) DO UPDATE SET refresh_token=excluded.refresh_token,last_error=NULL,connected_at=now()",organizationId,provider,encrypt(refresh));
        cache.remove(organizationId+provider);
    }
    void disconnect(UUID organizationId,String provider){
        db.update("DELETE FROM calendar_connections WHERE organization_id=? AND provider=?",organizationId,provider);
        db.update("DELETE FROM calendar_events WHERE organization_id=? AND provider=?",organizationId,provider);
        cache.remove(organizationId+provider);
    }

    private String access(UUID organizationId,String provider,String storedToken){
        JsonNode answer=token(provider,"refresh_token","refresh_token",decrypt(storedToken));
        String rotated=answer.path("refresh_token").asText("");
        if(!rotated.isBlank())db.update("UPDATE calendar_connections SET refresh_token=? WHERE organization_id=? AND provider=?",encrypt(rotated),organizationId,provider);
        return answer.path("access_token").asText();
    }

    /** Heures occupées des agendas connectés. Une panne du fournisseur est signalée à l'artisan sans bloquer les réservations. */
    List<Busy> busy(UUID organizationId,Instant from,Instant to){
        List<Busy> all=new ArrayList<>();
        for(var row:db.queryForList("SELECT provider,refresh_token FROM calendar_connections WHERE organization_id=?",organizationId)){
            String provider=(String)row.get("provider");
            if(!configured(provider))continue;
            Cached cached=cache.get(organizationId+provider);
            if(cached==null||cached.until().isBefore(Instant.now())){
                try{
                    cached=new Cached(Instant.now().plusSeconds(60),fetch(provider,access(organizationId,provider,(String)row.get("refresh_token")),from,to));
                    status(organizationId,provider,null);
                }catch(Exception ex){
                    LOG.warn("Agenda {} illisible : {}",provider,ex.getClass().getSimpleName());
                    status(organizationId,provider,"Lecture impossible : reconnectez l'agenda");
                    cached=new Cached(Instant.now().plusSeconds(60),List.of());
                }
                cache.put(organizationId+provider,cached);
            }
            all.addAll(cached.periods());
        }
        return all;
    }
    private void status(UUID organizationId,String provider,String error){
        db.update("UPDATE calendar_connections SET last_error=? WHERE organization_id=? AND provider=?",error,organizationId,provider);
    }

    private List<Busy> fetch(String provider,String access,Instant from,Instant to){
        List<Busy> periods=new ArrayList<>();
        if(provider.equals("google")){
            JsonNode body=http.post().uri(setting(provider,"api-url")+"/freeBusy").header("Authorization","Bearer "+access).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("timeMin",from.toString(),"timeMax",to.toString(),"items",List.of(Map.of("id","primary")))).retrieve().body(JsonNode.class);
            for(JsonNode period:body.path("calendars").path("primary").path("busy"))
                periods.add(new Busy(OffsetDateTime.parse(period.path("start").asText()).toInstant(),OffsetDateTime.parse(period.path("end").asText()).toInstant()));
        }else{
            String next=setting(provider,"api-url")+"/me/calendarView?startDateTime="+from+"&endDateTime="+to+"&$select=start,end,showAs&$top=100";
            for(int page=0;next!=null&&page<10;page++){
                JsonNode body=http.get().uri(URI.create(next.replace("$","%24"))).header("Authorization","Bearer "+access).header("Prefer","outlook.timezone=\"UTC\"").retrieve().body(JsonNode.class);
                for(JsonNode event:body.path("value")){
                    if(event.path("showAs").asText().equals("free"))continue;
                    periods.add(new Busy(LocalDateTime.parse(event.path("start").path("dateTime").asText()).toInstant(ZoneOffset.UTC),
                            LocalDateTime.parse(event.path("end").path("dateTime").asText()).toInstant(ZoneOffset.UTC)));
                }
                String link=body.path("@odata.nextLink").asText("");
                // On ne suit que les liens du même serveur : le jeton ne doit pas partir ailleurs.
                next=link.startsWith(setting(provider,"api-url"))?link:null;
            }
        }
        return periods;
    }

    /** Aligne les agendas sur les réservations : ajoute les confirmées, retire celles qui ne le sont plus. */
    @Scheduled(fixedDelayString="${app.outbox-delay-ms:30000}")
    void synchronize(){
        for(var row:db.queryForList("""
                SELECT b.id,b.organization_id,b.starts_at,b.ends_at,b.name,b.address,b.postcode,b.city,c.provider,c.refresh_token
                FROM bookings b JOIN calendar_connections c ON c.organization_id=b.organization_id
                WHERE b.status='ACCEPTED' AND b.ends_at>now()
                AND NOT EXISTS(SELECT 1 FROM calendar_events e WHERE e.booking_id=b.id AND e.provider=c.provider) LIMIT 20""")){
            apply(row,(provider,access)->{
                String title="Intervention : "+row.get("name"),place=row.get("address")+", "+row.get("postcode")+" "+row.get("city");
                Instant start=((java.sql.Timestamp)row.get("starts_at")).toInstant(),end=((java.sql.Timestamp)row.get("ends_at")).toInstant();
                Object body=provider.equals("google")
                        ?Map.of("summary",title,"location",place,"start",Map.of("dateTime",start.toString()),"end",Map.of("dateTime",end.toString()))
                        :Map.of("subject",title,"location",Map.of("displayName",place),"start",utc(start),"end",utc(end));
                JsonNode created=http.post().uri(setting(provider,"api-url")+(provider.equals("google")?"/calendars/primary/events":"/me/events"))
                        .header("Authorization","Bearer "+access).contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
                db.update("INSERT INTO calendar_events(booking_id,organization_id,provider,external_id) VALUES (?,?,?,?)",row.get("id"),row.get("organization_id"),provider,created.path("id").asText());
            });
        }
        for(var row:db.queryForList("""
                SELECT e.booking_id AS id,e.organization_id,e.external_id,c.provider,c.refresh_token
                FROM calendar_events e JOIN calendar_connections c ON c.organization_id=e.organization_id AND c.provider=e.provider
                JOIN bookings b ON b.id=e.booking_id WHERE b.status<>'ACCEPTED' LIMIT 20""")){
            apply(row,(provider,access)->{
                String path=(provider.equals("google")?"/calendars/primary/events/":"/me/events/")+row.get("external_id");
                try{http.delete().uri(URI.create(setting(provider,"api-url")+path)).header("Authorization","Bearer "+access).retrieve().toBodilessEntity();}
                catch(org.springframework.web.client.HttpClientErrorException.NotFound|org.springframework.web.client.HttpClientErrorException.Gone ignored){/* déjà supprimé */}
                db.update("DELETE FROM calendar_events WHERE booking_id=? AND provider=?",row.get("id"),provider);
            });
        }
    }
    private interface Action {void run(String provider,String access);}
    private void apply(Map<String,Object> row,Action action){
        String provider=(String)row.get("provider");UUID org=(UUID)row.get("organization_id");
        if(!configured(provider))return;
        try{action.run(provider,access(org,provider,(String)row.get("refresh_token")));cache.remove(org+provider);}
        catch(Exception ex){LOG.warn("Synchronisation {} impossible : {}",provider,ex.getClass().getSimpleName());status(org,provider,"Écriture impossible : reconnectez l'agenda");}
    }
    private static Map<String,String> utc(Instant instant){return Map.of("dateTime",LocalDateTime.ofInstant(instant,ZoneOffset.UTC).toString(),"timeZone","UTC");}

    private String encrypt(String value){
        try{
            byte[] iv=new byte[12];random.nextBytes(iv);var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,key,new GCMParameterSpec(128,iv));byte[] sealed=cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            byte[] out=Arrays.copyOf(iv,iv.length+sealed.length);System.arraycopy(sealed,0,out,iv.length,sealed.length);
            return Base64.getEncoder().encodeToString(out);
        }catch(Exception ex){throw new IllegalStateException(ex);}
    }
    private String decrypt(String value){
        try{
            byte[] in=Base64.getDecoder().decode(value);var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,in,0,12));
            return new String(cipher.doFinal(in,12,in.length-12),StandardCharsets.UTF_8);
        }catch(Exception ex){throw new IllegalStateException(ex);}
    }
}
