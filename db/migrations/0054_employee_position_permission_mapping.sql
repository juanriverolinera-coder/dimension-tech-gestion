-- DIMENSION TECH — vincular puesto laboral con perfil de permisos
BEGIN;

ALTER TABLE dimension_tech.usuario_roles
    ADD COLUMN IF NOT EXISTS puesto_id UUID REFERENCES dimension_tech.puestos(id) ON DELETE RESTRICT;

CREATE TABLE IF NOT EXISTS dimension_tech.puesto_roles (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    puesto_id UUID NOT NULL REFERENCES dimension_tech.puestos(id) ON DELETE RESTRICT,
    rol_id UUID NOT NULL REFERENCES dimension_tech.roles(id) ON DELETE RESTRICT,
    activo BOOLEAN NOT NULL DEFAULT true,
    asignado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    asignado_en TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_puesto_roles_activo
    ON dimension_tech.puesto_roles(puesto_id)
    WHERE activo = true;

CREATE INDEX IF NOT EXISTS idx_puesto_roles_rol_activo
    ON dimension_tech.puesto_roles(rol_id)
    WHERE activo = true;

DO $$
BEGIN
  IF EXISTS (
    SELECT empleado_id
      FROM dimension_tech.asignaciones_laborales
     WHERE vigente_hasta IS NULL
     GROUP BY empleado_id
    HAVING count(*) > 1
  ) THEN
    RAISE EXCEPTION 'Hay empleados con más de una asignación laboral vigente. Corregir antes de aplicar 0054.';
  END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_asignaciones_laborales_empleado_vigente
    ON dimension_tech.asignaciones_laborales(empleado_id)
    WHERE vigente_hasta IS NULL;

CREATE INDEX IF NOT EXISTS idx_asignaciones_laborales_sucursal_puesto_vigente
    ON dimension_tech.asignaciones_laborales(sucursal_id, puesto_id)
    WHERE vigente_hasta IS NULL;

-- Las sesiones previas no verificaban el vínculo entre puesto laboral y perfil de permisos.
UPDATE dimension_tech.sesiones s
   SET revocada_en = now(), motivo_revocacion = 'REQUIERE_PUESTO_LABORAL'
  FROM dimension_tech.usuarios u
 WHERE u.id = s.usuario_id
   AND u.empleado_id IS NOT NULL
   AND s.revocada_en IS NULL;

COMMIT;
