package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;

import ar.com.dimensiontech.gestion.integrations.arca.ArcaGateway.FiscalCatalogEntry;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class ArcaFiscalCatalogServiceTest {
    @Test
    void validatesAgainstOfficialCatalogAndCachesItInMemory() {
        ArcaGateway gateway = mock(ArcaGateway.class);
        when(gateway.vatRates()).thenReturn(List.of(
                new FiscalCatalogEntry(5, "21%", "19940101", null, null)));
        when(gateway.receiverVatConditions(null)).thenReturn(List.of(
                new FiscalCatalogEntry(1, "IVA Responsable Inscripto", null, null, "A")));
        when(gateway.taxTypes()).thenReturn(List.of(
                new FiscalCatalogEntry(2, "Ingresos Brutos", null, null, null)));
        ArcaFiscalCatalogService service = new ArcaFiscalCatalogService(gateway);
        var voucher = new ArcaGateway.AuthorizeVoucher("idem-key-123", 1, 1, 1, 1,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "A", "1", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), BigDecimal.ZERO, new BigDecimal("121.00"), List.of(
                    new ArcaGateway.VoucherLine("repuesto", BigDecimal.ONE,
                            new BigDecimal("100.00"), new BigDecimal("100.00"),
                            new BigDecimal("21.00"), 5)));

        service.validate(voucher);
        service.validate(voucher);

        verify(gateway, times(1)).vatRates();
        verify(gateway, times(1)).receiverVatConditions(null);
        verify(gateway, times(1)).taxTypes();
    }

    @Test
    void rejectsTaxConditionNotReturnedByArca() {
        ArcaGateway gateway = mock(ArcaGateway.class);
        when(gateway.vatRates()).thenReturn(List.of(new FiscalCatalogEntry(5, "21%", null, null, null)));
        when(gateway.receiverVatConditions(null)).thenReturn(List.of(
                new FiscalCatalogEntry(5, "Consumidor Final", null, null, "B")));
        when(gateway.taxTypes()).thenReturn(List.of(
                new FiscalCatalogEntry(2, "Ingresos Brutos", null, null, null)));
        ArcaFiscalCatalogService service = new ArcaFiscalCatalogService(gateway);
        var voucher = new ArcaGateway.AuthorizeVoucher("idem-key-123", 1, 1, 1, 1,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "A", "99", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), BigDecimal.ZERO, new BigDecimal("121.00"), List.of(
                    new ArcaGateway.VoucherLine("repuesto", BigDecimal.ONE,
                            new BigDecimal("100.00"), new BigDecimal("100.00"),
                            new BigDecimal("21.00"), 5)));

        assertThrows(ResponseStatusException.class, () -> service.validate(voucher));
    }

    @Test
    void readsGroupedClassesAndUsesOnlyKnownFallbackCombinationsForMissingEntries() {
        var gateway = mock(ArcaGateway.class);
        when(gateway.vatRates()).thenReturn(List.of(new FiscalCatalogEntry(5, "21%", null, null, null)));
        when(gateway.taxTypes()).thenReturn(List.of(new FiscalCatalogEntry(2, "IIBB", null, null, null)));
        when(gateway.receiverVatConditions(null)).thenReturn(List.of(
                new FiscalCatalogEntry(5, "Consumidor Final", null, null, "B / C / 49")));
        var service = new ArcaFiscalCatalogService(gateway);
        var voucher = new ArcaGateway.AuthorizeVoucher("sale-123", 1, 1, 11, 1, LocalDate.now(), "PES",
                BigDecimal.ONE, "C", "5", "99", "0", BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.TEN, List.of());
        service.validate(voucher);
        assertEquals(List.of(1, 6), service.receiverVatConditions("A").stream().map(FiscalCatalogEntry::id).toList());
        assertEquals(List.of(5, 4), service.receiverVatConditions("B").stream().map(FiscalCatalogEntry::id).toList());
        verify(gateway).receiverVatConditions(null);

        when(gateway.receiverVatConditions(null)).thenThrow(new ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY));
        var offline = new ArcaFiscalCatalogService(gateway);
        offline.validate(voucher);
        assertEquals(4, offline.receiverVatConditions("C").size());
    }
}
