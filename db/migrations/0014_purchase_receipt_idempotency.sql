-- DIMENSION TECH — idempotencia de recepciones parciales de compra
BEGIN;

ALTER TABLE dimension_tech.compras_recepciones
    ADD COLUMN IF NOT EXISTS idempotencia VARCHAR(128),
    ADD COLUMN IF NOT EXISTS payload_hash CHAR(64);

DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM dimension_tech.compras_recepciones
     WHERE idempotencia IS NOT NULL
     GROUP BY idempotencia
    HAVING count(*) > 1
  ) THEN
    RAISE EXCEPTION 'Existen claves de idempotencia duplicadas en compras_recepciones';
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_compras_recepciones_idempotencia
    ON dimension_tech.compras_recepciones (idempotencia)
    WHERE idempotencia IS NOT NULL;

COMMIT;
