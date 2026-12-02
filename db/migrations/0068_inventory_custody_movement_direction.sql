-- Dimensión Tech — admite el sentido consumo para movimientos de custodia.
-- La restricción de tipo, sentido y origen limita su uso a consumo_custodia.

BEGIN;

ALTER TABLE dimension_tech.inventario_movimientos
    DROP CONSTRAINT ck_movimiento_inventario_cantidad_sentido;

ALTER TABLE dimension_tech.inventario_movimientos
    ADD CONSTRAINT ck_movimiento_inventario_cantidad_sentido
    CHECK (
        cantidad > 0
        AND sentido IN ('entrada', 'salida', 'consumo')
    );

COMMIT;
