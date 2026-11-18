package ar.com.dimensiontech.gestion.integrations.mercadopago;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class MercadoPagoWebhookInbox {
    private final JdbcTemplate jdbc;

    public MercadoPagoWebhookInbox(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public boolean registerVerifiedEvent(String accountReference, String requestId,
            String eventId, String eventType, String payloadHash, String sanitizedPayload) {
        String sql = """
                INSERT INTO dimension_tech.webhook_eventos
                    (proveedor, cuenta_proveedor_ref, id_evento_externo, tipo_evento,
                     recurso_externo_id, firma_valida, recibido_en, estado_procesamiento,
                     intentos, payload_saneado, request_id, payload_hash,
                     firma_validada_en, actualizado_en)
                VALUES ('MERCADO_PAGO', ?, ?, ?, ?, TRUE, now(), 'recibido',
                        0, ?::jsonb, ?, ?, now(), now())
                ON CONFLICT DO NOTHING
                """;
        return jdbc.update(sql, accountReference, eventId, eventType, eventId,
                sanitizedPayload, requestId, payloadHash) == 1;
    }

    @Transactional
    public List<WebhookEvent> claimBatch(String workerId, int batchSize, Duration lease) {
        String sql = """
                WITH candidatos AS (
                    SELECT id
                    FROM dimension_tech.webhook_eventos
                    WHERE proveedor = 'MERCADO_PAGO'
                      AND firma_valida = TRUE
                      AND procesado_en IS NULL
                      AND (
                          estado_procesamiento IN ('recibido', 'reintento')
                          OR (estado_procesamiento = 'procesando'
                              AND bloqueado_hasta IS NOT NULL
                              AND bloqueado_hasta <= now())
                      )
                      AND (proximo_intento_en IS NULL OR proximo_intento_en <= now())
                      AND (bloqueado_hasta IS NULL OR bloqueado_hasta <= now())
                    ORDER BY COALESCE(proximo_intento_en, recibido_en), recibido_en
                    LIMIT ?
                    FOR UPDATE SKIP LOCKED
                )
                UPDATE dimension_tech.webhook_eventos evento
                   SET estado_procesamiento = 'procesando',
                       intentos = evento.intentos + 1,
                       ultimo_intento_en = now(),
                       proximo_intento_en = NULL,
                       bloqueado_hasta = now() + (? * interval '1 second'),
                       worker_id = ?,
                       actualizado_en = now()
                  FROM candidatos
                 WHERE evento.id = candidatos.id
                RETURNING evento.id, evento.recurso_externo_id, evento.intentos
                """;
        return jdbc.query(sql, (rs, row) -> new WebhookEvent(
                rs.getObject("id", UUID.class),
                rs.getString("recurso_externo_id"),
                rs.getInt("intentos")),
                batchSize, lease.toSeconds(), workerId);
    }

    @Transactional
    public boolean associatePaymentOperation(UUID eventId, String workerId, UUID operationId) {
        return jdbc.update("""
                UPDATE dimension_tech.webhook_eventos
                   SET operacion_pago_id = ?, actualizado_en = now()
                 WHERE id = ? AND estado_procesamiento = 'procesando'
                   AND worker_id = ? AND procesado_en IS NULL
                """, operationId, eventId, workerId) == 1;
    }

    @Transactional
    public boolean markProcessed(UUID eventId, String workerId) {
        return jdbc.update("""
                UPDATE dimension_tech.webhook_eventos
                   SET estado_procesamiento = 'procesado',
                       procesado_en = now(),
                       bloqueado_hasta = NULL,
                       worker_id = NULL,
                       error_saneado = NULL,
                       actualizado_en = now()
                 WHERE id = ? AND estado_procesamiento = 'procesando'
                   AND worker_id = ? AND procesado_en IS NULL
                """, eventId, workerId) == 1;
    }

    @Transactional
    public boolean scheduleRetry(WebhookEvent event, String workerId, String safeError) {
        boolean exhausted = event.attempts() >= RetryPolicy.MAX_ATTEMPTS;
        long delaySeconds = RetryPolicy.delaySeconds(event.attempts());
        return jdbc.update("""
                UPDATE dimension_tech.webhook_eventos
                   SET estado_procesamiento = ?,
                       proximo_intento_en = CASE WHEN ? THEN NULL
                           ELSE now() + (? * interval '1 second') END,
                       bloqueado_hasta = NULL,
                       worker_id = NULL,
                       error_saneado = ?,
                       actualizado_en = now()
                 WHERE id = ? AND estado_procesamiento = 'procesando'
                   AND worker_id = ? AND procesado_en IS NULL
                """, exhausted ? "fallido" : "reintento", exhausted, delaySeconds,
                safeError, event.id(), workerId) == 1;
    }

    public record WebhookEvent(UUID id, String resourceId, int attempts) {}

    static final class RetryPolicy {
        static final int MAX_ATTEMPTS = 10;
        private static final long INITIAL_DELAY_SECONDS = 5;
        private static final long MAX_DELAY_SECONDS = 900;

        private RetryPolicy() {}

        static long delaySeconds(int attempt) {
            int exponent = Math.max(0, Math.min(attempt - 1, 20));
            return Math.min(MAX_DELAY_SECONDS, INITIAL_DELAY_SECONDS * (1L << exponent));
        }
    }
}
