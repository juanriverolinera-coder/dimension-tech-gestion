-- Integridad para la asignación administrativa de terminales Point a cajas.
-- Una terminal activa solo puede pertenecer a una caja y cada caja admite una terminal activa.
BEGIN;

CREATE UNIQUE INDEX uq_point_terminal_caja_activa
    ON dimension_tech.integraciones_terminales(caja_id)
    WHERE activo = true;

CREATE UNIQUE INDEX uq_point_terminal_externa_activa
    ON dimension_tech.integraciones_terminales(configuracion_integracion_id, terminal_id_externo)
    WHERE activo = true;

CREATE INDEX ix_point_terminal_sucursal_caja
    ON dimension_tech.integraciones_terminales(sucursal_id, caja_id, activo);

COMMIT;
