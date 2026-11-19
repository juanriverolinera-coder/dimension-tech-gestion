-- Verifica que una caja y una terminal Point no puedan tener asignaciones activas duplicadas.
BEGIN;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes WHERE schemaname = 'dimension_tech'
         AND indexname = 'uq_point_terminal_caja_activa'
    ) THEN RAISE EXCEPTION 'Falta unicidad de terminal activa por caja'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes WHERE schemaname = 'dimension_tech'
         AND indexname = 'uq_point_terminal_externa_activa'
    ) THEN RAISE EXCEPTION 'Falta unicidad de asignación activa por terminal'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes WHERE schemaname = 'dimension_tech'
         AND indexname = 'ix_point_terminal_sucursal_caja'
    ) THEN RAISE EXCEPTION 'Falta índice de consulta por sucursal y caja'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'integraciones_terminales'
           AND column_name = 'estado_vinculacion'
    ) THEN RAISE EXCEPTION 'Falta estado de vinculación de terminal'; END IF;
END $$;

ROLLBACK;
