-- Integridad de reversión de notas de crédito de proveedores.
BEGIN;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech' AND table_name = 'proveedor_notas_credito'
           AND column_name = 'reversa_documento_cc_id'
    ) THEN RAISE EXCEPTION 'Falta documento contable de reversión'; END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'ck_proveedor_nota_credito_validacion'
           AND conrelid = 'dimension_tech.proveedor_notas_credito'::regclass
    ) THEN RAISE EXCEPTION 'Falta integridad de estado de reversión'; END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
         WHERE schemaname = 'dimension_tech'
           AND indexname = 'ix_proveedor_notas_credito_reversadas'
    ) THEN RAISE EXCEPTION 'Falta índice de notas reversadas'; END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'ck_proveedor_nota_credito_estado'
           AND conrelid = 'dimension_tech.proveedor_notas_credito'::regclass
    ) THEN RAISE EXCEPTION 'Falta constraint de estados de nota'; END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
         WHERE schemaname = 'dimension_tech'
           AND indexname = 'proveedor_notas_credito_reversa_idempotencia_key'
    ) AND NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'proveedor_notas_credito_reversa_idempotencia_key'
           AND conrelid = 'dimension_tech.proveedor_notas_credito'::regclass
    ) THEN RAISE EXCEPTION 'Falta unicidad de idempotencia de reversión'; END IF;
END $$;

ROLLBACK;
