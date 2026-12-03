BEGIN;

DO $$
DECLARE
    v_organization uuid := gen_random_uuid();
    v_branch uuid := gen_random_uuid();
    v_person uuid := gen_random_uuid();
    v_employee uuid := gen_random_uuid();
    v_area uuid := gen_random_uuid();
    v_position uuid := gen_random_uuid();
    v_first_assignment uuid := gen_random_uuid();
    v_second_assignment uuid := gen_random_uuid();
    v_today date := CURRENT_DATE;
BEGIN
    INSERT INTO dimension_tech.organizaciones
        (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
    VALUES (v_organization, 'Organización prueba intervalos', 'empresa', 'AR', 'activa', now(), now());

    INSERT INTO dimension_tech.sucursales
        (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
         estado, creada_en, actualizada_en)
    VALUES (v_branch, v_organization, 'TST-' || left(replace(v_branch::text, '-', ''), 8),
            'Sucursal prueba intervalos', 'sucursal', 'AR',
            'America/Argentina/Buenos_Aires', 'activa', now(), now());

    INSERT INTO dimension_tech.personas
        (id, nombres, apellidos, tipo_documento, numero_documento,
         pais_documento, estado, creado_en, actualizado_en)
    VALUES (v_person, 'Empleado', 'Prueba intervalos', 'OTRO',
            'TST-' || left(replace(v_person::text, '-', ''), 12),
            'AR', 'activo', now(), now());

    INSERT INTO dimension_tech.empleados
        (id, persona_id, legajo, fecha_ingreso, estado_laboral, creado_en)
    VALUES (v_employee, v_person,
            'TST-' || left(replace(v_employee::text, '-', ''), 10),
            CURRENT_DATE, 'ACTIVO', now());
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
