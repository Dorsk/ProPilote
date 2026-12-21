package fr.propilote;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import java.util.UUID;

@Component
public class TenantAccess {
    private final JdbcTemplate db;
    TenantAccess(JdbcTemplate db){this.db=db;}
    public UUID org(){return SecurityConfig.current().organizationId();}
    public void feature(String name){
        Integer count=db.queryForObject("SELECT count(*) FROM organization_feature_flags WHERE organization_id=? AND feature=? AND enabled",Integer.class,org(),name);
        if(count==null||count==0)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Module désactivé");
    }
    public void belongs(String table,UUID id){
        if(id==null)return;
        String sql=switch(table){case "customers"->"SELECT count(*) FROM customers WHERE organization_id=? AND id=?";case "jobs"->"SELECT count(*) FROM jobs WHERE organization_id=? AND id=?";case "quotes"->"SELECT count(*) FROM quotes WHERE organization_id=? AND id=?";case "inventory_items"->"SELECT count(*) FROM inventory_items WHERE organization_id=? AND id=?";default->throw new IllegalArgumentException("Unsupported table");};
        Integer count=db.queryForObject(sql,Integer.class,org(),id);
        if(count==null||count==0)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Ressource introuvable");
    }
}
