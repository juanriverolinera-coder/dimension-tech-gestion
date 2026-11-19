DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema='dimension_tech'
           AND table_name='webhook_eventos'
           AND column_name='request_id'
    ) THEN RAISE EXCEPTION 'Falta request_id en inbox de webhooks'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema='dimension_tech'
           AND table_name='webhook_eventos'
           AND column_name='proximo_intento_en'
    ) THEN RAISE EXCEPTION 'Falta programación de reintentos del inbox'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema='dimension_tech'
           AND table_name='webhook_eventos'
           AND column_name='payload_hash'
    ) THEN RAISE EXCEPTION 'Falta hash de integridad del payload'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid='dimension_tech.webhook_eventos'::regclass
           AND conname='ck_webhook_eventos_intentos_no_negativos'
    ) THEN RAISE EXCEPTION 'Falta control de intentos no negativos'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid='dimension_tech.webhook_eventos'::regclass
           AND conname='ck_webhook_eventos_payload_hash'
    ) THEN RAISE EXCEPTION 'Falta validación del hash del payload'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
         WHERE schemaname='dimension_tech'
           AND indexname='ix_webhook_eventos_reintento'
    ) THEN RAISE EXCEPTION 'Falta índice de reintentos del inbox'; END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
         WHERE schemaname='dimension_tech'
           AND indexname='ix_webhook_eventos_bloqueo'
    ) THEN RAISE EXCEPTION 'Falta índice de bloqueos temporales del inbox'; END IF;
END $$;
