BEGIN;

-- One durable reconciliation coordinator per fiscal voucher. A lease prevents
-- parallel workers/processes from consulting and finalizing the same voucher.
CREATE TABLE IF NOT EXISTS dimension_tech.arca_recuperaciones (
    comprobante_fiscal_id UUID PRIMARY KEY
        REFERENCES dimension_tech.comprobantes_fiscales(id) ON DELETE RESTRICT,
    estado VARCHAR(24) NOT NULL DEFAULT 'PENDIENTE'
        CHECK (estado IN ('EMISION_EN_CURSO','PENDIENTE','EN_PROCESO','CONCILIADA','RECHAZADA','NO_AUTORIZADA')),
    intentos INTEGER NOT NULL DEFAULT 0 CHECK (intentos >= 0),
    ultimo_intento_en TIMESTAMPTZ,
    proximo_intento_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    lease_token UUID,
    lease_hasta TIMESTAMPTZ,
    ultimo_resultado VARCHAR(8),
    ultimo_error VARCHAR(240),
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_arca_recuperacion_lease_pair
        CHECK ((lease_token IS NULL) = (lease_hasta IS NULL))
);

CREATE INDEX IF NOT EXISTS ix_arca_recuperaciones_pendientes
    ON dimension_tech.arca_recuperaciones (proximo_intento_en, lease_hasta)
    WHERE estado IN ('PENDIENTE','EN_PROCESO');

COMMIT;
