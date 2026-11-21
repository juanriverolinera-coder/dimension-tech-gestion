-- DIMENSION TECH — registro de equipos físicos independiente de sus usuarios
BEGIN;

CREATE TABLE IF NOT EXISTS dimension_tech.dispositivos_terminales (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    identificador_hash BYTEA NOT NULL UNIQUE,
    nombre VARCHAR(100),
    plataforma VARCHAR(20) NOT NULL,
    confianza VARCHAR(16) NOT NULL,
    sucursal_id UUID NOT NULL REFERENCES dimension_tech.sucursales(id) ON DELETE RESTRICT,
    puesto_codigo VARCHAR(40) NOT NULL,
    asignado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    asignado_en TIMESTAMPTZ NOT NULL,
    registrado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    ultimo_acceso_en TIMESTAMPTZ,
    revocado_en TIMESTAMPTZ
);

ALTER TABLE dimension_tech.dispositivos_acceso
    ADD COLUMN IF NOT EXISTS terminal_id UUID REFERENCES dimension_tech.dispositivos_terminales(id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_dispositivos_terminales_sucursal_puesto
    ON dimension_tech.dispositivos_terminales(sucursal_id, puesto_codigo)
    WHERE revocado_en IS NULL;

CREATE INDEX IF NOT EXISTS idx_dispositivos_acceso_terminal_usuario
    ON dimension_tech.dispositivos_acceso(terminal_id, usuario_id)
    WHERE revocado_en IS NULL;

COMMIT;
