DO $$
BEGIN
  IF to_regclass('dimension_tech.ventas_devoluciones_origenes') IS NULL THEN
    RAISE EXCEPTION 'Falta ventas_devoluciones_origenes';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='dimension_tech'
                 AND indexname='uq_ventas_devoluciones_origenes_idempotencia') THEN
    RAISE EXCEPTION 'Falta idempotencia de asignaciones de origen';
  END IF;
END $$;
