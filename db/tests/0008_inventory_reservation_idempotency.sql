-- Comprueba el índice parcial de idempotencia de la tabla real.
-- La inserción duplicada con fixtures y ROLLBACK se prueba en 0012_inventory_reservation_lifecycle.sql.
DO $$
DECLARE
    definition TEXT;
BEGIN
    IF NOT EXISTS (
        SELECT 1
          FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'inventario_reservas'
           AND column_name = 'idempotencia'
    ) THEN
        RAISE EXCEPTION 'Falta inventario_reservas.idempotencia';
    END IF;

    SELECT pg_get_indexdef('dimension_tech.uq_inventario_reservas_idempotencia'::regclass)
      INTO definition;

    IF definition NOT ILIKE '%UNIQUE INDEX%'
       OR definition NOT ILIKE '%WHERE (idempotencia IS NOT NULL)%' THEN
        RAISE EXCEPTION 'Índice parcial de idempotencia de reservas incorrecto: %', definition;
    END IF;
END $$;
