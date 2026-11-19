DO $$
BEGIN
  IF to_regclass('dimension_tech.documentos_compensaciones_reversas') IS NULL THEN
    RAISE EXCEPTION 'Falta documentos_compensaciones_reversas';
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='dimension_tech'
                 AND indexname='uq_documentos_compensaciones_reversas_idempotencia') THEN
    RAISE EXCEPTION 'Falta idempotencia de reversas de compensación';
  END IF;
END $$;
