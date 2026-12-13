package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;

/**
 * Safety net for missed webhooks and uncertain provider responses.
 * Every create/cancel retry reuses the idempotency key persisted before the first call.
 */
@Component
public class PointOrderReconciliationWorker {
    private static final int BATCH_SIZE = 25;

    private final JdbcTemplate jdbc;
    private final IntegrationProperties.MercadoPago properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MercadoPagoInstallation installation;

    private IntegrationProperties.MercadoPago settings() {
        return installation == null ? properties : installation.resolve(properties);
    }
    private final PointOrderGateway gateway;
    private final PointPaymentSettlementService settlement;

    public PointOrderReconciliationWorker(JdbcTemplate jdbc, IntegrationProperties integrationProperties,
            PointOrderGateway gateway, PointPaymentSettlementService settlement) {
        this.jdbc = jdbc;
        this.properties = integrationProperties.mercadoPago();
        this.gateway = gateway;
        this.settlement = settlement;
    }

    @Scheduled(fixedDelayString = "${integrations.mercado-pago.reconciliation-delay-ms:30000}",
            initialDelayString = "${integrations.mercado-pago.reconciliation-initial-delay-ms:30000}")
    public void reconcile() {
        if (settings() == null || !settings().enabled()
                || !"sandbox".equalsIgnoreCase(settings().environment())
                || settings().accountReference() == null || settings().accountReference().isBlank()) {
            return;
        }
        List<PendingOrder> pending = jdbc.query("""
                SELECT op.id, op.estado, op.importe, op.moneda, op.referencia_interna,
                       op.clave_idempotencia, terminal.terminal_id_externo,
                       terminal.orden_externa_id, terminal.cancel_idempotency_key
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.terminal_operaciones terminal
                    ON terminal.id = op.terminal_operacion_id
                 WHERE op.proveedor = 'MERCADO_PAGO' AND op.ambiente = 'prueba'
                   AND op.cuenta_proveedor_ref = ?
                   AND op.estado IN ('PENDIENTE_CONFIRMACION','RESULTADO_INCIERTO')
                 ORDER BY op.iniciado_en
                 LIMIT ?
                """, (rs, row) -> new PendingOrder(
                rs.getObject("id", UUID.class), rs.getString("estado"),
                rs.getBigDecimal("importe"), rs.getString("moneda").trim(),
                rs.getString("referencia_interna"), rs.getString("clave_idempotencia"),
                rs.getString("terminal_id_externo"), rs.getString("orden_externa_id"),
                rs.getString("cancel_idempotency_key")),
                settings().accountReference(), BATCH_SIZE);

        for (PendingOrder item : pending) {
            try {
                PointOrderGateway.PointOrder order = item.providerOrderId() == null
                        ? recreateWithSameKey(item) : gateway.get(item.providerOrderId());
                if (order == null || order.id() == null
                        || !item.externalReference().equals(order.externalReference())
                        || order.amount() == null || order.amount().compareTo(item.amount()) != 0
                        || !item.currency().equalsIgnoreCase(order.currency())
                        || !item.terminalId().equals(order.terminalId())) {
                    throw new IllegalStateException("La orden consultada no coincide con la operación local");
                }
                if (item.providerOrderId() == null) attachOrder(item.operationId(), order);
                reconcileFinalState(item, order);
            } catch (RestClientResponseException failure) {
                int statusCode = failure.getStatusCode().value();
                if (item.providerOrderId() == null
                        && java.util.Set.of(400, 401, 403, 404, 422).contains(statusCode)) {
                    settlement.rejectUncreatedOperation(item.operationId(),
                            settings().accountReference(), statusCode);
                } else {
                    markUncertain(item.operationId());
                }
            } catch (RuntimeException failure) {
                markUncertain(item.operationId());
            }
        }
    }

    private PointOrderGateway.PointOrder recreateWithSameKey(PendingOrder item) {
        return gateway.create(new PointOrderGateway.CreatePointOrder(item.operationId(),
                item.terminalId(), item.amount(), item.currency(), item.externalReference(),
                item.providerIdempotencyKey()));
    }

    private void reconcileFinalState(PendingOrder item, PointOrderGateway.PointOrder order) {
        if ("processed".equalsIgnoreCase(order.status())
                && "accredited".equalsIgnoreCase(order.statusDetail())) {
            settlement.confirm(item.operationId(), settings().accountReference(), order);
            return;
        }
        if (settlement.resolveFinalNonPayment(item.operationId(), settings().accountReference(), order)) return;

        String status = order.status() == null ? "" : order.status().toLowerCase(java.util.Locale.ROOT);
        if (item.cancelIdempotencyKey() != null
                && ("created".equals(status) || "at_terminal".equals(status))) {
            PointOrderGateway.PointOrder cancelled = gateway.cancel(order.id(),
                    item.cancelIdempotencyKey(), "at_terminal".equals(status));
            if (cancelled != null && order.id().equals(cancelled.id())) {
                if ("processed".equalsIgnoreCase(cancelled.status())
                        && "accredited".equalsIgnoreCase(cancelled.statusDetail())) {
                    settlement.confirm(item.operationId(), settings().accountReference(), cancelled);
                } else {
                    settlement.resolveFinalNonPayment(item.operationId(), settings().accountReference(), cancelled);
                }
                saveCancelResponse(item.operationId(), cancelled);
            }
        }
    }

    private void attachOrder(UUID operationId, PointOrderGateway.PointOrder order) {
        jdbc.update("""
                UPDATE dimension_tech.terminal_operaciones
                   SET orden_externa_id = ?, estado = 'PENDIENTE_CONFIRMACION',
                       response_saneada = jsonb_build_object('id', ?, 'status', ?, 'statusDetail', ?),
                       actualizado_en = now()
                 WHERE id = (SELECT terminal_operacion_id FROM dimension_tech.operaciones_pago WHERE id = ?)
                """, order.id(), order.id(), order.status(), order.statusDetail(), operationId);
        jdbc.update("""
                UPDATE dimension_tech.operaciones_pago
                   SET id_externo = ?, estado = 'PENDIENTE_CONFIRMACION', actualizado_en = now()
                 WHERE id = ?
                """, order.id(), operationId);
    }

    private void saveCancelResponse(UUID operationId, PointOrderGateway.PointOrder order) {
        jdbc.update("""
                UPDATE dimension_tech.terminal_operaciones
                   SET cancel_response_saneada = jsonb_build_object('id', ?, 'status', ?, 'statusDetail', ?),
                       actualizado_en = now()
                 WHERE id = (SELECT terminal_operacion_id FROM dimension_tech.operaciones_pago WHERE id = ?)
                """, order.id(), order.status(), order.statusDetail(), operationId);
    }

    private void markUncertain(UUID operationId) {
        jdbc.update("""
                UPDATE dimension_tech.operaciones_pago
                   SET estado = 'RESULTADO_INCIERTO', actualizado_en = now()
                 WHERE id = ? AND estado = 'PENDIENTE_CONFIRMACION'
                """, operationId);
    }

    private record PendingOrder(UUID operationId, String state, java.math.BigDecimal amount,
            String currency, String externalReference, String providerIdempotencyKey,
            String terminalId, String providerOrderId, String cancelIdempotencyKey) {}
}