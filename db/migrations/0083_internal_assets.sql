BEGIN;

CREATE TABLE dimension_tech.internal_assets (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    branch_id UUID NOT NULL REFERENCES dimension_tech.sucursales(id),
    code VARCHAR(40) NOT NULL,
    name VARCHAR(120) NOT NULL,
    category VARCHAR(24) NOT NULL CHECK (category IN ('MOBILIARIO', 'EQUIPO_PERSONAL', 'OTRO')),
    created_by UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (branch_id, code)
);

COMMIT;
