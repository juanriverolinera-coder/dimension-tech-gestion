-- Pruebas estructurales para idempotencia y unicidad de pagos.
DO $$
DECLARE
  v_expected TEXT[] := ARRAY[
    'uq_operaciones_pago_referencia_interna',
    'uq_operaciones_pago_id_externo',
    'uq_operaciones_pago_idempotencia',
    'uq_terminal_operaciones_idempotencia',
    'uq_terminal_operaciones_order_externa',
    'uq_webhook_eventos_deduplicacion',
    'uq_pagos_aplicaciones_reversa',
    'uq_tesoreria_movimientos_reversa',
    'uq_tesoreria_un_ingreso_bruto_por_operacion'
  ];
  v_missing TEXT[];
BEGIN
  SELECT array_agg(x.name)
  INTO v_missing
  FROM unnest(v_expected) AS x(name)
  WHERE NOT EXISTS (
    SELECT 1 FROM pg_indexes i
    WHERE i.schemaname = 'dimension_tech'
      AND i.indexname = x.name
  );

  IF v_missing IS NOT NULL THEN
    RAISE EXCEPTION 'Faltan índices de integridad de pagos: %', array_to_string(v_missing, ', ');
  END IF;
END $$;
