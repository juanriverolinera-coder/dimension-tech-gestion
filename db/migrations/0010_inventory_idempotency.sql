-- DIMENSION TECH — idempotencia de movimientos de inventario
-- PostgreSQL 16. Impide registrar dos veces un movimiento con la misma clave.
-- Las claves NULL siguen permitidas para movimientos manuales sin reintento externo.

BEGIN;

DO $$
BEGIN
  IF EXISTS (
    SELECT 1
    FROM dimension_tech.inventario_movimientos
    WHERE idempotencia IS NOT NULL
    GROUP BY idempotencia
    HAVING count(*) > 1
  ) THEN
    RAISE EXCEPTION
      'No se puede crear el índice de idempotencia: existen claves duplicadas en inventario_movimientos';
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_inventario_movimientos_idempotencia
  ON dimension_tech.inventario_movimientos (idempotencia)
  WHERE idempotencia IS NOT NULL;

COMMIT;
