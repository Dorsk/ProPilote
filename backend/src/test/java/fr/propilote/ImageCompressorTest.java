package fr.propilote;

import org.junit.jupiter.api.Test;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ImageCompressorTest {
    private static byte[] encode(BufferedImage image,String format) throws IOException {
        var bytes=new ByteArrayOutputStream();ImageIO.write(image,format,bytes);return bytes.toByteArray();
    }
    private static BufferedImage noise(int width,int height){
        var image=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        var random=new Random(1);
        // Grain d'un pixel à l'autre, comme sur une photo : il se compresse mal tant que l'image n'est pas réduite.
        for(int x=0;x<width;x++)for(int y=0;y<height;y++)image.setRGB(x,y,random.nextInt(0x1000000));
        return image;
    }
    private static BufferedImage decode(byte[] bytes) throws IOException {return ImageIO.read(new ByteArrayInputStream(bytes));}
    /** Ajoute un bloc EXIF portant l'orientation, comme le fait un téléphone. */
    private static byte[] withOrientation(byte[] jpeg,int orientation){
        byte[] tiff={'M','M',0,42,0,0,0,8,0,1,1,18,0,3,0,0,0,1,0,(byte)orientation,0,0,0,0,0,0};
        var out=new ByteArrayOutputStream();
        out.write(jpeg,0,2);out.write(0xFF);out.write(0xE1);out.write(0);out.write(tiff.length+8);
        out.writeBytes("Exif\0\0".getBytes(StandardCharsets.US_ASCII));out.writeBytes(tiff);
        out.write(jpeg,2,jpeg.length-2);
        return out.toByteArray();
    }

    @Test void largePhotoIsReducedRotatedAndStripped() throws IOException {
        byte[] photo=withOrientation(encode(noise(4000,3000),"jpg"),6);
        assertEquals(6,ImageCompressor.orientation(photo));
        var result=ImageCompressor.compress(photo,"jpg");
        var image=decode(result.bytes());
        assertEquals(1500,image.getWidth());
        assertEquals(2000,image.getHeight());
        assertTrue(result.bytes().length<photo.length);
        assertFalse(new String(result.bytes(),StandardCharsets.ISO_8859_1).contains("Exif"));
    }

    @Test void veryLargePhotoIsAccepted() throws IOException {
        var image=decode(ImageCompressor.compress(encode(new BufferedImage(8064,6048,BufferedImage.TYPE_INT_RGB),"jpg"),"jpg").bytes());
        assertEquals(2000,image.getWidth());
    }

    @Test void transparentPngStaysPngAndLargeOpaquePngBecomesJpeg() throws IOException {
        var signature=ImageCompressor.compress(encode(new BufferedImage(600,200,BufferedImage.TYPE_INT_ARGB),"png"),"png");
        assertEquals("png",signature.extension());
        assertTrue(decode(signature.bytes()).getColorModel().hasAlpha());
        assertEquals("jpg",ImageCompressor.compress(encode(noise(2400,1800),"png"),"png").extension());
    }

    @Test void damagedImageIsRejected(){
        assertThrows(IOException.class,()->ImageCompressor.compress(new byte[]{(byte)255,(byte)216,(byte)255,0},"jpg"));
    }
}
