-- Habilita la resolución explícita de baja para unidades en cuarentena.
BEGIN;

ALTER TABLE dimension_tech.inventario_devoluciones
    DROP CONSTRAINT ck_inventario_devoluciones_resolucion;

ALTER TABLE dimension_tech.inventario_devoluciones
    ADD CONSTRAINT ck_inventario_devoluciones_resolucion
    CHECK (resolucion IS NULL OR resolucion IN
        ('reemplazo', 'credito', 'reintegro', 'reparacion', 'rechazo', 'baja'));

COMMIT;
