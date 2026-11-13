-- Dimensión Tech — imputación de caja por medio de pago para arqueo por método.
BEGIN;

ALTER TABLE dimension_tech.caja_movimientos
  ADD COLUMN medio_pago_id UUID;

UPDATE dimension_tech.caja_movimientos cm
   SET medio_pago_id = op.medio_pago_id
  FROM dimension_tech.tesoreria_movimientos tm
  JOIN dimension_tech.operaciones_pago op ON op.id = tm.operacion_pago_id
 WHERE cm.tesoreria_movimiento_id = tm.id
   AND op.medio_pago_id IS NOT NULL;

UPDATE dimension_tech.caja_movimientos cm
   SET medio_pago_id = mp.id
  FROM dimension_tech.medios_pago mp
 WHERE cm.medio_pago_id IS NULL AND mp.codigo = 'EFECTIVO';

ALTER TABLE dimension_tech.caja_movimientos
  ADD CONSTRAINT fk_caja_movimientos_medio_pago
  FOREIGN KEY (medio_pago_id) REFERENCES dimension_tech.medios_pago(id)
  ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE INDEX ix_caja_movimientos_sesion_medio
  ON dimension_tech.caja_movimientos (caja_sesion_id, medio_pago_id);

CREATE UNIQUE INDEX uq_caja_cierres_detalle_medio
  ON dimension_tech.caja_cierres_detalles (cierre_id, moneda, medio_pago_id);

COMMIT;
