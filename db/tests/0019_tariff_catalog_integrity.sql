DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_indexes
     WHERE schemaname = 'dimension_tech'
       AND indexname = 'uq_tarifas_unica_predeterminada'
  ) THEN
    RAISE EXCEPTION 'Falta la unicidad de la modalidad tarifaria predeterminada';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conname = 'ck_tarifas_versiones_moneda_iso'
       AND conrelid = 'dimension_tech.tarifas_versiones'::regclass
  ) THEN
    RAISE EXCEPTION 'Falta la validación ISO de moneda tarifaria';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conname = 'ck_tarifas_versiones_formula_config_objeto'
       AND conrelid = 'dimension_tech.tarifas_versiones'::regclass
  ) THEN
    RAISE EXCEPTION 'Falta la validación del objeto JSON de fórmula tarifaria';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conname = 'ck_tarifas_detalles_codigo_descripcion'
       AND conrelid = 'dimension_tech.tarifas_detalles'::regclass
  ) THEN
    RAISE EXCEPTION 'Falta la validación de códigos y descripciones de tarifa';
  END IF;
END $$;
