-- Dimensión Tech — conciliación de necesidades canceladas de repuestos.
-- Liberar una reserva porque dejó de necesitarse no crea un faltante ni una compra.
BEGIN;

ALTER TABLE dimension_tech.orden_repuestos
    ADD COLUMN cantidad_cancelada NUMERIC(18,4) NOT NULL DEFAULT 0;

ALTER TABLE dimension_tech.orden_repuestos
    DROP CONSTRAINT ck_orden_repuestos_cantidades;

ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT ck_orden_repuestos_cantidades CHECK (
        cantidad_requerida > 0
        AND cantidad_disponible_snapshot >= 0
        AND cantidad_reservada >= 0
        AND cantidad_consumida >= 0
        AND cantidad_faltante >= 0
        AND cantidad_cancelada >= 0
        AND cantidad_reservada + cantidad_consumida + cantidad_faltante + cantidad_cancelada
            = cantidad_requerida
    );

COMMIT;
