package ar.com.dimensiontech.gestion.sales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class SalesCreditBalanceTest {
    @Test
    void partialApplicationKeepsOnlyTheUnusedAmountAvailable() {
        assertEquals(new BigDecimal("60.00"), SalesService.calculateAvailableCredit(
                new BigDecimal("100.00"), new BigDecimal("40.00"), BigDecimal.ZERO));
    }

    @Test
    void fullApplicationLeavesNoAvailableCredit() {
        assertEquals(new BigDecimal("0.00"), SalesService.calculateAvailableCredit(
                new BigDecimal("100.00"), new BigDecimal("100.00"), BigDecimal.ZERO));
    }

    @Test
    void reversingAnApplicationRestoresExactlyThatAmount() {
        assertEquals(new BigDecimal("35.00"), SalesService.calculateAvailableCredit(
                new BigDecimal("100.00"), new BigDecimal("85.00"), new BigDecimal("20.00")));
    }

    @Test
    void rejectsReversalsGreaterThanApplications() {
        assertThrows(IllegalStateException.class, () -> SalesService.calculateAvailableCredit(
                new BigDecimal("100.00"), new BigDecimal("10.00"), new BigDecimal("11.00")));
    }

    @Test
    void rejectsNetApplicationsGreaterThanOriginalCredit() {
        assertThrows(IllegalStateException.class, () -> SalesService.calculateAvailableCredit(
                new BigDecimal("100.00"), new BigDecimal("110.00"), BigDecimal.ZERO));
    }

    @Test
    void rejectsNegativeAmounts() {
        assertThrows(IllegalArgumentException.class, () -> SalesService.calculateAvailableCredit(
                new BigDecimal("100.00"), new BigDecimal("-1.00"), BigDecimal.ZERO));
    }
}
