DO $$
BEGIN
    IF to_regclass('dimension_tech.arca_recuperaciones') IS NULL THEN
        RAISE EXCEPTION 'Falta dimension_tech.arca_recuperaciones';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'arca_recuperaciones'
           AND column_name = 'comprobante_fiscal_id'
    ) OR NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'arca_recuperaciones'
           AND column_name = 'lease_token'
    ) OR NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'arca_recuperaciones'
           AND column_name = 'intentos'
    ) OR NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'arca_recuperaciones'
           AND column_name = 'proximo_intento_en'
    ) THEN
        RAISE EXCEPTION 'El coordinador de recuperación ARCA no tiene los campos persistentes requeridos';
    END IF;
END $$;
