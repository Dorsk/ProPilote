package fr.propilote;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Service;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class QuotePdfService {
    /** Destinataire du devis ; les champs vides sont omis. */
    public record Client(String name,String address,String postcode,String city,String email,String phone) {}

    private static final float LEFT=45,RIGHT=550,BOTTOM=60,TOP=800,LEADING=14;
    private static final float QUANTITY_RIGHT=380,UNIT_RIGHT=465,DESCRIPTION_WIDTH=280;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private final PDType1Font normal=new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

    public byte[] render(QuoteController.Quote quote,OrganizationProfileController.Profile company,Client client,String worksite,LocalDate issuedOn,byte[] logo) throws IOException {
        try(PDDocument document=new PDDocument();Writer out=new Writer(document)){
            if(logo!=null)out.logo(logo);
            out.text(company.name(),bold,15,LEFT);out.down(20);
            out.paragraph(company.address(),normal,10,LEFT,300);
            out.paragraph(join(" ",company.postcode(),company.city()),normal,10,LEFT,300);
            out.paragraph(join(" · ",company.phone(),company.contactEmail()),normal,10,LEFT,300);
            out.paragraph(prefixed("SIRET : ",company.siret()),normal,10,LEFT,300);
            out.paragraph(prefixed("TVA intracommunautaire : ",company.vatNumber()),normal,10,LEFT,300);
            out.paragraph(company.legalInfo(),normal,10,LEFT,RIGHT-LEFT);
            out.down(12);

            out.text("DEVIS N° "+String.format("%06d",quote.number())+("DRAFT".equals(quote.status())?" (BROUILLON)":""),bold,14,LEFT);out.down(18);
            out.paragraph("Date : "+DATE.format(issuedOn)+" · Valable jusqu'au "+DATE.format(issuedOn.plusDays(company.quoteValidityDays())),normal,10,LEFT,RIGHT-LEFT);
            if(client!=null){
                out.down(6);out.paragraph("Client",bold,11,320,RIGHT-320);
                out.paragraph(client.name(),normal,10,320,RIGHT-320);
                out.paragraph(client.address(),normal,10,320,RIGHT-320);
                out.paragraph(join(" ",client.postcode(),client.city()),normal,10,320,RIGHT-320);
                out.paragraph(join(" · ",client.phone(),client.email()),normal,10,320,RIGHT-320);
            }
            out.down(6);
            out.paragraph("Objet : "+quote.title(),bold,11,LEFT,RIGHT-LEFT);
            out.paragraph(prefixed("Lieu des travaux : ",worksite),normal,10,LEFT,RIGHT-LEFT);
            out.down(10);

            out.tableHeader();
            for(var item:quote.items()){
                List<String> description=wrap(item.description(),normal,10,DESCRIPTION_WIDTH);
                boolean first=true;
                for(String line:description){
                    if(out.ensure(LEADING))out.tableHeader();
                    out.text(line,normal,10,LEFT);
                    if(first){
                        out.right(number(item.quantity()),normal,10,QUANTITY_RIGHT);
                        out.right(money(item.unitPrice()),normal,10,UNIT_RIGHT);
                        out.right(money(item.quantity().multiply(item.unitPrice()).setScale(2,RoundingMode.HALF_UP)),normal,10,RIGHT);
                        first=false;
                    }
                    out.down(LEADING);
                }
                out.down(4);
            }

            // Totaux, mentions et signature restent groupés sur une même page.
            out.ensure(190);out.rule();out.down(16);
            out.total("Total HT",money(quote.totalAmount()),normal);
            out.total("TVA ("+number(quote.vatRate())+" %)",money(quote.vatAmount()),normal);
            out.total("Total TTC",money(quote.totalIncl()),bold);
            if(company.vatExempt()&&quote.vatRate().signum()==0)out.paragraph("TVA non applicable, article 293 B du CGI.",normal,10,LEFT,RIGHT-LEFT);
            out.down(10);
            out.paragraph(prefixed("Conditions de paiement : ",company.paymentTerms()),normal,10,LEFT,RIGHT-LEFT);
            out.paragraph(prefixed("Assurance : ",company.insuranceInfo()),normal,10,LEFT,RIGHT-LEFT);
            out.ensure(80);out.down(16);
            out.paragraph("Bon pour accord (date, mention manuscrite et signature du client) :",normal,10,LEFT,RIGHT-LEFT);

            out.close();
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();document.save(bytes);return bytes.toByteArray();
        }
    }

    private static String join(String separator,String first,String second){
        if(blank(first))return blank(second)?"":second;
        return blank(second)?first:first+separator+second;
    }
    private static String prefixed(String label,String value){return blank(value)?"":label+value;}
    private static boolean blank(String value){return value==null||value.isBlank();}
    private static String number(BigDecimal value){return format("#,##0.##",value);}
    private static String money(BigDecimal value){return format("#,##0.00",value)+" €";}
    private static String format(String pattern,BigDecimal value){
        DecimalFormatSymbols symbols=DecimalFormatSymbols.getInstance(Locale.FRANCE);
        symbols.setGroupingSeparator(' ');// l'espace fine de Locale.FRANCE n'existe pas dans Helvetica
        return new DecimalFormat(pattern,symbols).format(value);
    }
    private float width(String value,PDType1Font font,float size) throws IOException {return font.getStringWidth(value)/1000*size;}

    /** Remplace les caractères absents de la police standard. */
    private String safe(String value){
        StringBuilder result=new StringBuilder();
        value.codePoints().forEach(code->{
            String c=Character.toString(code);
            try{normal.encode(c);result.append(c);}catch(Exception ex){result.append(Character.isWhitespace(code)?" ":"?");}
        });
        return result.toString();
    }
    /** Retour à la ligne sur les mots ; un mot plus large que la colonne est découpé. Aucun texte n'est tronqué. */
    private List<String> wrap(String value,PDType1Font font,float size,float max) throws IOException {
        List<String> lines=new ArrayList<>();
        for(String paragraph:value.split("\\R")){
            String line="";
            for(String word:safe(paragraph).split(" ")){
                String candidate=line.isEmpty()?word:line+" "+word;
                if(width(candidate,font,size)<=max){line=candidate;continue;}
                if(!line.isEmpty())lines.add(line);
                while(width(word,font,size)>max){
                    int end=word.length()-1;while(end>1&&width(word.substring(0,end),font,size)>max)end--;
                    lines.add(word.substring(0,end));word=word.substring(end);
                }
                line=word;
            }
            lines.add(line);
        }
        return lines;
    }

    private final class Writer implements AutoCloseable {
        private final PDDocument document;private PDPageContentStream stream;private float y;
        Writer(PDDocument document) throws IOException {this.document=document;newPage();}
        private void newPage() throws IOException {
            close();PDPage page=new PDPage(PDRectangle.A4);document.addPage(page);stream=new PDPageContentStream(document,page);y=TOP;
        }
        /** Ouvre une page si la hauteur demandée ne tient plus ; renvoie vrai dans ce cas. */
        boolean ensure(float height) throws IOException {if(y-height>=BOTTOM)return false;newPage();return true;}
        void down(float height){y-=height;}
        void text(String value,PDType1Font font,float size,float x) throws IOException {
            stream.beginText();stream.setFont(font,size);stream.newLineAtOffset(x,y);stream.showText(safe(value));stream.endText();
        }
        void right(String value,PDType1Font font,float size,float edge) throws IOException {text(value,font,size,edge-width(safe(value),font,size));}
        void paragraph(String value,PDType1Font font,float size,float x,float max) throws IOException {
            if(blank(value))return;
            for(String line:wrap(value,font,size,max)){ensure(LEADING);text(line,font,size,x);down(LEADING);}
        }
        void total(String label,String amount,PDType1Font font) throws IOException {text(label,font,11,320);right(amount,font,11,RIGHT);down(16);}
        /** En haut à droite, réduit pour tenir dans 150 × 60 points sans déformation. */
        void logo(byte[] content) throws IOException {
            var image=PDImageXObject.createFromByteArray(document,content,"logo");
            float scale=Math.min(1,Math.min(150f/image.getWidth(),60f/image.getHeight()));
            float width=image.getWidth()*scale,height=image.getHeight()*scale;
            stream.drawImage(image,RIGHT-width,y+12-height,width,height);
        }
        void rule() throws IOException {stream.moveTo(LEFT,y);stream.lineTo(RIGHT,y);stream.stroke();}
        void tableHeader() throws IOException {
            text("Désignation",bold,10,LEFT);right("Qté",bold,10,QUANTITY_RIGHT);right("P.U. HT",bold,10,UNIT_RIGHT);right("Total HT",bold,10,RIGHT);
            down(6);rule();down(LEADING);
        }
        @Override public void close() throws IOException {if(stream!=null){stream.close();stream=null;}}
    }
}
