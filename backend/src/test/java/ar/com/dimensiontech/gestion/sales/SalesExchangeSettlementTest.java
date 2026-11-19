package ar.com.dimensiontech.gestion.sales;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class SalesExchangeSettlementTest {
    @Test
    void replacementMoreExpensiveChargesOnlyTheDifference() {
        var result = SalesExchangeService.calculateSettlement(
                new BigDecimal("40000.00"), new BigDecimal("45000.00"));
        assertEquals(new BigDecimal("40000.00"), result.creditApplied());
        assertEquals(new BigDecimal("5000.00"), result.differenceDue());
        assertEquals(new BigDecimal("0.00"), result.remainingCredit());
    }

    @Test
    void replacementCheaperLeavesTheDifferenceAsCustomerCredit() {
        var result = SalesExchangeService.calculateSettlement(
                new BigDecimal("40000.00"), new BigDecimal("35000.00"));
        assertEquals(new BigDecimal("35000.00"), result.creditApplied());
        assertEquals(new BigDecimal("0.00"), result.differenceDue());
        assertEquals(new BigDecimal("5000.00"), result.remainingCredit());
    }

    @Test
    void equalValueExchangeHasNoCollectionOrRemainingCredit() {
        var result = SalesExchangeService.calculateSettlement(
                new BigDecimal("40000.00"), new BigDecimal("40000.00"));
        assertEquals(new BigDecimal("40000.00"), result.creditApplied());
        assertEquals(new BigDecimal("0.00"), result.differenceDue());
        assertEquals(new BigDecimal("0.00"), result.remainingCredit());
    }

    @Test
    void rejectsNonPositiveValues() {
        assertThrows(IllegalArgumentException.class, () -> SalesExchangeService.calculateSettlement(
                BigDecimal.ZERO, new BigDecimal("100.00")));
    }
}
