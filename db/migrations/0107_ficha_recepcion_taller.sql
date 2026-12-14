BEGIN;

ALTER TABLE dimension_tech.orden_recepciones
  ADD COLUMN IF NOT EXISTS inspeccion_funcional JSONB NOT NULL DEFAULT '{}',
  ADD COLUMN IF NOT EXISTS presupuesto_estimado NUMERIC(14,2),
  ADD COLUMN IF NOT EXISTS anticipo_declarado NUMERIC(14,2) NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS desbloqueo_tipo VARCHAR(12),
  ADD COLUMN IF NOT EXISTS desbloqueo_referencia VARCHAR(128);

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'dimension_tech.orden_recepciones'::regclass
                 AND conname = 'ck_recepcion_importes') THEN
    ALTER TABLE dimension_tech.orden_recepciones ADD CONSTRAINT ck_recepcion_importes CHECK (
      anticipo_declarado >= 0 AND
      (presupuesto_estimado IS NULL OR presupuesto_estimado >= anticipo_declarado)
    );
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conrelid = 'dimension_tech.orden_recepciones'::regclass
                 AND conname = 'ck_recepcion_desbloqueo') THEN
    ALTER TABLE dimension_tech.orden_recepciones ADD CONSTRAINT ck_recepcion_desbloqueo CHECK (
      (desbloqueo_tipo IS NULL AND desbloqueo_referencia IS NULL) OR
      (desbloqueo_tipo IS NOT NULL AND desbloqueo_tipo IN ('PATRON', 'CODIGO') AND desbloqueo_referencia IS NOT NULL)
    );
  END IF;
END $$;

COMMIT;
