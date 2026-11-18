BEGIN;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.tables
         WHERE table_schema = 'dimension_tech' AND table_name = 'secuencias_fiscales'
    ) THEN
        RAISE EXCEPTION 'Missing dimension_tech.secuencias_fiscales';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech' AND table_name = 'comprobantes_fiscales'
           AND column_name = 'clave_idempotencia'
    ) OR NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech' AND table_name = 'comprobantes_fiscales'
           AND column_name = 'hash_solicitud'
    ) OR NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech' AND table_name = 'solicitudes_fiscales'
           AND column_name = 'correlacion_id'
    ) THEN
        RAISE EXCEPTION 'Missing fiscal idempotency/persistence columns';
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'dimension_tech'
                    AND indexname = 'uq_comprobante_fiscal_idempotencia')
       OR NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'dimension_tech'
                    AND indexname = 'uq_comprobante_fiscal_numero')
       OR NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'dimension_tech'
                    AND indexname = 'uq_secuencia_fiscal_contexto')
       OR NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname = 'dimension_tech'
                    AND indexname = 'uq_solicitud_fiscal_intento') THEN
        RAISE EXCEPTION 'Missing fiscal idempotency or sequence indexes';
    END IF;
END;
$$;

ROLLBACK;
