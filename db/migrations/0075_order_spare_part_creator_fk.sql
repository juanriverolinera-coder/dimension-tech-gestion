-- El actor creador de una necesidad de repuestos debe ser una cuenta histórica existente.
-- Las cuentas se dan de baja lógicamente; no se elimina el usuario que originó la operación.
BEGIN;

DO $preflight$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM dimension_tech.orden_repuestos r
          LEFT JOIN dimension_tech.usuarios u ON u.id = r.creado_por
         WHERE u.id IS NULL
    ) THEN
        RAISE EXCEPTION 'Hay necesidades de repuestos con creado_por sin usuario asociado; reconciliar antes de agregar la FK';
    END IF;
END;
$preflight$;

ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT fk_orden_repuestos_creado_por
    FOREIGN KEY (creado_por)
    REFERENCES dimension_tech.usuarios(id)
    ON UPDATE RESTRICT
    ON DELETE RESTRICT;

CREATE INDEX ix_orden_repuestos_creado_por
    ON dimension_tech.orden_repuestos(creado_por);

COMMENT ON COLUMN dimension_tech.orden_repuestos.creado_por
    IS 'Usuario creador; la cuenta puede desactivarse lógicamente, pero se conserva la referencia histórica.';

COMMIT;
