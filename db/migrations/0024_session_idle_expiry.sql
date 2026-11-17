-- Vencimiento de sesiones por inactividad y duración absoluta.
-- Las sesiones existentes conservan su antigüedad como última actividad inicial.
BEGIN;

ALTER TABLE dimension_tech.sesiones
  ADD COLUMN IF NOT EXISTS ultima_actividad_en TIMESTAMPTZ;

UPDATE dimension_tech.sesiones
   SET ultima_actividad_en = creada_en
 WHERE ultima_actividad_en IS NULL;

ALTER TABLE dimension_tech.sesiones
  ALTER COLUMN ultima_actividad_en SET NOT NULL;

CREATE INDEX IF NOT EXISTS idx_sesiones_actividad_vigente
  ON dimension_tech.sesiones (ultima_actividad_en)
  WHERE revocada_en IS NULL;

COMMIT;
