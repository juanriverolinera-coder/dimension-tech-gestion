-- Valida el mapeo de medios de pago a cuentas de tesorería sin incluir datos reales.
DO $$
BEGIN
    IF to_regclass('dimension_tech.medios_pago_cuentas') IS NULL THEN
        RAISE EXCEPTION 'Falta medios_pago_cuentas';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conrelid = 'dimension_tech.medios_pago_cuentas'::regclass
           AND conname = 'ck_medios_pago_cuentas_moneda'
    ) THEN
        RAISE EXCEPTION 'Falta validación de moneda para cuenta por medio de pago';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
         WHERE schemaname = 'dimension_tech'
           AND indexname = 'uq_medios_pago_cuentas_activa'
    ) THEN
        RAISE EXCEPTION 'Falta unicidad de configuración activa por sucursal/medio/moneda';
    END IF;
END $$;
