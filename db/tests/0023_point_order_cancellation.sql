-- Verifica persistencia e idempotencia de cancelaciones Point.
BEGIN;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'terminal_operaciones'
           AND column_name = 'cancel_idempotency_key'
    ) THEN
        RAISE EXCEPTION 'Falta la clave idempotente de cancelación Point';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
         WHERE schemaname = 'dimension_tech'
           AND indexname = 'uq_terminal_operaciones_cancel_idempotencia'
    ) THEN
        RAISE EXCEPTION 'Falta índice único de cancelación Point';
    END IF;
END $$;

ROLLBACK;
