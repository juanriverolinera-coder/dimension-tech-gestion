BEGIN;

DO $$
DECLARE
    row_count INTEGER;
BEGIN
    IF to_regclass('dimension_tech.arca_instalacion_configuracion') IS NULL THEN
        RAISE EXCEPTION 'Falta la configuración administrativa de ARCA';
    END IF;
    IF to_regclass('dimension_tech.arca_configuracion_auditoria') IS NULL THEN
        RAISE EXCEPTION 'Falta la auditoría de configuración de ARCA';
    END IF;

    INSERT INTO dimension_tech.arca_instalacion_configuracion (id)
    VALUES (1)
    ON CONFLICT (id) DO NOTHING;

    SELECT count(*) INTO row_count
      FROM dimension_tech.arca_instalacion_configuracion
     WHERE id = 1
       AND ambiente = 'HOMOLOGACION'
       AND emision_habilitada = FALSE
       AND estado = 'INCOMPLETA';

    IF row_count <> 1 THEN
        RAISE EXCEPTION 'La configuración inicial debe permanecer en homologación y con emisión bloqueada';
    END IF;

    BEGIN
        UPDATE dimension_tech.arca_instalacion_configuracion
           SET emision_habilitada = TRUE
         WHERE id = 1;
        RAISE EXCEPTION 'La emisión no debe poder habilitarse sin verificaciones';
    EXCEPTION WHEN check_violation THEN
        NULL;
    END;

    UPDATE dimension_tech.arca_instalacion_configuracion
       SET cuit_emisor = '20123456789', punto_venta = 1,
           certificado_secret_ref = 'jceks://sha256/' || repeat('a', 64),
           clave_privada_secret_ref = 'jceks://sha256/' || repeat('b', 64),
           certificado_valido_hasta = now() + interval '30 days',
           certificado_cuit = '20123456789',
           certificado_verificado = TRUE, clave_verificada = TRUE,
           wsaa_verificado = TRUE, wsfev1_verificado = TRUE,
           estado = 'VERIFICADA'
     WHERE id = 1;

    UPDATE dimension_tech.arca_instalacion_configuracion
       SET emision_habilitada = TRUE
     WHERE id = 1;

    IF NOT EXISTS (SELECT 1 FROM dimension_tech.arca_instalacion_configuracion
                    WHERE id = 1 AND emision_habilitada = TRUE) THEN
        RAISE EXCEPTION 'La emisión de homologación debería poder habilitarse tras verificar todo';
    END IF;

    BEGIN
        UPDATE dimension_tech.arca_instalacion_configuracion
           SET ambiente = 'PRODUCCION'
         WHERE id = 1;
        RAISE EXCEPTION 'El cambio de entorno no debe reutilizar la habilitación de homologación';
    EXCEPTION WHEN check_violation THEN
        NULL;
    END;
    UPDATE dimension_tech.arca_instalacion_configuracion
       SET ambiente = 'PRODUCCION', emision_habilitada = FALSE,
           certificado_verificado = FALSE, clave_verificada = FALSE,
           wsaa_verificado = FALSE, wsfev1_verificado = FALSE,
           estado = 'PENDIENTE_VERIFICACION'
     WHERE id = 1;

    BEGIN
        UPDATE dimension_tech.arca_instalacion_configuracion
           SET emision_habilitada = TRUE
         WHERE id = 1;
        RAISE EXCEPTION 'Producción debe exigir verificación propia antes de activar la emisión';
    EXCEPTION WHEN check_violation THEN
        NULL;
    END;

    UPDATE dimension_tech.arca_instalacion_configuracion
       SET estado = 'VERIFICADA', certificado_verificado = TRUE, clave_verificada = TRUE,
           wsaa_verificado = TRUE, wsfev1_verificado = TRUE, emision_habilitada = TRUE
     WHERE id = 1;

    IF NOT EXISTS (SELECT 1 FROM dimension_tech.arca_instalacion_configuracion
                    WHERE id = 1 AND ambiente = 'PRODUCCION' AND emision_habilitada) THEN
        RAISE EXCEPTION 'La emisión en producción debe poder habilitarse con verificaciones vigentes';
    END IF;
END $$;

ROLLBACK;
