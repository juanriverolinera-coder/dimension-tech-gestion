package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.time.Duration;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Reconciles signed Point notifications against the provider API and posts
 * only fully matched, accredited payments to the internal ledgers.
 */
@Component
public class MercadoPagoWebhookWorker {
    private static final int BATCH_SIZE = 20;
    private static final Duration CLAIM_LEASE = Duration.ofMinutes(2);
    private static final String SAFE_FAILURE = "No se pudo consultar o verificar la orden en Mercado Pago";

    private final IntegrationProperties.MercadoPago properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MercadoPagoInstallation installation;

    private IntegrationProperties.MercadoPago settings() {
        return installation == null ? properties : installation.resolve(properties);
    }
    private final MercadoPagoWebhookInbox inbox;
    private final PointOrderGateway pointOrders;
    private final PointPaymentSettlementService settlement;
    private final String workerId = UUID.randomUUID().toString();

    public MercadoPagoWebhookWorker(IntegrationProperties properties,
            MercadoPagoWebhookInbox inbox, PointOrderGateway pointOrders,
            PointPaymentSettlementService settlement) {
        this.properties = properties.mercadoPago();
        this.inbox = inbox;
        this.pointOrders = pointOrders;
        this.settlement = settlement;
    }

    @Scheduled(fixedDelayString = "${integrations.mercado-pago.webhook-worker-delay-ms:5000}",
            initialDelayString = "${integrations.mercado-pago.webhook-worker-initial-delay-ms:5000}")
    public void processPendingEvents() {
        if (settings() == null || !settings().enabled()
                || !"sandbox".equalsIgnoreCase(settings().environment())) {
            return;
        }

        for (MercadoPagoWebhookInbox.WebhookEvent event :
                inbox.claimBatch(workerId, BATCH_SIZE, CLAIM_LEASE)) {
            try {
                if (event.resourceId() == null || event.resourceId().isBlank()
                        || settings().accountReference() == null
                        || settings().accountReference().isBlank()) {
                    throw new IllegalStateException("La notificación no tiene orden o cuenta asociada");
                }
                PointOrderGateway.PointOrder current = pointOrders.get(event.resourceId());
                if (current == null || current.id() == null
                        || !event.resourceId().equals(current.id())) {
                    throw new IllegalStateException("La orden consultada no coincide con el evento");
                }

                UUID operationId = settlement.findOperationId(
                        settings().accountReference(), event.resourceId());
                if (!inbox.associatePaymentOperation(event.id(), workerId, operationId)) {
                    throw new IllegalStateException("El evento dejó de pertenecer a este trabajador");
                }
                if ("processed".equalsIgnoreCase(current.status())
                        && "accredited".equalsIgnoreCase(current.statusDetail())) {
                    settlement.confirm(operationId, settings().accountReference(), current);
                } else if (!settlement.resolveFinalNonPayment(
                        operationId, settings().accountReference(), current)) {
                    throw new IllegalStateException("La orden Point todavía no tiene un resultado final");
                }
                inbox.markProcessed(event.id(), workerId);
            } catch (RuntimeException failure) {
                inbox.scheduleRetry(event, workerId, SAFE_FAILURE);
            }
        }
    }
}
