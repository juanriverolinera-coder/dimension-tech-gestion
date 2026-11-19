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
        RAISE EXCEPTION 'La emisión no debe poder habilitarse en esta etapa';
    EXCEPTION WHEN check_violation THEN
        NULL;
    END;

    BEGIN
        UPDATE dimension_tech.arca_instalacion_configuracion
           SET ambiente = 'PRODUCCION'
         WHERE id = 1;
        RAISE EXCEPTION 'Producción no debe estar disponible en esta etapa';
    EXCEPTION WHEN check_violation THEN
        NULL;
    END;
END $$;

ROLLBACK;
