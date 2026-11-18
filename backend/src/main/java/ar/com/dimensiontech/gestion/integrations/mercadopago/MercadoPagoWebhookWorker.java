package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.time.Duration;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reconciles signed Point notifications against Mercado Pago's API.
 * It deliberately does not create payment, cash or treasury movements.
 */
@Component
public class MercadoPagoWebhookWorker {
    private static final int BATCH_SIZE = 20;
    private static final Duration CLAIM_LEASE = Duration.ofMinutes(2);
    private static final String SAFE_FAILURE = "No se pudo consultar o verificar la orden en Mercado Pago";

    private final IntegrationProperties.MercadoPago properties;
    private final MercadoPagoWebhookInbox inbox;
    private final PointOrderGateway pointOrders;
    private final String workerId = UUID.randomUUID().toString();

    public MercadoPagoWebhookWorker(IntegrationProperties properties,
            MercadoPagoWebhookInbox inbox, PointOrderGateway pointOrders) {
        this.properties = properties.mercadoPago();
        this.inbox = inbox;
        this.pointOrders = pointOrders;
    }

    @Scheduled(fixedDelayString = "${integrations.mercado-pago.webhook-worker-delay-ms:5000}")
    public void processPendingEvents() {
        if (properties == null || !properties.enabled()
                || !"sandbox".equalsIgnoreCase(properties.environment())) {
            return;
        }

        for (MercadoPagoWebhookInbox.WebhookEvent event :
                inbox.claimBatch(workerId, BATCH_SIZE, CLAIM_LEASE)) {
            try {
                if (event.resourceId() == null || event.resourceId().isBlank()) {
                    throw new IllegalStateException("La notificación no identifica una orden");
                }
                PointOrderGateway.PointOrder current = pointOrders.get(event.resourceId());
                if (current == null || current.id() == null
                        || !event.resourceId().equals(current.id())) {
                    throw new IllegalStateException("La orden consultada no coincide con el evento");
                }

                // The provider's current order is now checked. Payment and treasury posting
                // are intentionally deferred to the next integration step.
                inbox.markProcessed(event.id(), workerId);
            } catch (RuntimeException failure) {
                inbox.scheduleRetry(event, workerId, SAFE_FAILURE);
            }
        }
    }
}
