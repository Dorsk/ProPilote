package fr.propilote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;

/** Paire de clés VAPID, créée au premier besoin puis conservée en base. */
@Component
class PushKeys {
    private final JdbcTemplate db;
    PushKeys(JdbcTemplate db){this.db=db;}

    synchronized String publicKey(){ensure();return value("vapid_public");}
    synchronized ECPrivateKey privateKey(){
        ensure();
        try{return (ECPrivateKey)KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(value("vapid_private"))));}
        catch(Exception ex){throw new IllegalStateException(ex);}
    }
    private String value(String name){return db.queryForObject("SELECT value FROM app_secrets WHERE name=?",String.class,name);}
    private void ensure(){
        if(db.queryForObject("SELECT count(*) FROM app_secrets WHERE name IN ('vapid_public','vapid_private')",Integer.class)==2)return;
        try{
            var generator=KeyPairGenerator.getInstance("EC");generator.initialize(new ECGenParameterSpec("secp256r1"));
            var pair=generator.generateKeyPair();
            var point=((ECPublicKey)pair.getPublic()).getW();
            byte[] raw=new byte[65];raw[0]=4;copy(point.getAffineX(),raw,1);copy(point.getAffineY(),raw,33);
            db.update("DELETE FROM app_secrets WHERE name IN ('vapid_public','vapid_private')");
            db.update("INSERT INTO app_secrets(name,value) VALUES ('vapid_public',?),('vapid_private',?)",
                    Base64.getUrlEncoder().withoutPadding().encodeToString(raw),Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()));
        }catch(Exception ex){throw new IllegalStateException(ex);}
    }
    private static void copy(BigInteger number,byte[] target,int offset){
        byte[] bytes=number.toByteArray();
        if(bytes.length>32)bytes=Arrays.copyOfRange(bytes,bytes.length-32,bytes.length);
        System.arraycopy(bytes,0,target,offset+32-bytes.length,bytes.length);
    }
}
