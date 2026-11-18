DO $$
BEGIN
    IF to_regclass('dimension_tech.mercadopago_reportes_liquidacion') IS NULL THEN
        RAISE EXCEPTION 'Falta cabecera de reportes de liquidación Mercado Pago';
    END IF;
    IF to_regclass('dimension_tech.mercadopago_liquidacion_detalles') IS NULL THEN
        RAISE EXCEPTION 'Faltan detalles de liquidación Mercado Pago';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes WHERE schemaname='dimension_tech'
         AND indexname='uq_mp_reporte_cuenta_referencia'
    ) THEN RAISE EXCEPTION 'Falta deduplicación por reporte y cuenta'; END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes WHERE schemaname='dimension_tech'
         AND indexname='uq_mp_reporte_cuenta_hash'
    ) THEN RAISE EXCEPTION 'Falta deduplicación por contenido del reporte'; END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes WHERE schemaname='dimension_tech'
         AND indexname='ix_mp_liquidacion_detalle_operacion'
    ) THEN RAISE EXCEPTION 'Falta índice de conciliación por operación'; END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid='dimension_tech.mercadopago_reportes_liquidacion'::regclass
           AND conname='mercadopago_reportes_liquidacion_ambiente_check'
    ) THEN RAISE EXCEPTION 'Los reportes deben quedar limitados a sandbox'; END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid='dimension_tech.mercadopago_liquidacion_detalles'::regclass
           AND conname='uq_mp_liquidacion_linea'
    ) THEN RAISE EXCEPTION 'Falta unicidad de línea importada'; END IF;
END $$;
