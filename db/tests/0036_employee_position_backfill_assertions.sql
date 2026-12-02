DO $$
DECLARE
  v_user UUID := '10000000-0000-4000-8000-000000000005';
  v_position UUID := '10000000-0000-4000-8000-000000000008';
  v_role UUID := '10000000-0000-4000-8000-000000000006';
  v_branch UUID := '10000000-0000-4000-8000-000000000002';
  v_count INTEGER;
BEGIN
  SELECT count(*) INTO v_count
    FROM dimension_tech.usuario_sucursal_asignaciones
   WHERE usuario_id = v_user AND sucursal_id = v_branch AND revocado_en IS NULL;
  IF v_count <> 1 THEN
    RAISE EXCEPTION 'Backfill 0049 incorrecto: se esperaba una asignación activa de sucursal y se obtuvo %', v_count;
  END IF;

  SELECT count(*) INTO v_count
    FROM dimension_tech.usuario_roles
   WHERE usuario_id = v_user AND rol_id = v_role
     AND es_puesto = true AND puesto_id = v_position
     AND sucursal_id = v_branch AND revocado_en IS NULL;
  IF v_count <> 1 THEN
    RAISE EXCEPTION 'Backfill 0050/0055 incorrecto: usuario_roles no quedó vinculado al puesto y sucursal históricos';
  END IF;

  SELECT count(*) INTO v_count
    FROM dimension_tech.puesto_roles
   WHERE puesto_id = v_position AND rol_id = v_role AND activo = true;
  IF v_count <> 1 THEN
    RAISE EXCEPTION 'Backfill 0055 incorrecto: el puesto no quedó asociado al perfil histórico';
  END IF;

  SELECT count(*) INTO v_count
    FROM dimension_tech.asignaciones_laborales
   WHERE empleado_id = '10000000-0000-4000-8000-000000000004'
     AND puesto_id = v_position AND sucursal_id = v_branch AND vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
      AND (vigente_hasta IS NULL OR vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date);
  IF v_count <> 1 THEN
    RAISE EXCEPTION 'La asignación laboral histórica fue alterada o duplicada';
  END IF;
END $$;

SELECT 'OK: historical employee branch, position and permission profile backfilled' AS migration_test;
