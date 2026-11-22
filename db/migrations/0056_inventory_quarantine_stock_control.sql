-- Aislamiento físico y contable de productos recibidos en cuarentena.
BEGIN;

CREATE UNIQUE INDEX uq_depositos_cuarentena_por_sucursal
    ON dimension_tech.depositos (sucursal_id)
    WHERE upper(tipo) = 'CUARENTENA';

ALTER TABLE dimension_tech.depositos
    ADD CONSTRAINT ck_deposito_cuarentena_no_vendible
    CHECK (upper(tipo) <> 'CUARENTENA' OR permite_venta = false);

ALTER TABLE dimension_tech.inventario_devoluciones
    ADD COLUMN evaluado_por UUID REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    ADD COLUMN evaluado_en TIMESTAMPTZ,
    ADD COLUMN observaciones_evaluacion TEXT,
    ADD COLUMN resuelto_por UUID REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    ADD COLUMN motivo_resolucion TEXT;

ALTER TABLE dimension_tech.inventario_devoluciones
    ADD CONSTRAINT ck_inventario_devolucion_evaluacion_completa
    CHECK (
        (evaluado_por IS NULL AND evaluado_en IS NULL)
        OR
        (evaluado_por IS NOT NULL AND evaluado_en IS NOT NULL
         AND NULLIF(btrim(observaciones_evaluacion), '') IS NOT NULL)
    );

ALTER TABLE dimension_tech.inventario_devoluciones
    ADD CONSTRAINT ck_inventario_devolucion_resolucion_auditada
    CHECK (
        (resuelto_por IS NULL AND motivo_resolucion IS NULL)
        OR
        (resuelto_por IS NOT NULL AND NULLIF(btrim(motivo_resolucion), '') IS NOT NULL)
    );

COMMIT;
