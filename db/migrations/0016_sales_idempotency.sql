-- DIMENSION TECH — idempotencia de ventas POS
BEGIN;

ALTER TABLE dimension_tech.ventas
    ADD COLUMN IF NOT EXISTS idempotencia VARCHAR(128),
    ADD COLUMN IF NOT EXISTS payload_hash CHAR(64);

DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM dimension_tech.ventas
     WHERE idempotencia IS NOT NULL
     GROUP BY idempotencia
    HAVING count(*) > 1
  ) THEN
    RAISE EXCEPTION 'Existen claves de idempotencia duplicadas en ventas';
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_ventas_idempotencia
    ON dimension_tech.ventas (idempotencia)
    WHERE idempotencia IS NOT NULL;

COMMIT;
