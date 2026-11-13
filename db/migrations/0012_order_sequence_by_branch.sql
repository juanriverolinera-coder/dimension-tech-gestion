-- DIMENSION TECH — numeración de órdenes por sucursal y año
-- Corrige el alcance del índice: cada sucursal mantiene su propia secuencia anual.
BEGIN;

DROP INDEX IF EXISTS dimension_tech.uq_ordenes_anio_secuencia;

CREATE UNIQUE INDEX IF NOT EXISTS uq_ordenes_sucursal_anio_secuencia
    ON dimension_tech.ordenes (sucursal_id, anio, secuencia_anual);

COMMIT;
