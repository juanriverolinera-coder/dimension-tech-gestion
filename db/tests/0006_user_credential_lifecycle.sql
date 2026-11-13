-- DIMENSION TECH — verificación estructural del ciclo de credenciales
BEGIN;

DO $$
DECLARE
  v_missing TEXT[];
BEGIN
  SELECT array_agg(required.column_name)
    INTO v_missing
  FROM (VALUES
    ('debe_cambiar_credencial'),
    ('credencial_temporal_hasta'),
    ('intentos_fallidos'),
    ('bloqueado_hasta'),
    ('ultimo_intento_fallido_en')
  ) AS required(column_name)
  WHERE NOT EXISTS (
    SELECT 1
    FROM information_schema.columns c
    WHERE c.table_schema = 'dimension_tech'
      AND c.table_name = 'usuarios'
      AND c.column_name = required.column_name
  );

  IF v_missing IS NOT NULL THEN
    RAISE EXCEPTION 'Faltan columnas de ciclo de credenciales: %', v_missing;
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'dimension_tech.usuarios'::regclass
      AND conname = 'ck_usuarios_intentos_fallidos_no_negativos'
  ) THEN
    RAISE EXCEPTION 'Falta el CHECK de intentos fallidos no negativos';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'dimension_tech.usuarios'::regclass
      AND conname = 'ck_usuarios_credencial_temporal_expira'
  ) THEN
    RAISE EXCEPTION 'Falta el CHECK de vencimiento de credencial provisional';
  END IF;

  IF NOT EXISTS (
    SELECT 1
    FROM pg_indexes
    WHERE schemaname = 'dimension_tech'
      AND tablename = 'usuarios'
      AND indexname = 'idx_usuarios_estado_bloqueo'
  ) THEN
    RAISE EXCEPTION 'Falta el índice de consulta de bloqueos de usuario';
  END IF;
END $$;

ROLLBACK;
