-- Extiende el inbox de notificaciones para recepción durable, reintentos y trazabilidad.
-- El payload almacenado debe estar saneado; nunca guardar headers de autorización ni secretos.
BEGIN;

ALTER TABLE dimension_tech.webhook_eventos
    ADD COLUMN request_id VARCHAR(128),
    ADD COLUMN payload_hash CHAR(64),
    ADD COLUMN firma_validada_en TIMESTAMPTZ,
    ADD COLUMN ultimo_intento_en TIMESTAMPTZ,
    ADD COLUMN proximo_intento_en TIMESTAMPTZ,
    ADD COLUMN bloqueado_hasta TIMESTAMPTZ,
    ADD COLUMN worker_id VARCHAR(100),
    ADD COLUMN operacion_pago_id UUID
        REFERENCES dimension_tech.operaciones_pago(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    ADD COLUMN correlacion_id UUID,
    ADD COLUMN actualizado_en TIMESTAMPTZ NOT NULL DEFAULT now();

ALTER TABLE dimension_tech.webhook_eventos
    ADD CONSTRAINT ck_webhook_eventos_intentos_no_negativos CHECK (intentos >= 0),
    ADD CONSTRAINT ck_webhook_eventos_payload_hash CHECK (
        payload_hash IS NULL OR payload_hash ~ '^[a-fA-F0-9]{64}$'
    ),
    ADD CONSTRAINT ck_webhook_eventos_request_id_no_vacio CHECK (
        request_id IS NULL OR length(trim(request_id)) > 0
    ),
    ADD CONSTRAINT ck_webhook_eventos_worker_no_vacio CHECK (
        worker_id IS NULL OR length(trim(worker_id)) > 0
    );

CREATE INDEX ix_webhook_eventos_reintento
    ON dimension_tech.webhook_eventos (estado_procesamiento, proximo_intento_en, recibido_en)
    WHERE procesado_en IS NULL;

CREATE INDEX ix_webhook_eventos_bloqueo
    ON dimension_tech.webhook_eventos (bloqueado_hasta)
    WHERE procesado_en IS NULL AND bloqueado_hasta IS NOT NULL;

CREATE INDEX ix_webhook_eventos_operacion_pago
    ON dimension_tech.webhook_eventos (operacion_pago_id)
    WHERE operacion_pago_id IS NOT NULL;

CREATE INDEX ix_webhook_eventos_correlacion
    ON dimension_tech.webhook_eventos (correlacion_id)
    WHERE correlacion_id IS NOT NULL;

CREATE INDEX ix_webhook_eventos_request_id
    ON dimension_tech.webhook_eventos (proveedor, request_id)
    WHERE request_id IS NOT NULL;

COMMIT;
