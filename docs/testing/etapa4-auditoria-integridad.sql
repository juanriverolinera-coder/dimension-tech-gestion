-- Auditoría de integridad financiera — Etapa 4
-- Solo lectura. Ejecutar sobre el esquema dimension_tech.
-- Cada consulta debe devolver cero filas. No modifica datos.

-- 1) Pagos a proveedores confirmados: una operación y un egreso de tesorería,
--    por el mismo importe y moneda.
SELECT pp.id AS proveedor_pago_id, pp.estado, pp.importe, pp.moneda,
       COUNT(DISTINCT op.id) AS operaciones,
       COUNT(DISTINCT tm.id) AS movimientos,
       COALESCE(SUM(tm.importe), 0) AS importe_tesoreria
  FROM dimension_tech.proveedor_pagos pp
  LEFT JOIN dimension_tech.operaciones_pago op
    ON op.id = pp.operacion_pago_id AND op.tipo_operacion = 'PAGO_PROVEEDOR'
  LEFT JOIN dimension_tech.tesoreria_movimientos tm
    ON tm.operacion_pago_id = op.id AND tm.tipo_movimiento = 'pago_proveedor'
 WHERE pp.estado = 'CONFIRMADO'
 GROUP BY pp.id, pp.estado, pp.importe, pp.moneda
HAVING COUNT(DISTINCT op.id) <> 1
    OR COUNT(DISTINCT tm.id) <> 1
    OR COALESCE(SUM(tm.importe), 0) <> pp.importe
    OR BOOL_OR(tm.sentido <> 'egreso' OR tm.moneda <> pp.moneda);

-- 2) Operaciones de pago de proveedor sin pago operativo asociado.
SELECT op.id, op.referencia_interna, op.estado
  FROM dimension_tech.operaciones_pago op
  LEFT JOIN dimension_tech.proveedor_pagos pp ON pp.operacion_pago_id = op.id
 WHERE op.tipo_operacion = 'PAGO_PROVEEDOR'
   AND pp.id IS NULL;

-- 3) Cobros de venta: cada operación confirmada debe tener un movimiento
--    de tesorería por el mismo importe y exactamente un vínculo de caja.
SELECT op.id, op.referencia_interna, op.importe,
       COUNT(DISTINCT tm.id) AS movimientos_tesoreria,
       COUNT(DISTINCT cm.id) AS movimientos_caja,
       COALESCE(SUM(tm.importe), 0) AS importe_tesoreria
  FROM dimension_tech.operaciones_pago op
  LEFT JOIN dimension_tech.tesoreria_movimientos tm
    ON tm.operacion_pago_id = op.id AND tm.tipo_movimiento = 'COBRO_VENTA'
  LEFT JOIN dimension_tech.caja_movimientos cm
    ON cm.tesoreria_movimiento_id = tm.id AND cm.tipo_movimiento = 'VENTA_PAGO'
 WHERE op.tipo_operacion = 'COBRO_VENTA' AND op.estado = 'CONFIRMADA'
 GROUP BY op.id, op.referencia_interna, op.importe
HAVING COUNT(DISTINCT tm.id) <> 1
    OR COUNT(DISTINCT cm.id) <> 1
    OR COALESCE(SUM(tm.importe), 0) <> op.importe
    OR BOOL_OR(tm.sentido <> 'ingreso' OR tm.moneda <> op.moneda);

-- 4) Artículos de ventas confirmadas que controlan stock: el detalle debe
--    apuntar a un movimiento de salida de igual cantidad.
SELECT vd.id AS venta_detalle_id, vd.venta_id, vd.cantidad,
       vd.movimiento_stock_id, im.cantidad AS cantidad_movida, im.sentido
  FROM dimension_tech.ventas_detalles vd
  JOIN dimension_tech.ventas v ON v.id = vd.venta_id
  JOIN dimension_tech.productos p ON p.id = vd.producto_id
  LEFT JOIN dimension_tech.inventario_movimientos im
    ON im.id = vd.movimiento_stock_id AND im.venta_detalle_id = vd.id
 WHERE v.estado = 'CONFIRMADA' AND p.controla_stock = true
   AND (im.id IS NULL OR im.cantidad <> vd.cantidad OR im.sentido <> 'salida');

-- 5) Facturas de proveedor validadas: exactamente un documento de deuda.
SELECT f.id AS factura_id, COUNT(d.id) AS documentos_deuda
  FROM dimension_tech.proveedor_facturas f
  LEFT JOIN dimension_tech.documentos_cuenta_corriente d
    ON d.proveedor_factura_id = f.id AND d.tipo = 'deuda_proveedor'
 WHERE f.estado_validacion = 'VALIDADA'
 GROUP BY f.id
HAVING COUNT(d.id) <> 1;

-- 6) Aplicaciones netas de pagos a proveedor: no pueden ser negativas ni
--    superar el importe solicitado/confirmado del pago.
SELECT pp.id AS proveedor_pago_id, pp.importe,
       COALESCE(SUM(CASE WHEN a.reversa_de_id IS NULL
                         THEN a.importe_aplicado
                         ELSE -original.importe_aplicado END), 0) AS aplicado_neto
  FROM dimension_tech.proveedor_pagos pp
  LEFT JOIN dimension_tech.proveedor_pagos_aplicaciones a
    ON a.proveedor_pago_id = pp.id
  LEFT JOIN dimension_tech.proveedor_pagos_aplicaciones original
    ON original.id = a.reversa_de_id
 GROUP BY pp.id, pp.importe
HAVING COALESCE(SUM(CASE WHEN a.reversa_de_id IS NULL
                         THEN a.importe_aplicado
                         ELSE -original.importe_aplicado END), 0) < 0
    OR COALESCE(SUM(CASE WHEN a.reversa_de_id IS NULL
                         THEN a.importe_aplicado
                         ELSE -original.importe_aplicado END), 0) > pp.importe;

-- 7) Conciliaciones cerradas: no deben conservar renglones sin conciliar.
SELECT c.id AS conciliacion_id, COUNT(d.id) FILTER (WHERE d.estado <> 'CONCILIADO') AS pendientes
  FROM dimension_tech.conciliaciones_bancarias c
  JOIN dimension_tech.conciliaciones_bancarias_detalles d ON d.conciliacion_id = c.id
 WHERE c.estado = 'CONCILIADA'
 GROUP BY c.id
HAVING COUNT(d.id) FILTER (WHERE d.estado <> 'CONCILIADO') > 0;
