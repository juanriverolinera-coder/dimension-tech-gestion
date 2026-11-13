BEGIN;

DO $$
DECLARE
  v_is_unique BOOLEAN;
  v_predicate TEXT;
BEGIN
  SELECT i.indisunique, pg_get_expr(i.indpred, i.indrelid)
    INTO v_is_unique, v_predicate
  FROM pg_index i
  JOIN pg_class idx ON idx.oid = i.indexrelid
  JOIN pg_namespace n ON n.oid = idx.relnamespace
  WHERE n.nspname = 'dimension_tech'
    AND idx.relname = 'uq_inventario_movimientos_idempotencia';

  IF NOT FOUND THEN
    RAISE EXCEPTION 'Falta el índice uq_inventario_movimientos_idempotencia';
  END IF;

  IF v_is_unique IS DISTINCT FROM TRUE THEN
    RAISE EXCEPTION 'El índice de idempotencia debe ser UNIQUE';
  END IF;

  IF v_predicate IS NULL OR v_predicate NOT ILIKE '%idempotencia IS NOT NULL%' THEN
    RAISE EXCEPTION 'El índice debe ser parcial y permitir claves NULL';
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM pg_constraint
    WHERE conrelid = 'dimension_tech.inventario_existencias'::regclass
      AND conname = 'ck_existencias_no_negativas'
  ) THEN
    RAISE EXCEPTION 'Falta la restricción de existencias no negativas';
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM pg_constraint
    WHERE conrelid = 'dimension_tech.inventario_movimientos'::regclass
      AND conname = 'ck_movimiento_inventario_cantidad_sentido'
  ) THEN
    RAISE EXCEPTION 'Falta la restricción de cantidad y sentido del movimiento';
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM pg_constraint
    WHERE conrelid = 'dimension_tech.inventario_reservas'::regclass
      AND conname = 'ck_reserva_inventario_origen_xor'
  ) THEN
    RAISE EXCEPTION 'Falta la restricción de origen y cantidad de la reserva';
  END IF;
END $$;

ROLLBACK;
