-- Verifica que la inactivación de ubicaciones se serialice con nuevas referencias físicas.
DO $location_locking$
DECLARE
    v_definition TEXT;
    v_location_query TEXT;
    v_trigger_count INTEGER;
    v_inactivation_function TEXT;
    v_inactivation_trigger TEXT;
BEGIN
    SELECT pg_get_functiondef('dimension_tech.fn_validar_ubicacion_reserva_utilizable()'::regprocedure)
      INTO v_definition;
    IF position('FOR UPDATE' IN upper(v_definition)) = 0 THEN
        RAISE EXCEPTION 'La validación de reserva no bloquea la ubicación de almacenamiento';
    END IF;

    SELECT pg_get_functiondef('dimension_tech.fn_validar_origen_custodia_taller()'::regprocedure)
      INTO v_definition;
    v_location_query := CASE
        WHEN position('FROM DIMENSION_TECH.INVENTARIO_UBICACIONES' IN upper(v_definition)) > 0
        THEN substring(v_definition FROM position(
            'FROM DIMENSION_TECH.INVENTARIO_UBICACIONES' IN upper(v_definition)))
        ELSE NULL
    END;
    IF v_location_query IS NULL OR position('FOR UPDATE' IN upper(v_location_query)) = 0 THEN
        RAISE EXCEPTION 'La validación de custodia no bloquea la ubicación de origen';
    END IF;

    SELECT pg_get_functiondef('dimension_tech.fn_validar_zona_movimiento_custodia()'::regprocedure)
      INTO v_definition;
    v_location_query := CASE
        WHEN position('FROM DIMENSION_TECH.INVENTARIO_UBICACIONES' IN upper(v_definition)) > 0
        THEN substring(v_definition FROM position(
            'FROM DIMENSION_TECH.INVENTARIO_UBICACIONES' IN upper(v_definition)))
        ELSE NULL
    END;
    IF v_location_query IS NULL OR position('FOR UPDATE' IN upper(v_location_query)) = 0
       OR position('ACTIVA' IN upper(v_definition)) = 0 THEN
        RAISE EXCEPTION 'La validación de movimientos no bloquea ni exige una ubicación activa';
    END IF;

    SELECT pg_get_functiondef('dimension_tech.fn_validar_ubicacion_devolucion_cuarentena()'::regprocedure)
      INTO v_definition;
    v_location_query := CASE
        WHEN position('FROM DIMENSION_TECH.INVENTARIO_UBICACIONES' IN upper(v_definition)) > 0
        THEN substring(v_definition FROM position(
            'FROM DIMENSION_TECH.INVENTARIO_UBICACIONES' IN upper(v_definition)))
        ELSE NULL
    END;
    IF v_location_query IS NULL OR position('FOR UPDATE' IN upper(v_location_query)) = 0
       OR position('CUARENTENA' IN upper(v_definition)) = 0 THEN
        RAISE EXCEPTION 'La validación de devolución no bloquea su ubicación de cuarentena';
    END IF;

    SELECT pg_get_functiondef('dimension_tech.fn_validar_inactivacion_ubicacion_inventario()'::regprocedure)
      INTO v_inactivation_function;
    IF v_inactivation_function IS NULL
       OR position('INVENTARIO_UBICACION_EXISTENCIAS' IN upper(v_inactivation_function)) = 0
       OR position('INVENTARIO_RESERVAS' IN upper(v_inactivation_function)) = 0
       OR position('INVENTARIO_CUSTODIAS' IN upper(v_inactivation_function)) = 0
       OR position('INVENTARIO_DEVOLUCIONES' IN upper(v_inactivation_function)) = 0
       OR position('CANTIDAD_PENDIENTE' IN upper(v_inactivation_function)) = 0
       OR position('INACTIVA' IN upper(v_inactivation_function)) = 0
       OR position('CUARENTENA' IN upper(v_inactivation_function)) = 0
       OR position('EVALUACION' IN upper(v_inactivation_function)) = 0 THEN
        RAISE EXCEPTION 'La protección de inactivación no contempla stock, reservas, custodias y devoluciones pendientes';
    END IF;

    SELECT pg_get_triggerdef(t.oid)
      INTO v_inactivation_trigger
      FROM pg_trigger t
     WHERE t.tgrelid = 'dimension_tech.inventario_ubicaciones'::regclass
       AND t.tgname = 'trg_inventario_ubicacion_no_inactivar_con_referencias'
       AND NOT t.tgisinternal
       AND t.tgenabled <> 'D';
    IF v_inactivation_trigger IS NULL
       OR position('BEFORE UPDATE OF ESTADO' IN upper(v_inactivation_trigger)) = 0 THEN
        RAISE EXCEPTION 'La protección de inactivación debe ejecutarse antes de cambiar el estado de la ubicación';
    END IF;

    SELECT count(*)
      INTO v_trigger_count
      FROM pg_trigger
     WHERE tgrelid IN (
         'dimension_tech.inventario_ubicaciones'::regclass,
         'dimension_tech.inventario_reservas'::regclass,
         'dimension_tech.inventario_custodias'::regclass,
         'dimension_tech.inventario_movimientos'::regclass,
         'dimension_tech.inventario_devoluciones'::regclass
     )
       AND tgenabled <> 'D'
       AND tgname IN (
           'trg_inventario_ubicacion_no_inactivar_con_referencias',
           'trg_inventario_reserva_ubicacion_utilizable',
           'trg_inventario_custodia_origen_valido',
           'trg_inventario_movimiento_custodia_zona',
           'trg_inventario_devolucion_ubicacion_cuarentena_valida'
       );

    IF v_trigger_count <> 5 THEN
        RAISE EXCEPTION 'Se esperaban cinco triggers activos de protección de ubicación; encontrados: %',
            v_trigger_count;
    END IF;
END;
$location_locking$;

SELECT 'OK: ubicación, reserva, custodia, movimientos y cuarentena comparten bloqueo de referencia' AS migration_test;
