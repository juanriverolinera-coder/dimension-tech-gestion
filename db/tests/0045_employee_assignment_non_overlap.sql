BEGIN;

DO $$
DECLARE
    v_branch uuid := gen_random_uuid();
    v_person uuid := gen_random_uuid();
    v_employee uuid := gen_random_uuid();
    v_area uuid := gen_random_uuid();
    v_position uuid := gen_random_uuid();
    v_first_assignment uuid := gen_random_uuid();
    v_second_assignment uuid := gen_random_uuid();
    v_today date := CURRENT_DATE;
    v_definition text;
    v_trigger_definition text;
BEGIN
    SELECT pg_get_functiondef('dimension_tech.fn_validar_asignacion_laboral_sin_solapamiento()'::regprocedure)
      INTO v_definition;
    IF v_definition IS NULL
       OR position('FOR UPDATE' IN upper(v_definition)) = 0
       OR position('ASIGNACIONES_LABORALES' IN upper(v_definition)) = 0 THEN
        RAISE EXCEPTION 'La validación de intervalos debe serializar cambios por empleado';
    END IF;

    SELECT pg_get_triggerdef(t.oid)
      INTO v_trigger_definition
      FROM pg_trigger t
     WHERE t.tgrelid = 'dimension_tech.asignaciones_laborales'::regclass
       AND t.tgname = 'trg_asignaciones_laborales_sin_solapamiento'
       AND NOT t.tgisinternal
       AND t.tgenabled <> 'D';
    IF v_trigger_definition IS NULL
       OR position('BEFORE INSERT OR UPDATE OF EMPLEADO_ID, VIGENTE_DESDE, VIGENTE_HASTA'
                   IN upper(v_trigger_definition)) = 0 THEN
        RAISE EXCEPTION 'La protección de intervalos debe cubrir INSERT y UPDATE de empleado y vigencias';
    END IF;

    INSERT INTO dimension_tech.sucursales (id, codigo, nombre, zona_horaria, estado)
    VALUES (v_branch, 'TST-' || left(replace(v_branch::text, '-', ''), 8),
            'Sucursal prueba intervalos', 'America/Argentina/Buenos_Aires', 'ACTIVO');

    INSERT INTO dimension_tech.personas (id) VALUES (v_person);
    INSERT INTO dimension_tech.empleados (id, persona_id, legajo, estado_laboral)
    VALUES (v_employee, v_person, 'TST-' || left(replace(v_employee::text, '-', ''), 10), 'ACTIVO');
    INSERT INTO dimension_tech.areas (id, nombre, activa)
    VALUES (v_area, 'Área prueba intervalos', true);
    INSERT INTO dimension_tech.puestos (id, area_id, nombre, descripcion, activo)
    VALUES (v_position, v_area, 'Puesto prueba intervalos', 'Prueba de integridad', true);

    INSERT INTO dimension_tech.asignaciones_laborales
        (id, empleado_id, sucursal_id, area_id, puesto_id, jornada,
         vigente_desde, vigente_hasta, motivo_cambio)
    VALUES
        (v_first_assignment, v_employee, v_branch, v_area, v_position, 'COMPLETA',
         v_today - 10, v_today - 1, 'PRUEBA INTERVALO ANTERIOR');

    INSERT INTO dimension_tech.asignaciones_laborales
        (id, empleado_id, sucursal_id, area_id, puesto_id, jornada,
         vigente_desde, vigente_hasta, motivo_cambio)
    VALUES
        (v_second_assignment, v_employee, v_branch, v_area, v_position, 'COMPLETA',
         v_today, v_today + 2, 'PRUEBA INTERVALO ACTUAL');

    BEGIN
        INSERT INTO dimension_tech.asignaciones_laborales
            (id, empleado_id, sucursal_id, area_id, puesto_id, jornada,
             vigente_desde, vigente_hasta, motivo_cambio)
        VALUES
            (gen_random_uuid(), v_employee, v_branch, v_area, v_position, 'COMPLETA',
             v_today + 2, v_today + 5, 'SOLAPAMIENTO NO PERMITIDO');
        RAISE EXCEPTION 'La base permitió dos asignaciones laborales superpuestas';
    EXCEPTION WHEN check_violation THEN
        NULL;
    END;

    INSERT INTO dimension_tech.asignaciones_laborales
        (id, empleado_id, sucursal_id, area_id, puesto_id, jornada,
         vigente_desde, vigente_hasta, motivo_cambio)
    VALUES
        (gen_random_uuid(), v_employee, v_branch, v_area, v_position, 'COMPLETA',
         v_today + 3, NULL, 'INTERVALO CONTIGUO PERMITIDO');

    BEGIN
        UPDATE dimension_tech.asignaciones_laborales
           SET vigente_hasta = v_today + 4
         WHERE id = v_second_assignment;
        RAISE EXCEPTION 'La base permitió solapar períodos mediante UPDATE';
    EXCEPTION WHEN check_violation THEN
        NULL;
    END;
END;
$$;

ROLLBACK;
