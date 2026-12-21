package fr.propilote;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;

class QuotePricingTest {
    @Test void calculatesMultipleLinesAndVatInCents(){
        var items=List.of(new QuoteController.Item("Pose",new BigDecimal("2"),new BigDecimal("12.35")),new QuoteController.Item("Matériel",BigDecimal.ONE,new BigDecimal("5.55")));
        var result=QuotePricing.calculate(items,new BigDecimal("20.00"));
        assertEquals(new BigDecimal("30.25"),result.excl());
        assertEquals(new BigDecimal("6.05"),result.vat());
        assertEquals(new BigDecimal("36.30"),result.incl());
    }
    @Test void roundsEachLineBeforeAddingAndDefaultsVatToZero(){
        var items=List.of(new QuoteController.Item("A",new BigDecimal("1.25"),new BigDecimal("19.99")),new QuoteController.Item("B",new BigDecimal("0.50"),new BigDecimal("0.03")));
        var result=QuotePricing.calculate(items,null);
        assertEquals(new BigDecimal("25.01"),result.excl());
        assertEquals(new BigDecimal("0.00"),result.vat());
        assertEquals(new BigDecimal("25.01"),result.incl());
    }
}
