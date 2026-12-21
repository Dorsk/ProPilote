package fr.propilote;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.UUID;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.Arrays;
import java.util.List;

@Service public class AiOrchestratorService {
    private final JdbcTemplate db;private final String mode;
    AiOrchestratorService(JdbcTemplate db,@Value("${app.ai-mode}") String mode){this.db=db;this.mode=mode;}
    @Transactional public String extractQuoteDraft(UUID org,String text){
        consume(org);
        if(!mode.equals("MOCK"))throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED,"Fournisseur IA non configuré");
        try{return new ObjectMapper().writeValueAsString(Map.of("items",List.of(Map.of("description",text,"quantity",1,"unitPrice",0))));}
        catch(Exception ex){throw new IllegalStateException(ex);}
    }
    @Transactional public String summarizePdf(UUID org,String text){
        consume(org);
        if(!mode.equals("MOCK"))throw new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED,"Fournisseur IA non configuré");
        var points=Arrays.stream(text.split("\\R")).map(String::trim).filter(line->!line.isBlank()).limit(5).map(line->line.length()>300?line.substring(0,300):line).toList();
        try{return new ObjectMapper().writeValueAsString(Map.of("mode","MOCK","points",points,"warning","Résumé de démonstration à vérifier sur le document original"));}
        catch(Exception ex){throw new IllegalStateException(ex);}
    }
    private void consume(UUID org){
        int quota=db.queryForObject("SELECT ai_monthly_quota FROM organizations WHERE id=?",Integer.class,org);
        LocalDate month=LocalDate.now().withDayOfMonth(1);
        db.update("INSERT INTO ai_usage(organization_id,month_start,request_count) VALUES (?,?,0) ON CONFLICT DO NOTHING",org,month);
        int used=db.queryForObject("SELECT request_count FROM ai_usage WHERE organization_id=? AND month_start=? FOR UPDATE",Integer.class,org,month);
        if(used>=quota)throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Quota IA atteint");
        db.update("UPDATE ai_usage SET request_count=request_count+1 WHERE organization_id=? AND month_start=?",org,month);
    }
}
