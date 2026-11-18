-- Tariff catalog integrity. Does not create monetary values or overwrite tariff versions.
BEGIN;

-- Normalize legacy defaults before enforcing a single default modality.
WITH chosen AS (
    SELECT id
      FROM dimension_tech.tarifas
     WHERE es_predeterminada = true
     ORDER BY CASE codigo WHEN 'TALLER_LOCAL' THEN 0 WHEN 'TALLER' THEN 1 ELSE 2 END,
              creada_en, id
     LIMIT 1
)
UPDATE dimension_tech.tarifas t
   SET es_predeterminada = COALESCE(t.id = (SELECT id FROM chosen), false);

CREATE UNIQUE INDEX IF NOT EXISTS uq_tarifas_unica_predeterminada
    ON dimension_tech.tarifas (es_predeterminada)
    WHERE es_predeterminada = true;

UPDATE dimension_tech.tarifas_versiones SET moneda = upper(trim(moneda));

ALTER TABLE dimension_tech.tarifas_versiones
    ADD CONSTRAINT ck_tarifas_versiones_moneda_iso
    CHECK (moneda ~ '^[A-Z]{3}$');

ALTER TABLE dimension_tech.tarifas_versiones
    ADD CONSTRAINT ck_tarifas_versiones_formula_config_objeto
    CHECK (jsonb_typeof(formula_config) = 'object');

ALTER TABLE dimension_tech.tarifas_detalles
    ADD CONSTRAINT ck_tarifas_detalles_codigo_descripcion
    CHECK (length(trim(codigo_trabajo)) > 0 AND length(trim(descripcion)) > 0);

COMMIT;
