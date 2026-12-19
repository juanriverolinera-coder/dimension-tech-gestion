BEGIN;

ALTER TABLE dimension_tech.dispositivos_terminales
    ADD COLUMN IF NOT EXISTS empleado_asignado_id UUID REFERENCES dimension_tech.empleados(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS tipo_equipo VARCHAR(12) CHECK (tipo_equipo IN ('CELULAR','NOTEBOOK','PC'));
CREATE UNIQUE INDEX IF NOT EXISTS uq_terminal_empleado
    ON dimension_tech.dispositivos_terminales(empleado_asignado_id)
    WHERE empleado_asignado_id IS NOT NULL;

-- Un código con tipo pero sin empleado es un borrador de RRHH, aún no canjeable.
ALTER TABLE dimension_tech.dispositivo_vinculaciones
    ADD COLUMN IF NOT EXISTS nombre_equipo VARCHAR(100),
    ADD COLUMN IF NOT EXISTS empleado_asignado_id UUID REFERENCES dimension_tech.empleados(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS tipo_equipo VARCHAR(12) CHECK (tipo_equipo IN ('CELULAR','NOTEBOOK','PC'));
CREATE UNIQUE INDEX IF NOT EXISTS uq_vinculacion_empleado_pendiente
    ON dimension_tech.dispositivo_vinculaciones(empleado_asignado_id)
    WHERE consumido_en IS NULL AND revocado_en IS NULL AND empleado_asignado_id IS NOT NULL;

COMMIT;
