-- Verifica idempotencia de ventas POS.
DO $$
DECLARE
    definition TEXT;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'ventas'
           AND column_name = 'idempotencia'
    ) OR NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'ventas'
           AND column_name = 'payload_hash'
    ) THEN
        RAISE EXCEPTION 'Faltan columnas de idempotencia en ventas';
    END IF;

    SELECT pg_get_indexdef('dimension_tech.uq_ventas_idempotencia'::regclass)
      INTO definition;
    IF definition NOT ILIKE '%WHERE (idempotencia IS NOT NULL)%' THEN
        RAISE EXCEPTION 'Índice de idempotencia de ventas incorrecto: %', definition;
    END IF;
END $$;
