package ar.com.dimensiontech.gestion.suppliers;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SupplierPaymentConfirmationReplayTest {
    private final UUID operation = UUID.randomUUID();
    private final UUID account = UUID.randomUUID();

    @Test
    void exactRetryOfConfirmedPaymentIsRecognized() {
        assertTrue(SupplierService.matchesConfirmationReplay(
                operation, operation, "PAGO_PROVEEDOR", account, account,
                "TRANSFER-123", "TRANSFER-123", new BigDecimal("1250.00"),
                new BigDecimal("1250.00"), "ARS", "ARS"));
    }

    @Test
    void differentOperationCannotBeTreatedAsReplay() {
        assertFalse(matches(UUID.randomUUID(), account, "TRANSFER-123",
                new BigDecimal("1250.00"), "ARS"));
    }

    @Test
    void differentAccountCannotBeTreatedAsReplay() {
        assertFalse(matches(operation, UUID.randomUUID(), "TRANSFER-123",
                new BigDecimal("1250.00"), "ARS"));
    }

    @Test
    void differentExternalReferenceCannotBeTreatedAsReplay() {
        assertFalse(matches(operation, account, "TRANSFER-999",
                new BigDecimal("1250.00"), "ARS"));
    }

    @Test
    void differentAmountCannotBeTreatedAsReplay() {
        assertFalse(matches(operation, account, "TRANSFER-123",
                new BigDecimal("1250.01"), "ARS"));
    }

    @Test
    void differentCurrencyOrOperationTypeCannotBeTreatedAsReplay() {
        assertFalse(matches(operation, account, "TRANSFER-123",
                new BigDecimal("1250.00"), "USD", "PAGO_PROVEEDOR"));
        assertFalse(matches(operation, account, "TRANSFER-123",
                new BigDecimal("1250.00"), "ARS", "TRANSFERENCIA"));
    }

    private boolean matches(UUID existingOperation, UUID existingAccount, String reference,
                             BigDecimal amount, String currency) {
        return matches(existingOperation, existingAccount, reference, amount, currency, "PAGO_PROVEEDOR");
    }

    private boolean matches(UUID existingOperation, UUID existingAccount, String reference,
                            BigDecimal amount, String currency, String type) {
        return SupplierService.matchesConfirmationReplay(operation, existingOperation, type,
                account, existingAccount, "TRANSFER-123", reference,
                new BigDecimal("1250.00"), amount, "ARS", currency);
    }
}
