-- Configuración explícita de cuentas de tesorería por medio de pago, sucursal y moneda.
-- No contiene cuentas ni datos reales: se configura durante la instalación.
BEGIN;

CREATE TABLE dimension_tech.medios_pago_cuentas (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    medio_pago_id UUID NOT NULL REFERENCES dimension_tech.medios_pago(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    sucursal_id UUID NOT NULL REFERENCES dimension_tech.sucursales(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    cuenta_tesoreria_id UUID NOT NULL REFERENCES dimension_tech.tesoreria_cuentas(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    moneda CHAR(3) NOT NULL,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_medios_pago_cuentas_moneda CHECK (moneda ~ '^[A-Z]{3}$')
);

CREATE UNIQUE INDEX uq_medios_pago_cuentas_activa
    ON dimension_tech.medios_pago_cuentas(medio_pago_id, sucursal_id, moneda)
    WHERE activo = TRUE;

CREATE INDEX ix_medios_pago_cuentas_tesoreria
    ON dimension_tech.medios_pago_cuentas(cuenta_tesoreria_id);

COMMIT;
