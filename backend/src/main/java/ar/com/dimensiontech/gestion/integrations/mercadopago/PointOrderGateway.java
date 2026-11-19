package ar.com.dimensiontech.gestion.integrations.mercadopago;

import java.math.BigDecimal;
import java.util.UUID;

public interface PointOrderGateway {
    PointOrder create(CreatePointOrder command);
    PointOrder get(String providerOrderId);
    PointOrder cancel(String providerOrderId, String idempotencyKey, boolean allowAtTerminal);

    record CreatePointOrder(UUID operationId, String terminalId, BigDecimal amount,
            String currency, String externalReference, String idempotencyKey) {}

    record PointOrder(String id, String status, String statusDetail,
            String externalReference, BigDecimal amount, String currency,
            String terminalId, String rawStatus) {}
}
