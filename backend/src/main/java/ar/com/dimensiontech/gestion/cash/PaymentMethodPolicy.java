package ar.com.dimensiontech.gestion.cash;

import java.util.Locale;

public final class PaymentMethodPolicy {
    private PaymentMethodPolicy() {}

    public static boolean requiresExternalConfirmation(String provider, String code,
                                                        boolean configuredConfirmation) {
        String identity = ((provider == null ? "" : provider) + " " + (code == null ? "" : code))
                .toUpperCase(Locale.ROOT);
        return configuredConfirmation || identity.contains("MERCADO_PAGO")
                || identity.contains("MERCADOPAGO") || identity.contains("POINT");
    }
}
