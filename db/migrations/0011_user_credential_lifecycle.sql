-- DIMENSION TECH — ciclo de vida de credenciales de empleados
-- Soporta clave provisional, cambio obligatorio, bloqueo temporal y blanqueo auditado.
-- El blanqueo y el cambio de clave se ejecutan desde el backend en una transacción.

BEGIN;

ALTER TABLE dimension_tech.usuarios
  ADD COLUMN IF NOT EXISTS debe_cambiar_credencial BOOLEAN NOT NULL DEFAULT FALSE,
  ADD COLUMN IF NOT EXISTS credencial_temporal_hasta TIMESTAMPTZ,
  ADD COLUMN IF NOT EXISTS intentos_fallidos SMALLINT NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS bloqueado_hasta TIMESTAMPTZ,
  ADD COLUMN IF NOT EXISTS ultimo_intento_fallido_en TIMESTAMPTZ;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'dimension_tech.usuarios'::regclass
      AND conname = 'ck_usuarios_intentos_fallidos_no_negativos'
  ) THEN
    ALTER TABLE dimension_tech.usuarios
      ADD CONSTRAINT ck_usuarios_intentos_fallidos_no_negativos
      CHECK (intentos_fallidos >= 0);
  END IF;

  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
    WHERE conrelid = 'dimension_tech.usuarios'::regclass
      AND conname = 'ck_usuarios_credencial_temporal_expira'
  ) THEN
    ALTER TABLE dimension_tech.usuarios
      ADD CONSTRAINT ck_usuarios_credencial_temporal_expira
      CHECK (NOT debe_cambiar_credencial OR credencial_temporal_hasta IS NOT NULL);
  END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_usuarios_estado_bloqueo
  ON dimension_tech.usuarios (estado, bloqueado_hasta)
  WHERE bloqueado_hasta IS NOT NULL OR intentos_fallidos > 0;

COMMIT;
