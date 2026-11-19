DO $$
BEGIN
  IF to_regclass('dimension_tech.documentos_compensaciones') IS NULL THEN
    RAISE EXCEPTION 'Falta documentos_compensaciones';
  END IF;
  IF to_regclass('dimension_tech.ventas_cambios') IS NULL THEN
    RAISE EXCEPTION 'Falta ventas_cambios';
  END IF;
  IF to_regclass('dimension_tech.ventas_cambios_detalles') IS NULL THEN
    RAISE EXCEPTION 'Falta ventas_cambios_detalles';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='dimension_tech' AND indexname='uq_ventas_cambios_idempotencia') THEN
    RAISE EXCEPTION 'Falta idempotencia de cambios';
  END IF;
END $$;
