-- Verifica trazabilidad de reintegros vinculados a los cobros originales.
DO $$
DECLARE
    definition TEXT;
BEGIN
    IF to_regclass('dimension_tech.ventas_devoluciones_pagos') IS NULL THEN
        RAISE EXCEPTION 'Falta la tabla ventas_devoluciones_pagos';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'ventas_devoluciones_pagos'
           AND column_name IN ('devolucion_id', 'operacion_pago_original_id',
                               'operacion_pago_reintegro_id', 'importe', 'moneda',
                               'idempotencia', 'creado_por')
         GROUP BY table_name
        HAVING count(*) = 7
    ) THEN
        RAISE EXCEPTION 'Faltan columnas obligatorias para trazar reintegros';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid = 'dimension_tech.ventas_devoluciones'::regclass
           AND conname = 'ck_ventas_devoluciones_tipo_reintegro'
    ) THEN
        RAISE EXCEPTION 'Falta la regla de tipo de reintegro';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid = 'dimension_tech.ventas_devoluciones_detalles'::regclass
           AND conname = 'ck_ventas_devoluciones_detalles_cantidad_importe'
    ) THEN
        RAISE EXCEPTION 'Falta la validación de cantidades e importes devueltos';
    END IF;

    SELECT pg_get_indexdef('dimension_tech.uq_ventas_devoluciones_pagos_idempotencia'::regclass)
      INTO definition;
    IF definition NOT ILIKE '%idempotencia%' THEN
        RAISE EXCEPTION 'Índice de idempotencia de reintegros incorrecto: %', definition;
    END IF;

    SELECT pg_get_indexdef('dimension_tech.uq_ventas_devoluciones_pagos_reintegro'::regclass)
      INTO definition;
    IF definition NOT ILIKE '%operacion_pago_reintegro_id%' THEN
        RAISE EXCEPTION 'Índice de reintegro único incorrecto: %', definition;
    END IF;
END $$;
