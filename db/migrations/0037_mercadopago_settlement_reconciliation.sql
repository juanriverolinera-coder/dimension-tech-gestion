-- Importación y conciliación idempotente de reportes de liquidación Mercado Pago.
-- Solo persiste reportes obtenidos por canal administrativo; no activa APIs ni producción.
BEGIN;

CREATE TABLE dimension_tech.mercadopago_reportes_liquidacion (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    cuenta_proveedor_ref VARCHAR(128) NOT NULL,
    ambiente VARCHAR(12) NOT NULL CHECK (ambiente = 'sandbox'),
    referencia_reporte VARCHAR(160) NOT NULL,
    nombre_archivo VARCHAR(240),
    moneda CHAR(3) NOT NULL CHECK (moneda ~ '^[A-Z]{3}$'),
    fecha_desde TIMESTAMPTZ NOT NULL,
    fecha_hasta TIMESTAMPTZ NOT NULL,
    hash_archivo CHAR(64) NOT NULL CHECK (hash_archivo ~ '^[0-9a-f]{64}$'),
    cantidad_lineas INTEGER NOT NULL CHECK (cantidad_lineas >= 0),
    cantidad_conciliadas INTEGER NOT NULL DEFAULT 0 CHECK (cantidad_conciliadas >= 0),
    cantidad_observadas INTEGER NOT NULL DEFAULT 0 CHECK (cantidad_observadas >= 0),
    estado VARCHAR(20) NOT NULL CHECK (estado IN ('IMPORTADA','CONCILIADA','CON_DIFERENCIAS')),
    creado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_mp_reporte_periodo CHECK (fecha_desde <= fecha_hasta)
);

CREATE UNIQUE INDEX uq_mp_reporte_cuenta_referencia
    ON dimension_tech.mercadopago_reportes_liquidacion(cuenta_proveedor_ref, referencia_reporte);
CREATE UNIQUE INDEX uq_mp_reporte_cuenta_hash
    ON dimension_tech.mercadopago_reportes_liquidacion(cuenta_proveedor_ref, hash_archivo);

CREATE TABLE dimension_tech.mercadopago_liquidacion_detalles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reporte_id UUID NOT NULL REFERENCES dimension_tech.mercadopago_reportes_liquidacion(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    numero_linea INTEGER NOT NULL CHECK (numero_linea > 0),
    source_id VARCHAR(100),
    order_mp VARCHAR(128),
    referencia_externa VARCHAR(255),
    tipo_registro VARCHAR(30) NOT NULL,
    descripcion VARCHAR(80) NOT NULL,
    fecha_liquidacion TIMESTAMPTZ,
    moneda CHAR(3) NOT NULL CHECK (moneda ~ '^[A-Z]{3}$'),
    importe_bruto NUMERIC(18,2) NOT NULL DEFAULT 0,
    comision_mp NUMERIC(18,2) NOT NULL DEFAULT 0,
    comision_financiacion NUMERIC(18,2) NOT NULL DEFAULT 0,
    comision_envio NUMERIC(18,2) NOT NULL DEFAULT 0,
    impuestos NUMERIC(18,2) NOT NULL DEFAULT 0,
    impuesto_telecomunicaciones NUMERIC(18,2) NOT NULL DEFAULT 0,
    neto_acreditado NUMERIC(18,2) NOT NULL DEFAULT 0,
    neto_debitado NUMERIC(18,2) NOT NULL DEFAULT 0,
    detalle_impuesto VARCHAR(50),
    operacion_pago_id UUID REFERENCES dimension_tech.operaciones_pago(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    movimiento_comision_id UUID REFERENCES dimension_tech.tesoreria_movimientos(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    movimiento_impuesto_id UUID REFERENCES dimension_tech.tesoreria_movimientos(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    movimiento_envio_id UUID REFERENCES dimension_tech.tesoreria_movimientos(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    estado_conciliacion VARCHAR(24) NOT NULL
        CHECK (estado_conciliacion IN ('CONCILIADO','SIN_VINCULO','DIFERENCIA','NO_APLICA')),
    observacion_saneada VARCHAR(240),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_mp_liquidacion_linea UNIQUE (reporte_id, numero_linea)
);

CREATE INDEX ix_mp_liquidacion_detalle_operacion
    ON dimension_tech.mercadopago_liquidacion_detalles(operacion_pago_id)
    WHERE operacion_pago_id IS NOT NULL;
CREATE INDEX ix_mp_liquidacion_detalle_estado
    ON dimension_tech.mercadopago_liquidacion_detalles(reporte_id, estado_conciliacion);

COMMIT;
