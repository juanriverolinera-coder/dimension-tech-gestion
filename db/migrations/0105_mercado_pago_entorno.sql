BEGIN;
ALTER TABLE dimension_tech.mercado_pago_instalacion
    ADD COLUMN IF NOT EXISTS ambiente varchar(12) NOT NULL DEFAULT 'sandbox';
ALTER TABLE dimension_tech.mercado_pago_instalacion
    DROP CONSTRAINT IF EXISTS ck_mercado_pago_instalacion_ambiente;
ALTER TABLE dimension_tech.mercado_pago_instalacion
    ADD CONSTRAINT ck_mercado_pago_instalacion_ambiente CHECK (ambiente IN ('sandbox','production'));
COMMIT;
