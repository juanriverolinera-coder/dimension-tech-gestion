-- Idempotencia de devoluciones y anulaciones. Las operaciones son compensatorias y append-only.
BEGIN;
ALTER TABLE dimension_tech.ventas_devoluciones
  ADD COLUMN idempotencia VARCHAR(128);

CREATE UNIQUE INDEX uq_ventas_devoluciones_idempotencia
  ON dimension_tech.ventas_devoluciones(idempotencia)
  WHERE idempotencia IS NOT NULL;

CREATE INDEX ix_ventas_devoluciones_venta_estado
  ON dimension_tech.ventas_devoluciones(venta_id, estado);

COMMIT;
