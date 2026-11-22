-- DIMENSION TECH — asignación administrativa de dispositivos a sucursal y puesto físico
BEGIN;

ALTER TABLE dimension_tech.dispositivos_acceso
    ADD COLUMN IF NOT EXISTS sucursal_id UUID REFERENCES dimension_tech.sucursales(id) ON DELETE RESTRICT,
    ADD COLUMN IF NOT EXISTS puesto_codigo VARCHAR(40),
    ADD COLUMN IF NOT EXISTS asignado_por UUID REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    ADD COLUMN IF NOT EXISTS asignado_en TIMESTAMPTZ;

DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM pg_constraint
     WHERE conname = 'ck_dispositivo_asignacion_completa'
       AND conrelid = 'dimension_tech.dispositivos_acceso'::regclass
  ) THEN
    ALTER TABLE dimension_tech.dispositivos_acceso
      ADD CONSTRAINT ck_dispositivo_asignacion_completa CHECK (
        (sucursal_id IS NULL AND puesto_codigo IS NULL AND asignado_por IS NULL AND asignado_en IS NULL)
        OR
        (sucursal_id IS NOT NULL AND puesto_codigo IS NOT NULL AND asignado_por IS NOT NULL AND asignado_en IS NOT NULL)
      );
  END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_dispositivos_acceso_sucursal_puesto
    ON dimension_tech.dispositivos_acceso(sucursal_id, puesto_codigo)
    WHERE revocado_en IS NULL;

COMMIT;
