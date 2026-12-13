package ar.com.dimensiontech.gestion.integrations.mercadopago;

import java.math.BigDecimal;
import java.util.UUID;

public interface PointOrderGateway {
    PointOrder create(CreatePointOrder command, Scope scope);
    PointOrder get(String providerOrderId, Scope scope);
    PointOrder cancel(String providerOrderId, String idempotencyKey, boolean allowAtTerminal, Scope scope);

    record Scope(PointEnvironment environment, String account) {
        static Scope active(ar.com.dimensiontech.gestion.integrations.IntegrationProperties.MercadoPago config) {
            if (config == null || !config.enabled() || config.accountReference() == null || config.accountReference().isBlank()) {
                return null;
            }
            var environment = PointEnvironment.from(config.environment());
            return environment == null ? null : new Scope(environment, config.accountReference());
        }
    }

    record CreatePointOrder(UUID operationId, String terminalId, BigDecimal amount,
            String currency, String externalReference, String idempotencyKey) {}

    record PointOrder(String id, String status, String statusDetail,
            String externalReference, BigDecimal amount, String currency,
            String terminalId, String rawStatus) {}
}
