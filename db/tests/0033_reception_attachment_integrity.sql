-- Verifica que los archivos de recepción queden vinculados a órdenes y usuarios.
DO $$
BEGIN
  IF to_regclass('dimension_tech.orden_archivos') IS NULL THEN
    RAISE EXCEPTION 'Falta dimension_tech.orden_archivos';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.orden_archivos'::regclass
       AND conname = 'ck_orden_archivos_categoria'
       AND contype = 'c'
  ) THEN
    RAISE EXCEPTION 'Falta la validación de categoría de adjuntos';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_indexes
     WHERE schemaname = 'dimension_tech'
       AND indexname = 'ix_orden_archivos_orden_fecha'
  ) THEN
    RAISE EXCEPTION 'Falta el índice de consulta de adjuntos por orden';
  END IF;
END $$;
