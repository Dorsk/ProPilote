package fr.propilote;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.HexFormat;

/** Jetons aléatoires des liens et sessions ; seule leur empreinte est conservée quand le lien n'a pas à être réaffiché. */
final class Tokens {
    private static final SecureRandom RANDOM=new SecureRandom();
    private Tokens(){}
    static String random(){byte[] bytes=new byte[32];RANDOM.nextBytes(bytes);return HexFormat.of().formatHex(bytes);}
    static String hash(String raw){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception ex){throw new IllegalStateException(ex);}
    }
}
