BEGIN;
CREATE TABLE IF NOT EXISTS dimension_tech.mercado_pago_instalacion (
    id smallint PRIMARY KEY CHECK (id = 1),
    acceso_ref varchar(128) NOT NULL,
    publica_ref varchar(128) NOT NULL,
    cuenta_externa_ref varchar(128),
    verificada_en timestamptz,
    habilitada boolean NOT NULL DEFAULT false,
    CHECK (NOT habilitada OR (cuenta_externa_ref IS NOT NULL AND verificada_en IS NOT NULL))
);
ALTER TABLE dimension_tech.arca_instalacion_configuracion
    DROP CONSTRAINT IF EXISTS arca_instalacion_configuracion_ambiente_check;
ALTER TABLE dimension_tech.arca_instalacion_configuracion
    ADD CONSTRAINT arca_instalacion_configuracion_ambiente_check CHECK (ambiente IN ('HOMOLOGACION','PRODUCCION'));
COMMIT;
