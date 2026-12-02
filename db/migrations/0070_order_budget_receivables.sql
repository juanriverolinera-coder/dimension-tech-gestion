-- Crea la cuenta por cobrar para presupuestos de reparación ya autorizados.
-- Un pedido puede tener una sola deuda activa; las revisiones sin cobros anulan la anterior.
BEGIN;

INSERT INTO dimension_tech.documentos_cuenta_corriente
    (id, tipo, cliente_id, orden_id, numero_documento, creado_por,
     fecha_emision, importe_original, moneda, estado, creado_en)
SELECT gen_random_uuid(),
       'deuda_cliente',
       o.cliente_id,
       o.id,
       'ORD-' || substr(replace(v.id::text, '-', ''), 1, 28),
       p.creado_por,
       (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date,
       v.total,
       v.moneda,
       'pendiente',
       now()
  FROM dimension_tech.presupuestos p
  JOIN dimension_tech.presupuesto_versiones v ON v.id = p.version_actual_id
  JOIN dimension_tech.ordenes o ON o.id = p.orden_id
 WHERE p.estado = 'AUTORIZADO'
   AND v.total > 0
   AND NOT EXISTS (
       SELECT 1
         FROM dimension_tech.documentos_cuenta_corriente d
        WHERE d.orden_id = o.id
          AND d.tipo = 'deuda_cliente'
          AND lower(d.estado) <> 'anulado'
   );

DO $preflight$
BEGIN
    IF EXISTS (
        SELECT orden_id
          FROM dimension_tech.documentos_cuenta_corriente
         WHERE tipo = 'deuda_cliente'
           AND orden_id IS NOT NULL
           AND lower(estado) <> 'anulado'
         GROUP BY orden_id
        HAVING count(*) > 1
    ) THEN
        RAISE EXCEPTION 'Hay órdenes con más de una deuda activa; reconciliar los documentos antes de aplicar 0070';
    END IF;
END;
$preflight$;

CREATE UNIQUE INDEX uq_documentos_cc_deuda_activa_por_orden
    ON dimension_tech.documentos_cuenta_corriente (orden_id)
    WHERE tipo = 'deuda_cliente'
      AND orden_id IS NOT NULL
      AND lower(estado) <> 'anulado';

COMMIT;
