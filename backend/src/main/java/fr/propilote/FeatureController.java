package fr.propilote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController @RequestMapping("/api/features")
public class FeatureController {
    private final JdbcTemplate db;
    FeatureController(JdbcTemplate db){this.db=db;}
    @GetMapping public List<Map<String,Object>> list(){return db.queryForList("SELECT feature,enabled FROM organization_feature_flags WHERE organization_id=? ORDER BY feature",SecurityConfig.current().organizationId());}
}
