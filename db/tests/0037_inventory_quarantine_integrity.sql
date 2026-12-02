-- Verifica el aislamiento de depósitos de cuarentena y la trazabilidad de evaluación.
BEGIN;

DO $$
DECLARE
  v_org UUID := '10000000-0000-4000-8000-000000000037';
  v_branch UUID := '10000000-0000-4000-8000-000000000038';
  v_depot UUID := '10000000-0000-4000-8000-000000000039';
  v_duplicate_rejected BOOLEAN := FALSE;
  v_sellable_rejected BOOLEAN := FALSE;
  v_index_unique BOOLEAN;
BEGIN
  INSERT INTO dimension_tech.organizaciones (
    id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en
  ) VALUES (v_org, 'Organización cuarentena CI', 'empresa', 'AR', 'activa', now(), now());

  INSERT INTO dimension_tech.sucursales (
    id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
    estado, creada_en, actualizada_en
  ) VALUES (
    v_branch, v_org, 'CI-QA-37', 'Sucursal cuarentena CI', 'principal',
    'AR', 'America/Argentina/Buenos_Aires', 'activa', now(), now()
  );

  INSERT INTO dimension_tech.depositos (
    id, sucursal_id, codigo, nombre, tipo, permite_venta, activo
  ) VALUES (
    v_depot, v_branch, 'CUARENTENA', 'Cuarentena', 'CUARENTENA', false, true
  );

  SELECT i.indisunique INTO v_index_unique
    FROM pg_index i
    JOIN pg_class idx ON idx.oid = i.indexrelid
    JOIN pg_namespace n ON n.oid = idx.relnamespace
   WHERE n.nspname = 'dimension_tech'
     AND idx.relname = 'uq_depositos_cuarentena_por_sucursal';

  IF v_index_unique IS DISTINCT FROM TRUE THEN
    RAISE EXCEPTION 'Debe existir unicidad de depósito de cuarentena por sucursal';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.depositos (
      sucursal_id, codigo, nombre, tipo, permite_venta, activo
    ) VALUES (v_branch, 'CUARENTENA-2', 'Cuarentena duplicada', 'CUARENTENA', false, true);
  EXCEPTION WHEN unique_violation THEN
    v_duplicate_rejected := TRUE;
  END;

  IF NOT v_duplicate_rejected THEN
    RAISE EXCEPTION 'Se permitió más de un depósito de cuarentena en la sucursal';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.depositos (
      sucursal_id, codigo, nombre, tipo, permite_venta, activo
    ) VALUES (v_branch, 'CUARENTENA-VENTA', 'Cuarentena vendible', 'CUARENTENA', true, true);
  EXCEPTION WHEN check_violation THEN
    v_sellable_rejected := TRUE;
  END;

  IF NOT v_sellable_rejected THEN
    RAISE EXCEPTION 'El depósito de cuarentena no puede permitir ventas';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.inventario_devoluciones'::regclass
       AND conname = 'ck_inventario_devoluciones_resolucion'
       AND pg_get_constraintdef(oid) LIKE '%baja%'
  ) THEN
    RAISE EXCEPTION 'La resolución de baja debe estar permitida para inventario en cuarentena';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
     WHERE table_schema = 'dimension_tech'
       AND table_name = 'inventario_devoluciones'
       AND column_name = 'evaluado_por'
  ) OR NOT EXISTS (
    SELECT 1 FROM information_schema.columns
     WHERE table_schema = 'dimension_tech'
       AND table_name = 'inventario_devoluciones'
       AND column_name = 'motivo_resolucion'
  ) OR NOT EXISTS (
    SELECT 1 FROM information_schema.columns
     WHERE table_schema = 'dimension_tech'
       AND table_name = 'inventario_devoluciones'
       AND column_name = 'movimiento_resolucion_id'
  ) THEN
    RAISE EXCEPTION 'Faltan campos de trazabilidad de evaluación o resolución';
  END IF;
END $$;

ROLLBACK;
