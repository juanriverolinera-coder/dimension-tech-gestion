-- Compensaciones de saldo a favor y trazabilidad de cambios de producto.
BEGIN;

CREATE TABLE dimension_tech.documentos_compensaciones (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    documento_credito_id UUID NOT NULL REFERENCES dimension_tech.documentos_cuenta_corriente(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    documento_deuda_id UUID NOT NULL REFERENCES dimension_tech.documentos_cuenta_corriente(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    importe NUMERIC(18,2) NOT NULL,
    moneda CHAR(3) NOT NULL,
    referencia_tipo VARCHAR(24) NOT NULL,
    referencia_id UUID NOT NULL,
    idempotencia VARCHAR(128) NOT NULL,
    aplicado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    aplicado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_documentos_compensaciones_importe CHECK (importe > 0),
    CONSTRAINT ck_documentos_compensaciones_moneda CHECK (moneda ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_documentos_compensaciones_documentos CHECK (documento_credito_id <> documento_deuda_id)
);
CREATE UNIQUE INDEX uq_documentos_compensaciones_idempotencia
    ON dimension_tech.documentos_compensaciones(idempotencia);
CREATE INDEX ix_documentos_compensaciones_credito
    ON dimension_tech.documentos_compensaciones(documento_credito_id);
CREATE INDEX ix_documentos_compensaciones_deuda
    ON dimension_tech.documentos_compensaciones(documento_deuda_id);

CREATE TABLE dimension_tech.ventas_cambios (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    numero_cambio VARCHAR(24) NOT NULL UNIQUE,
    venta_original_id UUID NOT NULL REFERENCES dimension_tech.ventas(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    devolucion_id UUID NOT NULL REFERENCES dimension_tech.ventas_devoluciones(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    venta_reemplazo_id UUID NOT NULL REFERENCES dimension_tech.ventas(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    documento_credito_id UUID NOT NULL REFERENCES dimension_tech.documentos_cuenta_corriente(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    documento_deuda_reemplazo_id UUID NOT NULL REFERENCES dimension_tech.documentos_cuenta_corriente(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    importe_articulos_devuelto NUMERIC(18,2) NOT NULL,
    importe_reemplazo NUMERIC(18,2) NOT NULL,
    importe_credito_aplicado NUMERIC(18,2) NOT NULL,
    diferencia_cobrada NUMERIC(18,2) NOT NULL,
    saldo_favor_restante NUMERIC(18,2) NOT NULL,
    estado VARCHAR(20) NOT NULL,
    motivo TEXT NOT NULL,
    idempotencia VARCHAR(128) NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    creado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_ventas_cambios_importes CHECK (
        importe_articulos_devuelto > 0 AND importe_reemplazo > 0
        AND importe_credito_aplicado >= 0 AND diferencia_cobrada >= 0 AND saldo_favor_restante >= 0
    ),
    CONSTRAINT ck_ventas_cambios_balance CHECK (
        importe_articulos_devuelto = importe_credito_aplicado + saldo_favor_restante
        AND importe_reemplazo = importe_credito_aplicado + diferencia_cobrada
    )
);
CREATE UNIQUE INDEX uq_ventas_cambios_idempotencia ON dimension_tech.ventas_cambios(idempotencia);
CREATE INDEX ix_ventas_cambios_venta_original ON dimension_tech.ventas_cambios(venta_original_id);
CREATE INDEX ix_ventas_cambios_venta_reemplazo ON dimension_tech.ventas_cambios(venta_reemplazo_id);

CREATE TABLE dimension_tech.ventas_cambios_detalles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    cambio_id UUID NOT NULL REFERENCES dimension_tech.ventas_cambios(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    tipo_linea VARCHAR(12) NOT NULL,
    devolucion_detalle_id UUID REFERENCES dimension_tech.ventas_devoluciones_detalles(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    venta_reemplazo_detalle_id UUID REFERENCES dimension_tech.ventas_detalles(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    cantidad NUMERIC(18,4) NOT NULL,
    valor NUMERIC(18,2) NOT NULL,
    CONSTRAINT ck_ventas_cambios_detalles_tipo CHECK (
        (tipo_linea = 'DEVUELTO' AND devolucion_detalle_id IS NOT NULL AND venta_reemplazo_detalle_id IS NULL)
        OR (tipo_linea = 'ENTREGADO' AND devolucion_detalle_id IS NULL AND venta_reemplazo_detalle_id IS NOT NULL)
    ),
    CONSTRAINT ck_ventas_cambios_detalles_cantidad CHECK (cantidad > 0),
    CONSTRAINT ck_ventas_cambios_detalles_valor CHECK (valor > 0)
);
CREATE INDEX ix_ventas_cambios_detalles_cambio ON dimension_tech.ventas_cambios_detalles(cambio_id);

COMMIT;
