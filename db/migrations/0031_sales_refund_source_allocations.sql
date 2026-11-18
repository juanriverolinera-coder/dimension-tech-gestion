-- Registra qué cobros/saldos originales financiaron cada devolución, incluso cuando
-- el destino elegido fue saldo a favor. Evita volver a reintegrar la misma porción.
BEGIN;
CREATE TABLE dimension_tech.ventas_devoluciones_origenes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    devolucion_id UUID NOT NULL REFERENCES dimension_tech.ventas_devoluciones(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    tipo_origen VARCHAR(16) NOT NULL,
    operacion_pago_original_id UUID REFERENCES dimension_tech.operaciones_pago(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    compensacion_id UUID REFERENCES dimension_tech.documentos_compensaciones(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    importe NUMERIC(18,2) NOT NULL,
    moneda CHAR(3) NOT NULL,
    idempotencia VARCHAR(128) NOT NULL,
    creado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ventas_devoluciones_origen_tipo CHECK (
        (tipo_origen = 'PAGO' AND operacion_pago_original_id IS NOT NULL AND compensacion_id IS NULL)
        OR (tipo_origen = 'SALDO_FAVOR' AND compensacion_id IS NOT NULL AND operacion_pago_original_id IS NULL)
    ),
    CONSTRAINT ck_ventas_devoluciones_origen_importe CHECK (importe > 0),
    CONSTRAINT ck_ventas_devoluciones_origen_moneda CHECK (moneda ~ '^[A-Z]{3}$')
);
CREATE UNIQUE INDEX uq_ventas_devoluciones_origenes_idempotencia
    ON dimension_tech.ventas_devoluciones_origenes(idempotencia);
CREATE INDEX ix_ventas_devoluciones_origenes_pago
    ON dimension_tech.ventas_devoluciones_origenes(operacion_pago_original_id);
CREATE INDEX ix_ventas_devoluciones_origenes_compensacion
    ON dimension_tech.ventas_devoluciones_origenes(compensacion_id);
CREATE INDEX ix_ventas_devoluciones_origenes_devolucion
    ON dimension_tech.ventas_devoluciones_origenes(devolucion_id);
COMMIT;
