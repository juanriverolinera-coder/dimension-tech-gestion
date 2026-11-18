-- Reversas de compensaciones de crédito: restauran saldo a favor cuando se reintegra
-- una venta por sus medios originales, sin duplicar créditos.
BEGIN;
CREATE TABLE dimension_tech.documentos_compensaciones_reversas (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    compensacion_id UUID NOT NULL REFERENCES dimension_tech.documentos_compensaciones(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    devolucion_id UUID NOT NULL REFERENCES dimension_tech.ventas_devoluciones(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    importe NUMERIC(18,2) NOT NULL,
    idempotencia VARCHAR(128) NOT NULL,
    aplicado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    aplicado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_documentos_compensaciones_reversas_importe CHECK (importe > 0)
);
CREATE UNIQUE INDEX uq_documentos_compensaciones_reversas_idempotencia
    ON dimension_tech.documentos_compensaciones_reversas(idempotencia);
CREATE INDEX ix_documentos_compensaciones_reversas_compensacion
    ON dimension_tech.documentos_compensaciones_reversas(compensacion_id);
CREATE INDEX ix_documentos_compensaciones_reversas_devolucion
    ON dimension_tech.documentos_compensaciones_reversas(devolucion_id);
COMMIT;
