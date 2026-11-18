BEGIN;

ALTER TABLE dimension_tech.arca_instalacion_configuracion
    ADD COLUMN IF NOT EXISTS certificado_pendiente_secret_ref VARCHAR(100),
    ADD COLUMN IF NOT EXISTS clave_privada_pendiente_secret_ref VARCHAR(100),
    ADD COLUMN IF NOT EXISTS certificado_pendiente_numero_serie VARCHAR(160),
    ADD COLUMN IF NOT EXISTS certificado_pendiente_valido_desde TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS certificado_pendiente_valido_hasta TIMESTAMPTZ;

ALTER TABLE dimension_tech.arca_instalacion_configuracion
    ADD CONSTRAINT ck_arca_pending_secret_refs_pair CHECK (
        (certificado_pendiente_secret_ref IS NULL AND clave_privada_pendiente_secret_ref IS NULL)
        OR (certificado_pendiente_secret_ref IS NOT NULL AND clave_privada_pendiente_secret_ref IS NOT NULL)
    );

ALTER TABLE dimension_tech.arca_instalacion_configuracion
    ADD CONSTRAINT ck_arca_emision_sin_renovacion_pendiente
    CHECK (NOT emision_habilitada OR (
        certificado_pendiente_secret_ref IS NULL
        AND clave_privada_pendiente_secret_ref IS NULL
    ));

CREATE TABLE IF NOT EXISTS dimension_tech.arca_secretos_pendientes_limpieza (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    secret_ref VARCHAR(100) NOT NULL UNIQUE,
    intentos INTEGER NOT NULL DEFAULT 0 CHECK (intentos >= 0),
    ultimo_error VARCHAR(160),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    ultimo_intento_en TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS ix_arca_secretos_limpieza_creado
    ON dimension_tech.arca_secretos_pendientes_limpieza (creado_en);

COMMIT;
