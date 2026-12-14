package ar.com.dimensiontech.gestion.sales;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class SaleInvoiceControllerTest {
    private final UUID saleId = UUID.randomUUID();
    private final SaleInvoiceController.ConfirmedSale sale = new SaleInvoiceController.ConfirmedSale(
            UUID.randomUUID(), new BigDecimal("121.00"), "ARS", LocalDate.of(2026, 12, 12));
    private final SaleInvoiceController.FiscalPoint point = new SaleInvoiceController.FiscalPoint(
            UUID.randomUUID(), UUID.randomUUID(), 3);

    @Test
    void invoicesAAndBKeepSaleTotalAndTranslatePesoCurrencyForWsfe() {
        var rate = SaleInvoiceController.Vat.of(5);
        for (String type : new String[]{"A", "B"}) {
            var request = new SaleInvoiceController.Invoice(type, "80", "30111222333", 1, 5);
            var voucher = SaleInvoiceController.voucher(sale, point, saleId, request, rate);
            assertEquals(type.equals("A") ? 1 : 6, voucher.voucherType());
            assertEquals("PES", voucher.currency());
            assertEquals("mostrador-" + saleId, voucher.idempotencyReference());
            assertEquals(new BigDecimal("121.00"), voucher.totalAmount());
            assertEquals(new BigDecimal("100.00"), voucher.netAmount());
            assertEquals(new BigDecimal("21.00"), voucher.taxAmount());
            assertEquals(5, voucher.lines().getFirst().ivaRateId());
        }
    }

    @Test
    void invoiceCHasNoVatBreakdownAndInvoiceARequiresCuit() {
        var c = new SaleInvoiceController.Invoice("C", "99", "0", 5, null);
        var voucher = SaleInvoiceController.voucher(sale, point, saleId, c, null);
        assertEquals(11, voucher.voucherType());
        assertEquals("5", voucher.receiverTaxCondition());
        assertEquals("99", voucher.receiverDocumentType());
        assertEquals("0", voucher.receiverDocumentNumber());
        assertEquals(sale.total(), voucher.netAmount());
        assertTrue(voucher.lines().isEmpty());
        assertEquals(0, voucher.taxAmount().signum());

        var invalid = new SaleInvoiceController.Invoice("A", "99", "0", 5, 5);
        assertEquals(400, assertThrows(ResponseStatusException.class,
                () -> SaleInvoiceController.voucher(sale, point, saleId, invalid, SaleInvoiceController.Vat.of(5)))
                .getStatusCode().value());
    }

    @Test
    void requiresIdentificationAtTheInclusiveLimitAndAcceptsDniOrCuit() {
        var anonymous = new SaleInvoiceController.Invoice("C", "99", "0", 5, null);
        for (String amount : new String[]{"10000000.00", "10000000.01"}) {
            var large = new SaleInvoiceController.ConfirmedSale(sale.branch(), new BigDecimal(amount), "ARS", sale.date());
            assertThrows(ResponseStatusException.class, () -> SaleInvoiceController.voucher(large, point, saleId, anonymous, null));
            for (String document : new String[]{"32456789", "20324567891"}) {
                var identified = new SaleInvoiceController.Invoice("C", document.length() == 8 ? "96" : "80", document, 5, null);
                assertEquals(document, SaleInvoiceController.voucher(large, point, saleId, identified, null).receiverDocumentNumber());
            }
        }
        var below = new SaleInvoiceController.ConfirmedSale(sale.branch(), new BigDecimal("9999999.99"), "ARS", sale.date());
        assertEquals("99", SaleInvoiceController.voucher(below, point, saleId, anonymous, null).receiverDocumentType());
    }
}
