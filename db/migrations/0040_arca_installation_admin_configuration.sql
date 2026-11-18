BEGIN;

-- One row per installed database. A separate deployment/database gets its own
-- isolated fiscal configuration and independent secret references.
CREATE TABLE IF NOT EXISTS dimension_tech.arca_instalacion_configuracion (
    id SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    cuit_emisor VARCHAR(11),
    razon_social VARCHAR(160),
    condicion_iva VARCHAR(40),
    punto_venta INTEGER,
    domicilio_fiscal VARCHAR(240),
    ambiente VARCHAR(20) NOT NULL DEFAULT 'HOMOLOGACION'
        CHECK (ambiente = 'HOMOLOGACION'),
    certificado_secret_ref VARCHAR(100) UNIQUE,
    clave_privada_secret_ref VARCHAR(100) UNIQUE,
    certificado_numero_serie VARCHAR(160),
    certificado_valido_desde TIMESTAMPTZ,
    certificado_valido_hasta TIMESTAMPTZ,
    certificado_cuit VARCHAR(11),
    certificado_verificado BOOLEAN NOT NULL DEFAULT FALSE,
    clave_verificada BOOLEAN NOT NULL DEFAULT FALSE,
    wsaa_verificado BOOLEAN NOT NULL DEFAULT FALSE,
    wsfev1_verificado BOOLEAN NOT NULL DEFAULT FALSE,
    estado VARCHAR(24) NOT NULL DEFAULT 'INCOMPLETA'
        CHECK (estado IN ('INCOMPLETA','PENDIENTE_VERIFICACION','ERROR','VERIFICADA','DESHABILITADA')),
    emision_habilitada BOOLEAN NOT NULL DEFAULT FALSE,
    ultima_verificacion_en TIMESTAMPTZ,
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_arca_cuit_formato CHECK (cuit_emisor IS NULL OR cuit_emisor ~ '^[0-9]{11}$'),
    CONSTRAINT ck_arca_cert_cuit_formato CHECK (certificado_cuit IS NULL OR certificado_cuit ~ '^[0-9]{11}$'),
    CONSTRAINT ck_arca_punto_venta CHECK (punto_venta IS NULL OR punto_venta BETWEEN 1 AND 99998),
    CONSTRAINT ck_arca_secret_refs_pair CHECK (
        (certificado_secret_ref IS NULL AND clave_privada_secret_ref IS NULL)
        OR (certificado_secret_ref IS NOT NULL AND clave_privada_secret_ref IS NOT NULL)
    )
);

CREATE TABLE IF NOT EXISTS dimension_tech.arca_configuracion_auditoria (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    evento VARCHAR(40) NOT NULL,
    resultado VARCHAR(24) NOT NULL,
    codigo_correlacion UUID NOT NULL,
    detalle_saneado VARCHAR(240),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS ix_arca_configuracion_auditoria_fecha
    ON dimension_tech.arca_configuracion_auditoria (creado_en DESC);

ALTER TABLE dimension_tech.arca_instalacion_configuracion
    ADD CONSTRAINT ck_arca_emision_solo_configuracion_verificada
    CHECK (NOT emision_habilitada OR (
        ambiente = 'HOMOLOGACION'
        AND estado = 'VERIFICADA'
        AND certificado_secret_ref LIKE 'jceks://sha256/%'
        AND clave_privada_secret_ref LIKE 'jceks://sha256/%'
        AND cuit_emisor IS NOT NULL
        AND certificado_cuit IS NOT NULL
        AND punto_venta IS NOT NULL
        AND certificado_verificado = TRUE
        AND clave_verificada = TRUE
        AND wsaa_verificado = TRUE
        AND wsfev1_verificado = TRUE
        AND certificado_cuit = cuit_emisor
        AND certificado_valido_hasta IS NOT NULL
    ));

COMMIT;
