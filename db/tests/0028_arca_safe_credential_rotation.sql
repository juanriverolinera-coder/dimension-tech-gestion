BEGIN;

DO $$
DECLARE
    active_cert VARCHAR(100) := 'jceks://sha256/' || repeat('a', 64);
    active_key VARCHAR(100) := 'jceks://sha256/' || repeat('b', 64);
    pending_cert VARCHAR(100) := 'jceks://sha256/' || repeat('c', 64);
    pending_key VARCHAR(100) := 'jceks://sha256/' || repeat('d', 64);
BEGIN
    INSERT INTO dimension_tech.arca_instalacion_configuracion (id)
    VALUES (1) ON CONFLICT (id) DO NOTHING;

    UPDATE dimension_tech.arca_instalacion_configuracion
       SET cuit_emisor = '20123456789', punto_venta = 1,
           certificado_secret_ref = active_cert,
           clave_privada_secret_ref = active_key,
           certificado_cuit = '20123456789',
           certificado_valido_hasta = now() + interval '30 days',
           certificado_verificado = TRUE, clave_verificada = TRUE,
           wsaa_verificado = TRUE, wsfev1_verificado = TRUE,
           estado = 'VERIFICADA', emision_habilitada = TRUE
     WHERE id = 1;

    UPDATE dimension_tech.arca_instalacion_configuracion
       SET certificado_pendiente_secret_ref = pending_cert,
           clave_privada_pendiente_secret_ref = pending_key,
           certificado_pendiente_numero_serie = 'rotation-test',
           certificado_pendiente_valido_desde = now(),
           certificado_pendiente_valido_hasta = now() + interval '60 days'
     WHERE id = 1;

    IF NOT EXISTS (
        SELECT 1 FROM dimension_tech.arca_instalacion_configuracion
         WHERE id = 1 AND certificado_secret_ref = active_cert
           AND clave_privada_secret_ref = active_key
           AND certificado_pendiente_secret_ref = pending_cert
           AND clave_privada_pendiente_secret_ref = pending_key
           AND emision_habilitada = TRUE
    ) THEN
        RAISE EXCEPTION 'La carga de una renovación no debe reemplazar las credenciales activas';
    END IF;

    BEGIN
        UPDATE dimension_tech.arca_instalacion_configuracion
           SET clave_privada_pendiente_secret_ref = NULL
         WHERE id = 1;
        RAISE EXCEPTION 'No se debe aceptar un par pendiente incompleto';
    EXCEPTION WHEN check_violation THEN
        NULL;
    END;

    BEGIN
        UPDATE dimension_tech.arca_instalacion_configuracion
           SET certificado_pendiente_secret_ref = 'PLAINTEXT_REFERENCE'
         WHERE id = 1;
        RAISE EXCEPTION 'Las referencias pendientes deben apuntar al vault JCEKS';
    EXCEPTION WHEN check_violation THEN
        NULL;
    END;

    INSERT INTO dimension_tech.arca_secretos_pendientes_limpieza (secret_ref)
    VALUES (active_cert), (active_key)
    ON CONFLICT (secret_ref) DO NOTHING;

    UPDATE dimension_tech.arca_instalacion_configuracion
       SET certificado_secret_ref = certificado_pendiente_secret_ref,
           clave_privada_secret_ref = clave_privada_pendiente_secret_ref,
           certificado_numero_serie = certificado_pendiente_numero_serie,
           certificado_valido_hasta = certificado_pendiente_valido_hasta,
           certificado_pendiente_secret_ref = NULL,
           clave_privada_pendiente_secret_ref = NULL,
           certificado_pendiente_numero_serie = NULL,
           certificado_pendiente_valido_desde = NULL,
           certificado_pendiente_valido_hasta = NULL,
           certificado_verificado = TRUE, clave_verificada = TRUE,
           wsaa_verificado = TRUE, wsfev1_verificado = TRUE,
           estado = 'VERIFICADA', emision_habilitada = FALSE
     WHERE id = 1;

    IF NOT EXISTS (
        SELECT 1 FROM dimension_tech.arca_instalacion_configuracion
         WHERE id = 1 AND certificado_secret_ref = pending_cert
           AND clave_privada_secret_ref = pending_key
           AND certificado_pendiente_secret_ref IS NULL
           AND clave_privada_pendiente_secret_ref IS NULL
           AND emision_habilitada = FALSE
    ) THEN
        RAISE EXCEPTION 'La promoción verificada debe activar el nuevo par y mantener bloqueada la emisión';
    END IF;

    IF (SELECT count(*) FROM dimension_tech.arca_secretos_pendientes_limpieza
         WHERE secret_ref IN (active_cert, active_key)) <> 2 THEN
        RAISE EXCEPTION 'Las credenciales anteriores deben quedar en cola de limpieza';
    END IF;
END $$;

ROLLBACK;
