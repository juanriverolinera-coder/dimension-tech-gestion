BEGIN;

DO $$
DECLARE
    trigger_exists BOOLEAN;
    function_exists BOOLEAN;
    sale_link_exists BOOLEAN;
    session_link_exists BOOLEAN;
BEGIN
    SELECT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'operaciones_pago' AND column_name = 'venta_id'
    ) INTO sale_link_exists;
    SELECT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'operaciones_pago' AND column_name = 'caja_sesion_id'
    ) INTO session_link_exists;
    SELECT EXISTS (
        SELECT 1 FROM pg_trigger
         WHERE tgname = 'trg_caja_no_cerrar_con_cobros_point_pendientes'
           AND NOT tgisinternal
    ) INTO trigger_exists;
    SELECT EXISTS (
        SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
         WHERE n.nspname = 'dimension_tech'
           AND p.proname = 'fn_bloquear_cierre_caja_con_cobros_pendientes'
    ) INTO function_exists;

    IF NOT sale_link_exists OR NOT session_link_exists
       OR NOT trigger_exists OR NOT function_exists THEN
        RAISE EXCEPTION 'Falta el vínculo del cobro con venta/caja o la protección de cierre';
    END IF;
END $$;

ROLLBACK;
