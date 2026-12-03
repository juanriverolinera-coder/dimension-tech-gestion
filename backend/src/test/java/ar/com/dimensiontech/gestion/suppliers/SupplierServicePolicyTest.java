package ar.com.dimensiontech.gestion.suppliers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.inventory.InventoryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class SupplierServicePolicyTest {
    private final SupplierService service = new SupplierService(mock(JdbcTemplate.class), mock(AuthService.class), mock(InventoryService.class));
    private final AuthService.SessionUser actor =
            new AuthService.SessionUser(UUID.randomUUID(), UUID.randomUUID(), "test@example.invalid", false);

    @Test
    void supplierMustReferenceExactlyOneLegalPersonOrOrganization() {
        assertThrows(ResponseStatusException.class, () -> service.create(actor,
                new SupplierService.CreateSupplier(null, null, "SUP-01", null, null, null, null)));
        assertThrows(ResponseStatusException.class, () -> service.create(actor,
                new SupplierService.CreateSupplier(UUID.randomUUID(), UUID.randomUUID(),
                        "SUP-02", null, null, null, null)));
    }

    @Test
    void invoiceTotalMustEqualNetPlusTax() {
        assertThrows(ResponseStatusException.class, () -> service.createInvoice(actor, UUID.randomUUID(),
                new SupplierService.CreateInvoice(null, null, "FACTURA", 1, "0001",
                        LocalDate.now(), LocalDate.now().plusDays(30), "ARS",
                        new BigDecimal("100.00"), new BigDecimal("21.00"),
                        new BigDecimal("125.00"), null, "inv-policy-1")));
    }

    @Test
    void invoiceDueDateCannotPrecedeIssueDate() {
        assertThrows(ResponseStatusException.class, () -> service.createInvoice(actor, UUID.randomUUID(),
                new SupplierService.CreateInvoice(null, null, "FACTURA", 1, "0002",
                        LocalDate.now(), LocalDate.now().minusDays(1), "ARS",
                        new BigDecimal("100.00"), new BigDecimal("0.00"),
                        new BigDecimal("100.00"), null, "inv-policy-2")));
    }

    @Test
    void paymentAmountMustBePositive() {
        assertThrows(ResponseStatusException.class, () -> service.requestPayment(actor, UUID.randomUUID(),
                new SupplierService.CreatePayment(new BigDecimal("0.00"), "ARS", LocalDate.now(), null, "pay-policy-1")));
    }

    @Test
    void remainingPayableSubtractsPaymentsAndValidatedCreditsWithoutGoingNegative() {
        assertEquals(new BigDecimal("50.00"), SupplierService.remainingPayable(
                new BigDecimal("100.00"), new BigDecimal("20.00"), new BigDecimal("30.00")));
        assertEquals(0, SupplierService.remainingPayable(
                new BigDecimal("100.00"), new BigDecimal("70.00"), new BigDecimal("30.00")).compareTo(BigDecimal.ZERO));
        assertEquals(0, SupplierService.remainingPayable(
                new BigDecimal("100.00"), new BigDecimal("80.00"), new BigDecimal("30.00")).compareTo(BigDecimal.ZERO));
    }

    @Test
    void paymentAllocationRequiresPositiveAmountAndIdempotencyKey() {
        assertThrows(ResponseStatusException.class, () -> service.applyPayment(actor, UUID.randomUUID(),
                UUID.randomUUID(), new SupplierService.ApplyPayment(new BigDecimal("-1.00"), "alloc-1")));
        assertThrows(ResponseStatusException.class, () -> service.applyPayment(actor, UUID.randomUUID(),
                UUID.randomUUID(), new SupplierService.ApplyPayment(new BigDecimal("10.00"), " ")));
    }
}
