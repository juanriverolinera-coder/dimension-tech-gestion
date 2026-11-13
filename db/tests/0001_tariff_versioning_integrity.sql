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
