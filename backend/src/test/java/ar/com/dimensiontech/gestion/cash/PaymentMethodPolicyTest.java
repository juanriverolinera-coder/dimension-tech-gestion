package ar.com.dimensiontech.gestion.cash;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class PaymentMethodPolicyTest {
    @Test
    void externalProviderCannotBeTreatedAsManualWhenConfigurationFlagIsWrong() {
        assertTrue(PaymentMethodPolicy.requiresExternalConfirmation("MERCADO_PAGO", "POINT", false));
        assertTrue(PaymentMethodPolicy.requiresExternalConfirmation("OTRO", "MERCADOPAGO_POINT", false));
        assertTrue(PaymentMethodPolicy.requiresExternalConfirmation("OTRO", "TRANSFERENCIA", true));
    }

    @Test
    void cashAndManualTransferRemainManualWhenConfigured() {
        assertFalse(PaymentMethodPolicy.requiresExternalConfirmation("INTERNO", "EFECTIVO", false));
        assertFalse(PaymentMethodPolicy.requiresExternalConfirmation("BANCO", "TRANSFERENCIA", false));
    }
}
