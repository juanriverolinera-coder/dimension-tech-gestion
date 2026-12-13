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
ALTER TABLE dimension_tech.arca_instalacion_configuracion
    DROP CONSTRAINT IF EXISTS ck_arca_emision_solo_configuracion_verificada;
ALTER TABLE dimension_tech.arca_instalacion_configuracion
    ADD CONSTRAINT ck_arca_emision_solo_configuracion_verificada CHECK (NOT emision_habilitada OR (
        estado = 'VERIFICADA'
        AND certificado_secret_ref IS NOT NULL AND certificado_secret_ref LIKE 'jceks://sha256/%'
        AND clave_privada_secret_ref IS NOT NULL AND clave_privada_secret_ref LIKE 'jceks://sha256/%'
        AND cuit_emisor IS NOT NULL AND certificado_cuit IS NOT NULL AND certificado_cuit = cuit_emisor
        AND punto_venta IS NOT NULL AND certificado_valido_hasta IS NOT NULL
        AND certificado_verificado AND clave_verificada AND wsaa_verificado AND wsfev1_verificado
    ));
CREATE OR REPLACE FUNCTION dimension_tech.arca_exigir_verificacion_del_entorno()
RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.ambiente IS DISTINCT FROM OLD.ambiente AND
       (NEW.emision_habilitada OR NEW.certificado_verificado OR NEW.clave_verificada
        OR NEW.wsaa_verificado OR NEW.wsfev1_verificado) THEN
        RAISE EXCEPTION USING ERRCODE = '23514',
            MESSAGE = 'El entorno nuevo de ARCA requiere verificar las credenciales nuevamente';
    END IF;
    RETURN NEW;
END;
$$;
DROP TRIGGER IF EXISTS trg_arca_exigir_verificacion_del_entorno ON dimension_tech.arca_instalacion_configuracion;
CREATE TRIGGER trg_arca_exigir_verificacion_del_entorno
BEFORE UPDATE OF ambiente ON dimension_tech.arca_instalacion_configuracion
FOR EACH ROW EXECUTE FUNCTION dimension_tech.arca_exigir_verificacion_del_entorno();

COMMIT;
