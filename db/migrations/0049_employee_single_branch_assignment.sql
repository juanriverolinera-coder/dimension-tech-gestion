-- DIMENSION TECH — asignación única de sucursal por empleado
-- La asignación es independiente de los roles: un empleado puede tener varios roles,
-- pero todos operan dentro de una única sucursal activa. Las transferencias conservan historial.

BEGIN;

CREATE TABLE IF NOT EXISTS dimension_tech.usuario_sucursal_asignaciones (
    id UUID PRIMARY KEY,
    usuario_id UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    sucursal_id UUID NOT NULL REFERENCES dimension_tech.sucursales(id) ON DELETE RESTRICT,
    asignado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    asignado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    revocado_por UUID REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    revocado_en TIMESTAMPTZ,
    motivo VARCHAR(240),
    CONSTRAINT ck_usuario_sucursal_asignacion_revocacion
      CHECK ((revocado_en IS NULL AND revocado_por IS NULL)
          OR (revocado_en IS NOT NULL AND revocado_por IS NOT NULL))
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_usuario_sucursal_asignacion_activa
  ON dimension_tech.usuario_sucursal_asignaciones(usuario_id)
  WHERE revocado_en IS NULL;

CREATE INDEX IF NOT EXISTS idx_usuario_sucursal_asignaciones_historial
  ON dimension_tech.usuario_sucursal_asignaciones(usuario_id, asignado_en DESC);

-- No elegir arbitrariamente una sucursal si existen asignaciones contradictorias.
DO $$
BEGIN
  IF EXISTS (
    SELECT ur.usuario_id
      FROM dimension_tech.usuario_roles ur
      JOIN dimension_tech.usuarios u ON u.id = ur.usuario_id
     WHERE ur.revocado_en IS NULL
       AND ur.sucursal_id IS NOT NULL
       AND u.empleado_id IS NOT NULL
     GROUP BY ur.usuario_id
    HAVING count(DISTINCT ur.sucursal_id) > 1
  ) THEN
    RAISE EXCEPTION 'Hay empleados con roles activos en más de una sucursal. Corregir asignaciones antes de aplicar 0049.';
  END IF;
END $$;

-- Migrar automáticamente las asignaciones inequívocas existentes.
INSERT INTO dimension_tech.usuario_sucursal_asignaciones
    (id, usuario_id, sucursal_id, asignado_por, asignado_en)
SELECT gen_random_uuid(), ur.usuario_id, (array_agg(ur.sucursal_id ORDER BY ur.sucursal_id))[1],
       (array_agg(ur.asignado_por ORDER BY ur.asignado_en DESC))[1],
       now()
  FROM dimension_tech.usuario_roles ur
  JOIN dimension_tech.usuarios u ON u.id = ur.usuario_id
 WHERE ur.revocado_en IS NULL
   AND ur.sucursal_id IS NOT NULL
   AND u.empleado_id IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM dimension_tech.usuario_sucursal_asignaciones a
        WHERE a.usuario_id = ur.usuario_id AND a.revocado_en IS NULL
   )
 GROUP BY ur.usuario_id;

COMMIT;
