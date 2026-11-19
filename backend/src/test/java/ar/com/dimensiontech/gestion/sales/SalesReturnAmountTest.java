package ar.com.dimensiontech.gestion.sales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class SalesReturnAmountTest {
    @Test
    void partialReturnsReconcileTheFinalCentToOriginalLineValue() {
        BigDecimal subtotal = new BigDecimal("100.00");
        BigDecimal sold = new BigDecimal("3.0000");
        BigDecimal first = SalesReturnsService.calculateReturnAmount(
                subtotal, sold, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ONE);
        BigDecimal second = SalesReturnsService.calculateReturnAmount(
                subtotal, sold, BigDecimal.ONE, first, BigDecimal.ONE);
        BigDecimal third = SalesReturnsService.calculateReturnAmount(
                subtotal, sold, new BigDecimal("2.0000"), first.add(second), BigDecimal.ONE);
        assertEquals(new BigDecimal("33.33"), first);
        assertEquals(new BigDecimal("33.33"), second);
        assertEquals(new BigDecimal("33.34"), third);
        assertEquals(subtotal, first.add(second).add(third));
    }

    @Test
    void finalPartialReturnUsesExactRemainingAmountAfterEarlierPartialRefunds() {
        BigDecimal amount = SalesReturnsService.calculateReturnAmount(
                new BigDecimal("80.00"), new BigDecimal("2.0000"),
                BigDecimal.ONE, new BigDecimal("40.00"), BigDecimal.ONE);
        assertEquals(new BigDecimal("40.00"), amount);
    }

    @Test
    void rejectsQuantityBeyondRemainingSoldQuantity() {
        assertThrows(IllegalArgumentException.class, () -> SalesReturnsService.calculateReturnAmount(
                new BigDecimal("100.00"), new BigDecimal("2.0000"),
                BigDecimal.ONE, new BigDecimal("50.00"), new BigDecimal("1.5000")));
    }
}
