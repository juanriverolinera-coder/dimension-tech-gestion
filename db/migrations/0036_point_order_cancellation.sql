-- Persistencia de solicitud de cancelación Point e idempotencia del proveedor.
BEGIN;

ALTER TABLE dimension_tech.terminal_operaciones
    ADD COLUMN cancel_idempotency_key VARCHAR(128),
    ADD COLUMN cancel_payload_hash CHAR(64),
    ADD COLUMN cancel_requested_en TIMESTAMPTZ,
    ADD COLUMN cancel_reason TEXT,
    ADD COLUMN cancel_response_saneada JSONB;

ALTER TABLE dimension_tech.terminal_operaciones
    ADD CONSTRAINT ck_terminal_cancel_payload_hash
    CHECK (cancel_payload_hash IS NULL OR cancel_payload_hash ~ '^[a-fA-F0-9]{64}$');

CREATE UNIQUE INDEX uq_terminal_operaciones_cancel_idempotencia
    ON dimension_tech.terminal_operaciones (integracion_terminal_id, ambiente, cancel_idempotency_key)
    WHERE cancel_idempotency_key IS NOT NULL;

COMMIT;
