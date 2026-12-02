-- Vincula cada resolución de cuarentena con el movimiento que la materializa.
BEGIN;

ALTER TABLE dimension_tech.inventario_devoluciones
    ADD COLUMN movimiento_resolucion_id UUID
    REFERENCES dimension_tech.inventario_movimientos(id) ON DELETE RESTRICT;

COMMIT;
