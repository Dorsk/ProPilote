package fr.propilote;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Réduit une image avant stockage : 2000 pixels au plus sur le grand côté, orientation appliquée
 * et métadonnées (position GPS, date, appareil) supprimées par le réencodage.
 */
final class ImageCompressor {
    static final int MAX_SIDE=2000;
    /** Couvre les photos de 48 et 50 mégapixels. */
    private static final long MAX_PIXELS=80_000_000;
    private static final float QUALITY=0.82f;
    /** Au-delà, un PNG sans transparence est une photo : le JPEG est bien plus léger. */
    private static final int LARGE_PNG=500_000;
    record Result(byte[] bytes,String extension) {}
    private ImageCompressor(){}

    static Result compress(byte[] source,String type) throws IOException {
        BufferedImage image=read(source);
        int orientation=type.equals("jpg")?orientation(source):1;
        boolean transparent=type.equals("png")&&image.getColorModel().hasAlpha();
        BufferedImage result=draw(image,orientation,transparent);
        if(type.equals("png")){
            var png=new ByteArrayOutputStream();ImageIO.write(result,"png",png);
            if(transparent||png.size()<=LARGE_PNG)return new Result(png.toByteArray(),"png");
        }
        return new Result(jpeg(result),"jpg");
    }

    /** Lit une image en sautant des pixels si elle est très grande, pour limiter la mémoire. */
    private static BufferedImage read(byte[] source) throws IOException {
        try(ImageInputStream input=ImageIO.createImageInputStream(new ByteArrayInputStream(source))){
            var readers=ImageIO.getImageReaders(input);
            if(!readers.hasNext())throw new IOException("Invalid image");
            ImageReader reader=readers.next();
            try{
                reader.setInput(input);
                int width=reader.getWidth(0),height=reader.getHeight(0);
                if(width<1||height<1||(long)width*height>MAX_PIXELS)throw new IOException("Image dimensions out of range");
                ImageReadParam param=reader.getDefaultReadParam();
                int step=Math.max(1,Math.max(width,height)/MAX_SIDE);
                param.setSourceSubsampling(step,step,0,0);
                return reader.read(0,param);
            }finally{reader.dispose();}
        }
    }

    private static BufferedImage draw(BufferedImage image,int orientation,boolean transparent){
        int width=image.getWidth(),height=image.getHeight();
        double scale=Math.min(1,(double)MAX_SIDE/Math.max(width,height));
        int w=Math.max(1,(int)Math.round(width*scale)),h=Math.max(1,(int)Math.round(height*scale));
        boolean turned=orientation>=5;
        BufferedImage result=new BufferedImage(turned?h:w,turned?w:h,transparent?BufferedImage.TYPE_INT_ARGB:BufferedImage.TYPE_INT_RGB);
        // Les huit orientations EXIF : miroirs et quarts de tour.
        AffineTransform transform=switch(orientation){
            case 2->new AffineTransform(-1,0,0,1,w,0);
            case 3->new AffineTransform(-1,0,0,-1,w,h);
            case 4->new AffineTransform(1,0,0,-1,0,h);
            case 5->new AffineTransform(0,1,1,0,0,0);
            case 6->new AffineTransform(0,1,-1,0,h,0);
            case 7->new AffineTransform(0,-1,-1,0,h,w);
            case 8->new AffineTransform(0,-1,1,0,0,w);
            default->new AffineTransform();
        };
        Graphics2D graphics=result.createGraphics();
        try{
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            if(!transparent){graphics.setColor(Color.WHITE);graphics.fillRect(0,0,result.getWidth(),result.getHeight());}
            graphics.transform(transform);
            graphics.drawImage(image,0,0,w,h,null);
        }finally{graphics.dispose();}
        return result;
    }

    private static byte[] jpeg(BufferedImage image) throws IOException {
        ImageWriter writer=ImageIO.getImageWritersByFormatName("jpg").next();
        var bytes=new ByteArrayOutputStream();
        try(ImageOutputStream output=ImageIO.createImageOutputStream(bytes)){
            writer.setOutput(output);
            ImageWriteParam param=writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);param.setCompressionQuality(QUALITY);
            writer.write(null,new IIOImage(image,null,null),param);
        }finally{writer.dispose();}
        return bytes.toByteArray();
    }

    /** Orientation EXIF (1 à 8) d'un JPEG ; 1 si elle est absente ou illisible. */
    static int orientation(byte[] jpeg){
        try{
            ByteBuffer data=ByteBuffer.wrap(jpeg);
            int position=2;
            while(position+4<=jpeg.length&&(jpeg[position]&255)==0xFF){
                int marker=jpeg[position+1]&255,length=data.getShort(position+2)&0xFFFF;
                if(marker==0xDA)break;
                if(marker==0xE1&&data.getInt(position+4)==0x45786966){// "Exif"
                    int tiff=position+10;
                    data.order(jpeg[tiff]=='I'?ByteOrder.LITTLE_ENDIAN:ByteOrder.BIG_ENDIAN);
                    int directory=tiff+data.getInt(tiff+4);
                    int entries=data.getShort(directory)&0xFFFF;
                    for(int i=0;i<entries;i++){
                        int entry=directory+2+i*12;
                        if((data.getShort(entry)&0xFFFF)==0x0112){
                            int value=data.getShort(entry+8)&0xFFFF;
                            return value>=1&&value<=8?value:1;
                        }
                    }
                    break;
                }
                position+=2+length;
            }
        }catch(IndexOutOfBoundsException ex){return 1;}
        return 1;
    }
}
