-- Dimensión Tech — conciliación de extractos bancarios.
BEGIN;

CREATE TABLE dimension_tech.conciliaciones_bancarias (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    cuenta_tesoreria_id UUID NOT NULL
        REFERENCES dimension_tech.tesoreria_cuentas(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    fecha_desde DATE NOT NULL,
    fecha_hasta DATE NOT NULL,
    moneda CHAR(3) NOT NULL,
    saldo_inicial_extracto NUMERIC(18,2) NOT NULL,
    saldo_final_extracto NUMERIC(18,2) NOT NULL,
    saldo_final_libro NUMERIC(18,2) NOT NULL,
    diferencia NUMERIC(18,2) NOT NULL,
    referencia_extracto VARCHAR(128),
    estado VARCHAR(20) NOT NULL,
    idempotencia VARCHAR(128) NOT NULL,
    payload_hash CHAR(64) NOT NULL,
    creado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    cerrado_por UUID REFERENCES dimension_tech.usuarios(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    cerrado_en TIMESTAMPTZ,
    observaciones TEXT,
    CONSTRAINT ck_conciliacion_periodo CHECK (fecha_desde <= fecha_hasta),
    CONSTRAINT ck_conciliacion_moneda CHECK (moneda ~ '^[A-Z]{3}$')
);

CREATE UNIQUE INDEX uq_conciliacion_bancaria_idempotencia
  ON dimension_tech.conciliaciones_bancarias (idempotencia);

CREATE INDEX ix_conciliaciones_cuenta_periodo
  ON dimension_tech.conciliaciones_bancarias (cuenta_tesoreria_id, fecha_desde, fecha_hasta DESC);

CREATE TABLE dimension_tech.conciliaciones_bancarias_detalles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conciliacion_id UUID NOT NULL
        REFERENCES dimension_tech.conciliaciones_bancarias(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    movimiento_tesoreria_id UUID
        REFERENCES dimension_tech.tesoreria_movimientos(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    clave_externa VARCHAR(128) NOT NULL,
    fecha_movimiento DATE NOT NULL,
    descripcion TEXT,
    importe NUMERIC(18,2) NOT NULL,
    sentido VARCHAR(8) NOT NULL,
    estado VARCHAR(20) NOT NULL,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_conciliacion_detalle_importe CHECK (importe > 0),
    CONSTRAINT ck_conciliacion_detalle_sentido CHECK (sentido IN ('ingreso','egreso')),
    CONSTRAINT ck_conciliacion_detalle_clave CHECK (length(btrim(clave_externa)) > 0)
);

CREATE UNIQUE INDEX uq_conciliacion_detalle_clave_externa
  ON dimension_tech.conciliaciones_bancarias_detalles (conciliacion_id, clave_externa);

CREATE UNIQUE INDEX uq_conciliacion_detalle_movimiento
  ON dimension_tech.conciliaciones_bancarias_detalles (movimiento_tesoreria_id)
  WHERE movimiento_tesoreria_id IS NOT NULL;

CREATE INDEX ix_conciliacion_detalles_estado
  ON dimension_tech.conciliaciones_bancarias_detalles (conciliacion_id, estado);

COMMIT;
