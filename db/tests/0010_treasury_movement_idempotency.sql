-- Verifica la clave única parcial de idempotencia en tesorería.
DO $$
DECLARE
    definition TEXT;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'tesoreria_movimientos'
           AND column_name = 'idempotencia'
    ) THEN
        RAISE EXCEPTION 'Falta tesoreria_movimientos.idempotencia';
    END IF;

    SELECT pg_get_indexdef('dimension_tech.uq_tesoreria_movimientos_idempotencia'::regclass)
      INTO definition;
    IF definition NOT ILIKE '%WHERE (idempotencia IS NOT NULL)%' THEN
        RAISE EXCEPTION 'Índice de idempotencia de tesorería incorrecto: %', definition;
    END IF;
END $$;
