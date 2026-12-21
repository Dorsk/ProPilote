package fr.propilote;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import java.io.ByteArrayInputStream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.apache.pdfbox.Loader;

public interface StorageService {
    String store(UUID organizationId,MultipartFile file) throws IOException;
    byte[] load(UUID organizationId,String path) throws IOException;
    void delete(UUID organizationId,String path) throws IOException;
}

@Service class LocalStorageService implements StorageService {
    private final Path root;
    LocalStorageService(@Value("${app.upload-dir}") String root){this.root=Path.of(root).toAbsolutePath().normalize();}
    public String store(UUID organizationId,MultipartFile file) throws IOException {
        if(file.getSize()>10_000_000)throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,"Fichier trop volumineux");
        byte[] bytes=file.getBytes();String type;
        if(bytes.length>=4 && bytes[0]==0x25 && bytes[1]==0x50 && bytes[2]==0x44 && bytes[3]==0x46)type="pdf";
        else if(bytes.length>=3 && (bytes[0]&255)==255 && (bytes[1]&255)==216 && (bytes[2]&255)==255)type="jpg";
        else if(bytes.length>=8 && (bytes[0]&255)==137 && bytes[1]==80 && bytes[2]==78 && bytes[3]==71 && bytes[4]==13 && bytes[5]==10 && bytes[6]==26 && bytes[7]==10)type="png";
        else throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Type de fichier non autorisé");
        try {
            if(type.equals("pdf")) {try(var document=Loader.loadPDF(bytes)){if(document.getNumberOfPages()<1)throw new IOException("Empty PDF");}}
            else try(ImageInputStream input=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
                var readers=ImageIO.getImageReaders(input);if(!readers.hasNext())throw new IOException("Invalid image");
                ImageReader reader=readers.next();try{reader.setInput(input);long pixels=(long)reader.getWidth(0)*reader.getHeight(0);if(pixels<1||pixels>25_000_000)throw new IOException("Image dimensions out of range");}finally{reader.dispose();}
            }
        } catch(Exception ex){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Fichier illisible ou invalide");}
        Path dir=root.resolve(organizationId.toString());Files.createDirectories(dir);Path target=dir.resolve(UUID.randomUUID()+"."+type);
        Files.write(target,bytes,StandardOpenOption.CREATE_NEW);return root.relativize(target).toString().replace('\\','/');
    }
    public byte[] load(UUID organizationId,String path) throws IOException {
        Path ownRoot=root.resolve(organizationId.toString()).normalize();
        Path target=root.resolve(path).normalize();
        if(!target.startsWith(ownRoot) || !Files.isRegularFile(target))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Fichier introuvable");
        if(!target.toRealPath().startsWith(ownRoot.toRealPath()))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Fichier introuvable");
        return Files.readAllBytes(target);
    }
    public void delete(UUID organizationId,String path) throws IOException {
        Path ownRoot=root.resolve(organizationId.toString()).normalize();Path target=root.resolve(path).normalize();
        if(!target.startsWith(ownRoot))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Chemin invalide");
        if(Files.exists(target) && target.toRealPath().startsWith(ownRoot.toRealPath()))Files.delete(target);
    }
}
