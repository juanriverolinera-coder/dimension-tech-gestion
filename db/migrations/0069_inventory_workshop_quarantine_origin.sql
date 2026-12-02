-- Dimensión Tech — permite vincular la cuarentena de taller
-- tanto con la orden/intervención como con su registro de cuarentena.

BEGIN;

ALTER TABLE dimension_tech.inventario_movimientos
    DROP CONSTRAINT ck_movimiento_inventario_un_origen;

ALTER TABLE dimension_tech.inventario_movimientos
    ADD CONSTRAINT ck_movimiento_inventario_un_origen
    CHECK (
        num_nonnulls(
            orden_id,
            venta_detalle_id,
            compra_recepcion_detalle_id,
            inventario_devolucion_id
        ) <= 1
        OR (
            tipo_movimiento = 'cuarentena_taller'
            AND sentido = 'entrada'
            AND custodia_id IS NOT NULL
            AND ubicacion_id IS NOT NULL
            AND orden_id IS NOT NULL
            AND intervencion_id IS NOT NULL
            AND inventario_devolucion_id IS NOT NULL
            AND venta_detalle_id IS NULL
            AND compra_recepcion_detalle_id IS NULL
        )
    );

COMMIT;
