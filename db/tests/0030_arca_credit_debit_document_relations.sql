DO $$
DECLARE
    relation_table boolean;
    relation_fk_count integer;
    relation_trigger boolean;
    required_relation_trigger boolean;
    relation_unique boolean;
BEGIN
    SELECT to_regclass('dimension_tech.comprobantes_fiscales_relaciones') IS NOT NULL
      INTO relation_table;
    IF NOT relation_table THEN
        RAISE EXCEPTION 'Falta la tabla de relaciones entre comprobantes fiscales';
    END IF;

    SELECT count(*) INTO relation_fk_count
      FROM pg_constraint
     WHERE conrelid = 'dimension_tech.comprobantes_fiscales_relaciones'::regclass
       AND contype = 'f';
    IF relation_fk_count <> 2 THEN
        RAISE EXCEPTION 'Las relaciones deben tener FK al comprobante nuevo y al original';
    END IF;

    SELECT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid = 'dimension_tech.comprobantes_fiscales_relaciones'::regclass
           AND conname = 'uq_comprobante_fiscal_relacion'
           AND contype = 'u'
    ) INTO relation_unique;
    IF NOT relation_unique THEN
        RAISE EXCEPTION 'Falta la unicidad de la relación fiscal';
    END IF;

    SELECT EXISTS (
        SELECT 1 FROM pg_trigger
         WHERE tgrelid = 'dimension_tech.comprobantes_fiscales_relaciones'::regclass
           AND tgname = 'trg_validar_relacion_comprobante_fiscal'
           AND NOT tgisinternal
    ) INTO relation_trigger;
    IF NOT relation_trigger THEN
        RAISE EXCEPTION 'Falta la validación de comprobante original autorizado';
    END IF;

    SELECT EXISTS (
        SELECT 1 FROM pg_trigger
         WHERE tgrelid = 'dimension_tech.comprobantes_fiscales'::regclass
           AND tgname = 'trg_exigir_relacion_en_nota_fiscal'
           AND NOT tgisinternal AND tgdeferrable AND tginitdeferred
    ) INTO required_relation_trigger;
    IF NOT required_relation_trigger THEN
        RAISE EXCEPTION 'Las notas deben exigir al menos una relación al confirmar la transacción';
    END IF;
END $$;


-- Functional PostgreSQL coverage: authorized original, credit/debit notes,
-- invalid/duplicate relations, and deferred requirement for note associations.
BEGIN;
DO $$
DECLARE
    person_id UUID := gen_random_uuid();
    user_id UUID := gen_random_uuid();
    organization_id UUID := gen_random_uuid();
    configuration_id UUID := gen_random_uuid();
    fiscal_point_id UUID := gen_random_uuid();
    original_id UUID := gen_random_uuid();
    pending_original_id UUID := gen_random_uuid();
    credit_note_id UUID := gen_random_uuid();
    debit_note_id UUID := gen_random_uuid();
    missing_relation_note_id UUID := gen_random_uuid();
    rejected BOOLEAN := FALSE;
BEGIN
    INSERT INTO dimension_tech.personas
        (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento,
         estado, creado_en, actualizado_en)
    VALUES (person_id, 'Prueba', 'ARCA', 'DNI', '99000001', 'AR',
            'ACTIVA', now(), now());

    INSERT INTO dimension_tech.usuarios
        (id, persona_id, email_login, hash_credencial, estado, mfa_obligatorio,
         credencial_actualizada_en, creado_en)
    VALUES (user_id, person_id, 'arca-pg-test-' || user_id || '@invalid.test',
            'test-only-not-a-secret', 'ACTIVO', FALSE, now(), now());

    INSERT INTO dimension_tech.organizaciones
        (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
    VALUES (organization_id, 'Fixture ARCA PostgreSQL', 'SOCIEDAD', 'AR',
            'ACTIVA', now(), now());

    INSERT INTO dimension_tech.configuracion_fiscal
        (id, organizacion_id, cuit_emisor, regimen, ambiente, moneda_base,
         vigente_desde, estado, configurada_por, creada_en)
    VALUES (configuration_id, organization_id, '20111111112', 'GENERAL',
            'HOMOLOGACION', 'ARS', current_date - 1, 'ACTIVA', user_id, now());

    INSERT INTO dimension_tech.puntos_venta_fiscales
        (id, configuracion_fiscal_id, numero_punto_venta, modalidad, ambiente,
         vigente_desde, activo)
    VALUES (fiscal_point_id, configuration_id, 3, 'CAE', 'HOMOLOGACION',
            current_date - 1, TRUE);

    INSERT INTO dimension_tech.comprobantes_fiscales
        (id, configuracion_fiscal_id, punto_venta_fiscal_id, tipo_comprobante,
         numero_comprobante, fecha_emision, moneda, tipo_cambio, neto, exento,
         no_gravado, impuestos, total, estado, creado_en, autorizado_en)
    VALUES
        (original_id, configuration_id, fiscal_point_id, '1', 28,
         current_date, 'PES', 1, 100, 0, 0, 21, 121, 'AUTORIZADO', now(), now()),
        (pending_original_id, configuration_id, fiscal_point_id, '1', 29,
         current_date, 'PES', 1, 100, 0, 0, 21, 121, 'PENDIENTE', now(), NULL),
        (credit_note_id, configuration_id, fiscal_point_id, '8', 30,
         current_date, 'PES', 1, 100, 0, 0, 21, 121, 'PENDIENTE', now(), NULL),
        (debit_note_id, configuration_id, fiscal_point_id, '7', 31,
         current_date, 'PES', 1, 100, 0, 0, 21, 121, 'PENDIENTE', now(), NULL);

    INSERT INTO dimension_tech.comprobantes_fiscales_relaciones
        (comprobante_nuevo_id, comprobante_original_id, tipo_comprobante_original,
         punto_venta_original, numero_original)
    VALUES
        (credit_note_id, original_id, 1, 3, 28),
        (debit_note_id, original_id, 1, 3, 28);

    BEGIN
        INSERT INTO dimension_tech.comprobantes_fiscales_relaciones
            (comprobante_nuevo_id, comprobante_original_id, tipo_comprobante_original,
             punto_venta_original, numero_original)
        VALUES (credit_note_id, original_id, 1, 3, 28);
        RAISE EXCEPTION 'La relación duplicada debió ser rechazada';
    EXCEPTION WHEN unique_violation THEN
        NULL;
    END;

    BEGIN
        INSERT INTO dimension_tech.comprobantes_fiscales_relaciones
            (comprobante_nuevo_id, comprobante_original_id, tipo_comprobante_original,
             punto_venta_original, numero_original)
        VALUES (credit_note_id, pending_original_id, 1, 3, 29);
        RAISE EXCEPTION 'La relación con un original no autorizado debió ser rechazada';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM = 'La relación con un original no autorizado debió ser rechazada' THEN
            RAISE;
        END IF;
    END;

    BEGIN
        INSERT INTO dimension_tech.comprobantes_fiscales
            (id, configuracion_fiscal_id, punto_venta_fiscal_id, tipo_comprobante,
             numero_comprobante, fecha_emision, moneda, tipo_cambio, neto, exento,
             no_gravado, impuestos, total, estado, creado_en)
        VALUES (missing_relation_note_id, configuration_id, fiscal_point_id, '8', 32,
                current_date, 'PES', 1, 100, 0, 0, 21, 121, 'PENDIENTE', now());
        SET CONSTRAINTS ALL IMMEDIATE;
    EXCEPTION WHEN raise_exception THEN
        rejected := TRUE;
    END;
    IF NOT rejected THEN
        RAISE EXCEPTION 'La nota sin comprobante asociado debió ser rechazada al validar la transacción';
    END IF;
END $$;
SET CONSTRAINTS ALL IMMEDIATE;
ROLLBACK;
