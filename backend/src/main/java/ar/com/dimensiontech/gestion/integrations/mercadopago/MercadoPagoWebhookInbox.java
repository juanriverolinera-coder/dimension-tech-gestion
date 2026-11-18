package ar.com.dimensiontech.gestion.integrations.mercadopago;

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
}
