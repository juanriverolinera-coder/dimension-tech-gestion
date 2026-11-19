BEGIN;

ALTER TABLE dimension_tech.comprobantes_fiscales
    ADD COLUMN IF NOT EXISTS clave_idempotencia VARCHAR(128),
    ADD COLUMN IF NOT EXISTS hash_solicitud CHAR(64),
    ADD COLUMN IF NOT EXISTS ultimo_estado_arca VARCHAR(24),
    ADD COLUMN IF NOT EXISTS sincronizado_arca_en TIMESTAMPTZ;

CREATE UNIQUE INDEX IF NOT EXISTS uq_comprobante_fiscal_idempotencia
    ON dimension_tech.comprobantes_fiscales (configuracion_fiscal_id, clave_idempotencia)
    WHERE clave_idempotencia IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_comprobante_fiscal_numero
    ON dimension_tech.comprobantes_fiscales
       (configuracion_fiscal_id, punto_venta_fiscal_id, tipo_comprobante, numero_comprobante)
    WHERE numero_comprobante IS NOT NULL;

ALTER TABLE dimension_tech.solicitudes_fiscales
    ADD COLUMN IF NOT EXISTS clave_idempotencia VARCHAR(128),
    ADD COLUMN IF NOT EXISTS hash_solicitud CHAR(64),
    ADD COLUMN IF NOT EXISTS correlacion_id UUID,
    ADD COLUMN IF NOT EXISTS resultado_consulta VARCHAR(24);

CREATE UNIQUE INDEX IF NOT EXISTS uq_solicitud_fiscal_intento
    ON dimension_tech.solicitudes_fiscales (comprobante_fiscal_id, numero_intento);

CREATE TABLE IF NOT EXISTS dimension_tech.secuencias_fiscales (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    configuracion_fiscal_id UUID NOT NULL
        REFERENCES dimension_tech.configuracion_fiscal(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    punto_venta_fiscal_id UUID NOT NULL
        REFERENCES dimension_tech.puntos_venta_fiscales(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    tipo_comprobante VARCHAR(8) NOT NULL,
    ultimo_numero_reservado BIGINT NOT NULL DEFAULT 0 CHECK (ultimo_numero_reservado >= 0),
    ultimo_numero_informado_arca BIGINT NOT NULL DEFAULT 0 CHECK (ultimo_numero_informado_arca >= 0),
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_secuencia_fiscal_contexto
        UNIQUE (configuracion_fiscal_id, punto_venta_fiscal_id, tipo_comprobante)
);

CREATE INDEX IF NOT EXISTS ix_solicitudes_fiscales_estado
    ON dimension_tech.solicitudes_fiscales (estado, iniciada_en);

CREATE INDEX IF NOT EXISTS ix_comprobantes_fiscales_estado_pendiente
    ON dimension_tech.comprobantes_fiscales (estado, creado_en)
    WHERE estado IN ('PENDIENTE', 'ENVIANDO', 'INCIERTA');

COMMIT;
