-- Idempotencia de la recepción: una misma solicitud no puede crear dos órdenes.
BEGIN;

CREATE TABLE dimension_tech.orden_recepcion_idempotencia (
  sucursal_id UUID NOT NULL REFERENCES dimension_tech.sucursales(id) ON DELETE RESTRICT,
  idempotency_key VARCHAR(100) NOT NULL,
  request_hash CHAR(64) NOT NULL,
  orden_id UUID REFERENCES dimension_tech.ordenes(id) ON DELETE RESTRICT,
  creado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
  creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT pk_orden_recepcion_idempotencia PRIMARY KEY (sucursal_id, idempotency_key),
  CONSTRAINT uq_orden_recepcion_idempotencia_orden UNIQUE (orden_id),
  CONSTRAINT ck_orden_recepcion_idempotencia_key CHECK (length(btrim(idempotency_key)) BETWEEN 1 AND 100),
  CONSTRAINT ck_orden_recepcion_idempotencia_hash CHECK (request_hash ~ '^[0-9a-f]{64}$')
);

COMMIT;
