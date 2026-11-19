-- Verifica vínculo exacto de reserva POS Point con el renglón de venta.
BEGIN;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'inventario_reservas'
           AND column_name = 'venta_detalle_id'
    ) THEN
        RAISE EXCEPTION 'Falta inventario_reservas.venta_detalle_id';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
         WHERE schemaname = 'dimension_tech'
           AND indexname = 'uq_inventario_reservas_venta_detalle_activa'
    ) THEN
        RAISE EXCEPTION 'Falta índice único de reserva activa por detalle';
    END IF;
END $$;

ROLLBACK;
