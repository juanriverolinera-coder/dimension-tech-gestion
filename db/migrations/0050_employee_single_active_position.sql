-- DIMENSION TECH — un único puesto operativo activo por empleado
-- El puesto se modela como un rol marcado explícitamente en usuario_roles.
-- Las cuentas administrativas conservan su esquema de roles administrativos.

BEGIN;

ALTER TABLE dimension_tech.usuario_roles
    ADD COLUMN IF NOT EXISTS es_puesto BOOLEAN NOT NULL DEFAULT false;

DO $$
BEGIN
  IF EXISTS (
    SELECT u.id
      FROM dimension_tech.usuarios u
      JOIN dimension_tech.empleados e ON e.id = u.empleado_id
     WHERE upper(u.estado) = 'ACTIVO'
       AND e.fecha_egreso IS NULL
       AND NOT EXISTS (
         SELECT 1
           FROM dimension_tech.usuario_roles admin_ur
           JOIN dimension_tech.roles admin_r ON admin_r.id = admin_ur.rol_id
          WHERE admin_ur.usuario_id = u.id
            AND admin_ur.revocado_en IS NULL
            AND admin_r.activo = true
            AND upper(admin_r.codigo) IN (
              'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
              'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
            )
       )
       AND (
         (SELECT count(*) FROM dimension_tech.usuario_roles active_ur
           WHERE active_ur.usuario_id = u.id AND active_ur.revocado_en IS NULL) <> 1
         OR (SELECT count(*) FROM dimension_tech.usuario_sucursal_asignaciones branch_assignment
              WHERE branch_assignment.usuario_id = u.id
                AND branch_assignment.revocado_en IS NULL) <> 1
         OR NOT EXISTS (
           SELECT 1
             FROM dimension_tech.usuario_roles active_ur
             JOIN dimension_tech.roles active_role ON active_role.id = active_ur.rol_id
            WHERE active_ur.usuario_id = u.id
              AND active_ur.revocado_en IS NULL
              AND active_role.activo = true
         )
       )
  ) THEN
    RAISE EXCEPTION 'Hay empleados operativos sin exactamente una sucursal y un puesto activo válido. Corregir asignaciones antes de aplicar 0050.';
  END IF;
END $$;

UPDATE dimension_tech.usuario_roles ur
   SET es_puesto = true
  FROM dimension_tech.usuarios u
  JOIN dimension_tech.empleados e ON e.id = u.empleado_id
 WHERE ur.usuario_id = u.id
   AND ur.revocado_en IS NULL
   AND upper(u.estado) = 'ACTIVO'
   AND e.fecha_egreso IS NULL
   AND NOT EXISTS (
     SELECT 1
       FROM dimension_tech.usuario_roles admin_ur
       JOIN dimension_tech.roles admin_r ON admin_r.id = admin_ur.rol_id
      WHERE admin_ur.usuario_id = u.id
        AND admin_ur.revocado_en IS NULL
        AND admin_r.activo = true
        AND upper(admin_r.codigo) IN (
          'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
          'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
        )
   );

CREATE UNIQUE INDEX IF NOT EXISTS uq_usuario_roles_puesto_activo
    ON dimension_tech.usuario_roles(usuario_id)
    WHERE es_puesto = true AND revocado_en IS NULL;

COMMIT;
