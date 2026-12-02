-- Verifica la estructura y restricciones del circuito de devolución a proveedores.
BEGIN;

DO $$
DECLARE
  v_missing_columns TEXT;
  v_has_state_check BOOLEAN;
  v_has_detail_quantity_check BOOLEAN;
  v_has_receipt_ownership_fk BOOLEAN;
  v_has_header_receipt_fk BOOLEAN;
  v_has_supplier_order_fk BOOLEAN;
  v_has_receipt_order_fk BOOLEAN;
BEGIN
  SELECT string_agg(required.column_name, ', ')
    INTO v_missing_columns
    FROM (VALUES
      ('proveedor_devoluciones', 'proveedor_id'),
      ('proveedor_devoluciones', 'recepcion_id'),
      ('proveedor_devoluciones', 'estado'),
      ('proveedor_devoluciones', 'idempotencia'),
      ('proveedor_devoluciones', 'payload_hash'),
      ('proveedor_devoluciones', 'enviado_por'),
      ('proveedor_devoluciones', 'confirmado_por'),
      ('proveedor_devoluciones_detalles', 'recepcion_id'),
      ('proveedor_devoluciones_detalles', 'recepcion_detalle_id'),
      ('proveedor_devoluciones_detalles', 'cantidad')
    ) AS required(table_name, column_name)
   WHERE NOT EXISTS (
      SELECT 1 FROM information_schema.columns c
       WHERE c.table_schema = 'dimension_tech'
         AND c.table_name = required.table_name
         AND c.column_name = required.column_name
   );

  IF v_missing_columns IS NOT NULL THEN
    RAISE EXCEPTION 'Faltan columnas del circuito de devolución a proveedores: %', v_missing_columns;
  END IF;

  SELECT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.proveedor_devoluciones'::regclass
       AND conname = 'ck_proveedor_devolucion_estado'
       AND contype = 'c'
  ) INTO v_has_state_check;

  SELECT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.proveedor_devoluciones_detalles'::regclass
       AND conname = 'ck_proveedor_devolucion_detalle_cantidad'
       AND contype = 'c'
  ) INTO v_has_detail_quantity_check;

  SELECT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.proveedor_devoluciones_detalles'::regclass
       AND conname = 'fk_proveedor_devolucion_detalle_recepcion'
       AND contype = 'f'
  ) INTO v_has_receipt_ownership_fk;

  SELECT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.proveedor_devoluciones_detalles'::regclass
       AND conname = 'fk_proveedor_devolucion_detalle_cabecera'
       AND contype = 'f'
  ) INTO v_has_header_receipt_fk;

  SELECT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.proveedor_devoluciones'::regclass
       AND conname = 'fk_proveedor_devolucion_orden_proveedor'
       AND contype = 'f'
  ) INTO v_has_supplier_order_fk;

  SELECT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.proveedor_devoluciones'::regclass
       AND conname = 'fk_proveedor_devolucion_recepcion_orden'
       AND contype = 'f'
  ) INTO v_has_receipt_order_fk;

  IF NOT v_has_state_check OR NOT v_has_detail_quantity_check
     OR NOT v_has_receipt_ownership_fk OR NOT v_has_header_receipt_fk
     OR NOT v_has_supplier_order_fk OR NOT v_has_receipt_order_fk THEN
    RAISE EXCEPTION 'Faltan restricciones de estado, cantidad positiva o pertenencia a proveedor/orden/recepción';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
     WHERE table_schema = 'dimension_tech'
       AND table_name = 'proveedor_devoluciones_detalles'
       AND column_name = 'inventario_devolucion_id'
  ) OR NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.proveedor_devoluciones_detalles'::regclass
       AND conname = 'fk_proveedor_devolucion_detalle_cuarentena'
       AND contype = 'f'
  ) OR NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conrelid = 'dimension_tech.inventario_devoluciones'::regclass
       AND conname = 'uq_inventario_devolucion_id_receipt_detail'
       AND contype = 'u'
  ) OR NOT EXISTS (
    SELECT 1 FROM pg_indexes
     WHERE schemaname = 'dimension_tech'
       AND indexname = 'uq_proveedor_devolucion_detalle_cuarentena'
       AND indexdef ILIKE 'CREATE UNIQUE INDEX%'
  ) THEN
    RAISE EXCEPTION 'Falta el vínculo único entre devolución al proveedor y unidad de cuarentena';
  END IF;
END $$;

ROLLBACK;
