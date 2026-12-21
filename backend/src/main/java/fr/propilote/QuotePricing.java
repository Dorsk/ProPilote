package fr.propilote;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

final class QuotePricing {
    record Totals(BigDecimal excl,BigDecimal vat,BigDecimal incl,BigDecimal rate) {}
    private QuotePricing() {}
    static Totals calculate(List<QuoteController.Item> items,BigDecimal vatRate){
        BigDecimal rate=vatRate==null?BigDecimal.ZERO:vatRate;
        BigDecimal excl=items.stream().map(item->item.quantity().multiply(item.unitPrice()).setScale(2,RoundingMode.HALF_UP)).reduce(BigDecimal.ZERO,BigDecimal::add).setScale(2,RoundingMode.HALF_UP);
        BigDecimal vat=excl.multiply(rate).divide(BigDecimal.valueOf(100),2,RoundingMode.HALF_UP);
        return new Totals(excl,vat,excl.add(vat),rate);
    }
}
