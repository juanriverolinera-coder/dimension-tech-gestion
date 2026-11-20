DO $$
BEGIN
  IF to_regclass('dimension_tech.orden_recepcion_idempotencia') IS NULL THEN
    RAISE EXCEPTION 'Falta la tabla de idempotencia de recepción';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.orden_recepcion_idempotencia'::regclass
       AND conname = 'pk_orden_recepcion_idempotencia'
       AND contype = 'p'
  ) THEN
    RAISE EXCEPTION 'La clave de idempotencia no es única por sucursal';
  END IF;
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.orden_recepcion_idempotencia'::regclass
       AND conname = 'uq_orden_recepcion_idempotencia_orden'
       AND contype = 'u'
  ) THEN
    RAISE EXCEPTION 'Una orden no puede tener más de una clave de idempotencia';
  END IF;
END $$;
