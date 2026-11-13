-- Pruebas estructurales y de integridad del modelo tarifario (PostgreSQL 16).
-- Se ejecutan luego de las migraciones 0001, 0002 y 0003.

DO $$
DECLARE
  v_count INTEGER;
BEGIN
  SELECT count(*) INTO v_count
  FROM information_schema.tables
  WHERE table_schema = 'dimension_tech'
    AND table_name = 'tarifas_versiones';
  IF v_count <> 1 THEN
    RAISE EXCEPTION 'Falta dimension_tech.tarifas_versiones';
  END IF;

  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'dimension_tech'
      AND table_name = 'tarifas'
      AND column_name IN ('vigente_desde','vigente_hasta','formula_tipo','formula_config','moneda')
  ) THEN
    RAISE EXCEPTION 'El catálogo estable tarifas conserva campos que pertenecen a tarifas_versiones';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint c
    JOIN pg_class t ON t.oid = c.conrelid
    JOIN pg_namespace n ON n.oid = t.relnamespace
    WHERE n.nspname = 'dimension_tech'
      AND t.relname = 'tarifas_versiones'
      AND c.conname = 'ex_tarifas_versiones_sin_superposicion'
      AND c.contype = 'x'
  ) THEN
    RAISE EXCEPTION 'No existe la exclusión temporal para evitar vigencias superpuestas';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'dimension_tech'
      AND table_name = 'presupuesto_versiones'
      AND column_name = 'tarifa_version_id'
  ) OR NOT EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'dimension_tech'
      AND table_name = 'presupuesto_detalles'
      AND column_name = 'tarifa_detalle_id'
  ) THEN
    RAISE EXCEPTION 'Los presupuestos no conservan referencias tarifarias exactas';
  END IF;

  IF EXISTS (
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = 'dimension_tech'
      AND table_name = 'presupuesto_detalles'
      AND column_name = 'tarifa_id'
  ) THEN
    RAISE EXCEPTION 'Permanece la referencia ambigua presupuesto_detalles.tarifa_id';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_indexes
    WHERE schemaname = 'dimension_tech'
      AND indexname = 'uq_tarifas_detalles_version_ambito'
  ) THEN
    RAISE EXCEPTION 'Falta la unicidad de renglones por versión y ámbito';
  END IF;
END $$;


-- Pruebas de comportamiento con fixtures sintéticos, aisladas en una transacción.
BEGIN;
DO $$
DECLARE
  v_persona UUID := gen_random_uuid();
  v_usuario UUID := gen_random_uuid();
  v_tarifa UUID := gen_random_uuid();
  v_version_1 UUID := gen_random_uuid();
  v_version_2 UUID := gen_random_uuid();
  v_inicio TIMESTAMPTZ := date_trunc('minute', now()) + interval '1 day';
  v_fin TIMESTAMPTZ;
BEGIN
  v_fin := v_inicio + interval '1 hour';

  INSERT INTO dimension_tech.personas
    (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento,
     estado, creado_en, actualizado_en)
  VALUES
    (v_persona, 'Fixture', 'Tarifas', 'DNI', substr('T' || replace(v_persona::text,'-',''),1,32),
     'AR', 'ACTIVO', now(), now());

  INSERT INTO dimension_tech.usuarios
    (id, persona_id, email_login, hash_credencial, estado, mfa_obligatorio,
     credencial_actualizada_en, creado_en)
  VALUES
    (v_usuario, v_persona, v_usuario::text || '@fixture.invalid',
     'NO-ES-UNA-CREDENCIAL-REAL', 'ACTIVO', false, now(), now());

  INSERT INTO dimension_tech.tarifas
    (id, codigo, nombre, descripcion, es_predeterminada, activa, creada_por, creada_en)
  VALUES
    (v_tarifa, 'FIX-' || substr(replace(v_tarifa::text,'-',''),1,12),
     'Fixture de prueba', 'Registro sintético de CI', false, true, v_usuario, now());

  INSERT INTO dimension_tech.tarifas_versiones
    (id, tarifa_id, moneda, formula_tipo, formula_config,
     vigente_desde, vigente_hasta, creada_por, creada_en, motivo)
  VALUES
    (v_version_1, v_tarifa, 'ARS', 'IMPORTE_DIRECTO', '{}'::jsonb,
     v_inicio, v_fin, v_usuario, now(), 'Fixture CI — versión 1');

  -- La contigüidad exacta está permitida: [inicio, fin) y [fin, fin+1h).
  INSERT INTO dimension_tech.tarifas_versiones
    (id, tarifa_id, moneda, formula_tipo, formula_config,
     vigente_desde, vigente_hasta, creada_por, creada_en, motivo)
  VALUES
    (v_version_2, v_tarifa, 'ARS', 'IMPORTE_DIRECTO', '{}'::jsonb,
     v_fin, v_fin + interval '1 hour', v_usuario, now(), 'Fixture CI — versión 2');

  -- Una superposición real debe fallar por la exclusión temporal.
  BEGIN
    INSERT INTO dimension_tech.tarifas_versiones
      (tarifa_id, moneda, formula_tipo, formula_config,
       vigente_desde, vigente_hasta, creada_por, creada_en, motivo)
    VALUES
      (v_tarifa, 'ARS', 'IMPORTE_DIRECTO', '{}'::jsonb,
       v_inicio + interval '30 minutes', v_fin + interval '30 minutes',
       v_usuario, now(), 'Fixture CI — solapamiento inválido');
    RAISE EXCEPTION 'Se aceptó una vigencia tarifaria superpuesta';
  EXCEPTION WHEN exclusion_violation THEN
    NULL;
  END;

  -- Dos renglones iguales dentro de una misma versión deben rechazarse.
  INSERT INTO dimension_tech.tarifas_detalles
    (id, tarifa_version_id, codigo_trabajo, descripcion, importe, activo)
  VALUES
    (gen_random_uuid(), v_version_1, 'CAMBIO_MODULO_FIX', 'Cambio de módulo fixture', 100.00, true);

  BEGIN
    INSERT INTO dimension_tech.tarifas_detalles
      (id, tarifa_version_id, codigo_trabajo, descripcion, importe, activo)
    VALUES
      (gen_random_uuid(), v_version_1, 'CAMBIO_MODULO_FIX', 'Duplicado fixture', 100.00, true);
    RAISE EXCEPTION 'Se aceptó un renglón tarifario duplicado';
  EXCEPTION WHEN unique_violation THEN
    NULL;
  END;
END $$;
ROLLBACK;
