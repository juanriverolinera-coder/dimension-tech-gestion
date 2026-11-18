-- Vincula cada reserva Point con el renglón exacto de venta para consumir/liberar sin ambigüedad.
BEGIN;

ALTER TABLE dimension_tech.inventario_reservas
    ADD COLUMN venta_detalle_id UUID
        REFERENCES dimension_tech.ventas_detalles(id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX uq_inventario_reservas_venta_detalle_activa
    ON dimension_tech.inventario_reservas(venta_detalle_id)
    WHERE venta_detalle_id IS NOT NULL AND estado = 'activa';

CREATE INDEX ix_inventario_reservas_venta_estado
    ON dimension_tech.inventario_reservas(venta_id, estado)
    WHERE venta_id IS NOT NULL;

COMMIT;
