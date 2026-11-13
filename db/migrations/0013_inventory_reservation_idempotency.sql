-- DIMENSION TECH — idempotencia de reservas de inventario
-- Evita que un reintento de recepción/orden reserve dos veces la misma cantidad.
BEGIN;

ALTER TABLE dimension_tech.inventario_reservas
    ADD COLUMN IF NOT EXISTS idempotencia VARCHAR(128);

DO $$
BEGIN
  IF EXISTS (
    SELECT 1
      FROM dimension_tech.inventario_reservas
     WHERE idempotencia IS NOT NULL
     GROUP BY idempotencia
    HAVING count(*) > 1
  ) THEN
    RAISE EXCEPTION 'Existen claves de idempotencia duplicadas en inventario_reservas';
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_inventario_reservas_idempotencia
    ON dimension_tech.inventario_reservas (idempotencia)
    WHERE idempotencia IS NOT NULL;

COMMIT;
