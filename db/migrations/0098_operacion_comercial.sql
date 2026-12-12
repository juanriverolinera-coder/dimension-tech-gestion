BEGIN;

ALTER TABLE dimension_tech.productos
    ADD COLUMN IF NOT EXISTS foto_tipo VARCHAR(16)
    CHECK (foto_tipo IN ('image/jpeg', 'image/png', 'image/webp')),
    ADD COLUMN IF NOT EXISTS foto_version UUID;

CREATE TABLE IF NOT EXISTS dimension_tech.asignacion_puestos_adicionales (
    asignacion_id UUID NOT NULL REFERENCES dimension_tech.asignaciones_laborales(id) ON DELETE CASCADE,
    puesto_id UUID NOT NULL REFERENCES dimension_tech.puestos(id),
    asignado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    asignado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (asignacion_id, puesto_id)
);

COMMIT;
