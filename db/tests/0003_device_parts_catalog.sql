BEGIN;

-- Pruebas del catálogo inicial de marcas, modelos y equivalencias de repuestos.
DO $$
DECLARE
  v_count INTEGER;
BEGIN
  SELECT count(*) INTO v_count FROM dimension_tech.marcas
   WHERE nombre IN ('Samsung','Motorola','Xiaomi','Apple','Huawei','TCL','ZTE','Infinix','Tecno','Nokia','LG','Sony');
  IF v_count <> 12 THEN RAISE EXCEPTION 'No se cargaron las 12 marcas iniciales: %',v_count; END IF;

  SELECT count(*) INTO v_count FROM dimension_tech.modelos m
   JOIN dimension_tech.marcas b ON b.id=m.marca_id
   WHERE b.nombre='Samsung' AND m.nombre IN ('Galaxy A03','Galaxy A03 Core','Galaxy A03s','Galaxy A04e');
  IF v_count <> 4 THEN RAISE EXCEPTION 'Faltan variantes Samsung A03/A04e diferenciadas: %',v_count; END IF;

  SELECT count(*) INTO v_count FROM dimension_tech.modelos;
  IF v_count < 110 THEN RAISE EXCEPTION 'Catálogo ampliado de modelos incompleto: %',v_count; END IF;

  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.modelos m
    JOIN dimension_tech.marcas b ON b.id=m.marca_id
    WHERE b.nombre='Apple' AND m.nombre='iPhone 17 Pro Max'
  ) THEN RAISE EXCEPTION 'Falta modelo Apple de catálogo actual'; END IF;

  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.modelos m
    JOIN dimension_tech.marcas b ON b.id=m.marca_id
    WHERE b.nombre='Motorola' AND m.nombre='Moto G84'
  ) THEN RAISE EXCEPTION 'Falta modelo Motorola de catálogo'; END IF;

  SELECT count(*) INTO v_count FROM dimension_tech.modelos;
  IF v_count < 160 THEN RAISE EXCEPTION 'Falta la ampliación de modelos: %',v_count; END IF;

  SELECT count(*) INTO v_count FROM dimension_tech.productos;
  IF v_count < 35 THEN RAISE EXCEPTION 'Catálogo inicial de repuestos incompleto: %',v_count; END IF;

  SELECT count(*) INTO v_count FROM dimension_tech.productos_compatibilidades;
  IF v_count < 35 THEN RAISE EXCEPTION 'No se cargaron equivalencias iniciales suficientes: %',v_count; END IF;

  SELECT count(*) INTO v_count FROM dimension_tech.productos_compatibilidades;
  IF v_count < 65 THEN RAISE EXCEPTION 'Faltan equivalencias ampliadas de proveedores: %',v_count; END IF;

  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.productos p
    JOIN dimension_tech.productos_compatibilidades pc ON pc.producto_id=p.id
    JOIN dimension_tech.modelos m ON m.id=pc.modelo_id
    JOIN dimension_tech.marcas b ON b.id=m.marca_id
    WHERE p.sku='REP-MOD-REALME-C51-C53-N50'
      AND b.nombre='Realme' AND m.nombre='Note 50'
  ) THEN RAISE EXCEPTION 'Falta equivalencia Realme Note 50'; END IF;

  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.productos p
    JOIN dimension_tech.productos_compatibilidades pc ON pc.producto_id=p.id
    JOIN dimension_tech.modelos m ON m.id=pc.modelo_id
    JOIN dimension_tech.marcas b ON b.id=m.marca_id
    WHERE p.sku='REP-BAT-MOT-PC50-G14-G54'
      AND b.nombre='Motorola' AND m.nombre IN ('Moto G14','Moto G54')
  ) THEN RAISE EXCEPTION 'Falta equivalencia batería PC50 Motorola'; END IF;

  IF (SELECT count(*) FROM dimension_tech.productos
      WHERE sku IN ('REP-PIN-SAM-A10S-M15','REP-PIN-SAM-A10S-M16',
                    'REP-PIN-SAM-A20S-M12','REP-PIN-SAM-A20S-M14')) <> 4
  THEN RAISE EXCEPTION 'Las variantes M15/M16 y M12/M14 deben tener SKU separados'; END IF;

  IF EXISTS (SELECT 1 FROM dimension_tech.productos WHERE sku='REP-PIN-SAM-A10S' AND estado='activo')
  THEN RAISE EXCEPTION 'No debe quedar activa la placa A10s genérica que oculta las variantes M15/M16'; END IF;

  IF EXISTS (SELECT 1 FROM dimension_tech.productos_compatibilidades WHERE validado) THEN
    RAISE EXCEPTION 'Las compatibilidades importadas no deben marcarse como validadas automáticamente';
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.productos p
    JOIN dimension_tech.productos_compatibilidades pc ON pc.producto_id=p.id
    JOIN dimension_tech.modelos m ON m.id=pc.modelo_id
    JOIN dimension_tech.marcas b ON b.id=m.marca_id
    WHERE p.sku='REP-MOD-SAM-A02S-A03-A03S'
      AND b.nombre='Samsung' AND m.nombre='Galaxy A03'
  ) THEN RAISE EXCEPTION 'Falta equivalencia de módulo A03'; END IF;

  IF EXISTS (
    SELECT 1 FROM dimension_tech.productos p
    JOIN dimension_tech.productos_compatibilidades pc ON pc.producto_id=p.id
    JOIN dimension_tech.modelos m ON m.id=pc.modelo_id
    JOIN dimension_tech.marcas b ON b.id=m.marca_id
    WHERE p.sku='REP-MOD-SAM-A02S-A03-A03S'
      AND b.nombre='Samsung' AND m.nombre IN ('Galaxy A03 Core','Galaxy A04e')
  ) THEN RAISE EXCEPTION 'Equivalencia de módulo extendida incorrectamente a A03 Core/A04e'; END IF;

  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.productos_compatibilidades_fuentes
    WHERE proveedor_nombre='Wifix Argentina'
      AND url_fuente='https://www.wifixargentina.com.ar/placa-de-carga'
  ) THEN RAISE EXCEPTION 'No se registró la fuente del proveedor Wifix'; END IF;

  IF EXISTS (
    SELECT 1 FROM dimension_tech.productos
    WHERE sku LIKE 'REP-%' AND (costo_referencia_actual IS NOT NULL OR precio_venta_actual IS NOT NULL)
  ) THEN RAISE EXCEPTION 'No deben inventarse costos ni precios en el catálogo inicial'; END IF;
  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.vw_recepcion_repuestos_compatibles
    WHERE sku='REP-MOD-SAM-A02S-A03-A03S'
      AND marca='Samsung' AND modelo='Galaxy A03'
      AND compatibilidad_validada=false
      AND jsonb_array_length(fuentes)>0
  ) THEN RAISE EXCEPTION 'La vista de recepción no devuelve equivalencia, estado y fuente'; END IF;

  IF EXISTS (
    SELECT 1 FROM dimension_tech.vw_recepcion_repuestos_compatibles
    WHERE sku='REP-PIN-SAM-A10S'
  ) THEN RAISE EXCEPTION 'La vista de recepción expone SKU genérico inactivo A10s'; END IF;

  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.vw_recepcion_selector_modelos
    WHERE marca='Samsung' AND modelo='Galaxy A04e' AND codigo_fabricante='SM-A042'
  ) THEN RAISE EXCEPTION 'El selector de recepción no encuentra el código de modelo Samsung'; END IF;
  -- Las vistas de recepción deben respetar permisos del usuario invocante.
  IF NOT EXISTS (
    SELECT 1 FROM pg_class c
    JOIN pg_namespace n ON n.oid=c.relnamespace
    WHERE n.nspname='dimension_tech'
      AND c.relname='vw_recepcion_selector_modelos'
      AND c.reloptions @> ARRAY['security_invoker=true']
  ) OR NOT EXISTS (
    SELECT 1 FROM pg_class c
    JOIN pg_namespace n ON n.oid=c.relnamespace
    WHERE n.nspname='dimension_tech'
      AND c.relname='vw_recepcion_repuestos_compatibles'
      AND c.reloptions @> ARRAY['security_invoker=true']
  ) THEN
    RAISE EXCEPTION 'Las vistas de recepción deben usar security_invoker=true';
  END IF;

  -- Índices de consulta para selector, equivalencias y existencias.
  IF NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='dimension_tech' AND indexname='ix_productos_compatibilidades_modelo_producto')
     OR NOT EXISTS (SELECT 1 FROM pg_indexes WHERE schemaname='dimension_tech' AND indexname='ix_inventario_existencias_producto') THEN
    RAISE EXCEPTION 'Faltan índices para consultas de recepción e inventario';
  END IF;

  -- El selector debe incluir todos los modelos activos de marcas activas, sin perder variantes.
  IF (SELECT count(*) FROM dimension_tech.vw_recepcion_selector_modelos) <>
     (SELECT count(*) FROM dimension_tech.modelos m
      JOIN dimension_tech.marcas b ON b.id=m.marca_id
      WHERE m.estado='activo' AND b.estado='activo') THEN
    RAISE EXCEPTION 'El selector no devuelve exactamente los modelos activos';
  END IF;

  -- La existencia mostrada debe coincidir con el saldo agregado del inventario.
  IF EXISTS (
    SELECT 1
    FROM dimension_tech.vw_recepcion_repuestos_compatibles v
    WHERE v.stock_disponible_total <> COALESCE((
      SELECT sum(ie.cantidad_disponible)
      FROM dimension_tech.inventario_existencias ie
      WHERE ie.producto_id=v.producto_id
    ),0)::NUMERIC(18,4)
  ) THEN
    RAISE EXCEPTION 'El stock agregado de la vista no coincide con las existencias';
  END IF;

  -- Pruebas negativas de filtros: las vistas no deben exponer registros inactivos.
  UPDATE dimension_tech.modelos
     SET estado='inactivo'
   WHERE marca_id=(SELECT id FROM dimension_tech.marcas WHERE nombre='Samsung')
     AND nombre='Galaxy A04e';
  GET DIAGNOSTICS v_count = ROW_COUNT;
  IF v_count <> 1 THEN RAISE EXCEPTION 'La prueba requiere exactamente un modelo Samsung Galaxy A04e activo'; END IF;
  IF EXISTS (
    SELECT 1 FROM dimension_tech.vw_recepcion_selector_modelos
    WHERE marca='Samsung' AND modelo='Galaxy A04e'
  ) THEN
    RAISE EXCEPTION 'El selector expone un modelo inactivo';
  END IF;

  UPDATE dimension_tech.marcas SET estado='inactivo' WHERE nombre='Samsung';
  GET DIAGNOSTICS v_count = ROW_COUNT;
  IF v_count <> 1 THEN RAISE EXCEPTION 'La prueba requiere exactamente una marca Samsung activa'; END IF;
  IF EXISTS (
    SELECT 1 FROM dimension_tech.vw_recepcion_selector_modelos
    WHERE marca='Samsung'
  ) THEN
    RAISE EXCEPTION 'El selector expone modelos de una marca inactiva';
  END IF;

  UPDATE dimension_tech.productos SET estado='inactivo'
   WHERE sku='REP-MOD-SAM-A02S-A03-A03S';
  GET DIAGNOSTICS v_count = ROW_COUNT;
  IF v_count <> 1 THEN RAISE EXCEPTION 'La prueba requiere exactamente un producto de módulo A03 activo'; END IF;
  IF EXISTS (
    SELECT 1 FROM dimension_tech.vw_recepcion_repuestos_compatibles
    WHERE sku='REP-MOD-SAM-A02S-A03-A03S'
  ) THEN
    RAISE EXCEPTION 'La vista de repuestos expone un producto inactivo';
  END IF;

END $$;

-- Todos los cambios de las pruebas negativas se descartan.
ROLLBACK;
