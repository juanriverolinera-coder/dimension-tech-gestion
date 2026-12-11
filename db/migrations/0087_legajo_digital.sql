BEGIN;

CREATE TABLE dimension_tech.rrhh_fichas_base (
    empleado_id UUID PRIMARY KEY REFERENCES dimension_tech.empleados(id),
    datos JSONB NOT NULL CHECK (jsonb_typeof(datos) = 'object'),
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE dimension_tech.rrhh_adjuntos
    ADD COLUMN carpeta VARCHAR(24) CHECK (carpeta IN ('INGRESO', 'DESARROLLO', 'EGRESO')),
    ADD COLUMN clase_documental VARCHAR(100),
    ADD COLUMN fecha_documento DATE,
    ADD CONSTRAINT ck_rrhh_adjunto_cronologico
        CHECK (num_nonnulls(carpeta, clase_documental, fecha_documento) IN (0, 3));

COMMIT;
