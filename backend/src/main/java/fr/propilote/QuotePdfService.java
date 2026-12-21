package fr.propilote;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Service;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

@Service
public class QuotePdfService {
    private final PDType1Font normal=new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold=new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    public byte[] render(QuoteController.Quote quote,String organizationName) throws IOException {
        List<String> lines=new ArrayList<>();
        lines.add("DEVIS N° "+String.format("%06d",quote.number()));lines.add("Entreprise : "+organizationName);lines.add("Objet : "+quote.title());lines.add("Statut : "+quote.status());lines.add(" ");
        for(var item:quote.items())lines.add(item.description()+"  |  "+item.quantity()+" x "+item.unitPrice()+" EUR");
        lines.add(" ");lines.add("Total HT : "+quote.totalAmount()+" EUR");lines.add("TVA ("+quote.vatRate()+" %) : "+quote.vatAmount()+" EUR");lines.add("Total TTC : "+quote.totalIncl()+" EUR");
        try(PDDocument document=new PDDocument()){
            PDPage page=null;PDPageContentStream stream=null;int y=0;
            for(int i=0;i<lines.size();i++){
                if(stream==null||y<55){if(stream!=null)stream.close();page=new PDPage();document.addPage(page);stream=new PDPageContentStream(document,page);y=780;}
                stream.beginText();stream.setFont(i==0?bold:normal,i==0?15:11);stream.newLineAtOffset(45,y);
                stream.showText(safe(lines.get(i)));stream.endText();y-=i==0?30:19;
            }
            if(stream!=null)stream.close();
            ByteArrayOutputStream out=new ByteArrayOutputStream();document.save(out);return out.toByteArray();
        }
    }
    private String safe(String value){StringBuilder result=new StringBuilder();for(int i=0;i<value.length()&&result.length()<100;i++){char c=value.charAt(i);if(c=='\n'||c=='\r')c=' ';try{normal.encode(String.valueOf(c));result.append(c);}catch(Exception ex){result.append('?');}}return result.toString();}
}
