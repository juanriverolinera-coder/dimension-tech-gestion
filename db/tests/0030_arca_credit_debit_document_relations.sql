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
