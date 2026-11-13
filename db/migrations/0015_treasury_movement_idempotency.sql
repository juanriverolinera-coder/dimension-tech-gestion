-- DIMENSION TECH — idempotencia de movimientos de tesorería
BEGIN;

ALTER TABLE dimension_tech.tesoreria_movimientos
    ADD COLUMN IF NOT EXISTS idempotencia VARCHAR(128);

DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM dimension_tech.tesoreria_movimientos
     WHERE idempotencia IS NOT NULL
     GROUP BY idempotencia
    HAVING count(*) > 1
  ) THEN
    RAISE EXCEPTION 'Existen claves de idempotencia duplicadas en tesoreria_movimientos';
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_tesoreria_movimientos_idempotencia
    ON dimension_tech.tesoreria_movimientos (idempotencia)
    WHERE idempotencia IS NOT NULL;

COMMIT;
