DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
     WHERE table_schema='dimension_tech'
       AND table_name='ventas_devoluciones'
       AND column_name='idempotencia'
  ) THEN RAISE EXCEPTION 'Falta idempotencia de devoluciones'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_indexes
     WHERE schemaname='dimension_tech'
       AND indexname='uq_ventas_devoluciones_idempotencia'
  ) THEN RAISE EXCEPTION 'Falta índice de idempotencia de devoluciones'; END IF;
END $$;
