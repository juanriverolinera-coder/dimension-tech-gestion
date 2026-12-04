-- DIMENSION TECH — migrar puestos y perfiles históricos al vínculo explícito
-- 0054 creó puesto_roles y usuario_roles.puesto_id. Esta migración completa el backfill
-- sin inventar equivalencias: los conflictos históricos detienen la migración.
BEGIN;

DO $$
BEGIN
  IF EXISTS (
    SELECT al.puesto_id
      FROM dimension_tech.usuarios u
      JOIN dimension_tech.empleados e ON e.id = u.empleado_id
      JOIN dimension_tech.asignaciones_laborales al
        ON al.empleado_id = e.id AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
           AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
      JOIN dimension_tech.usuario_roles ur
        ON ur.usuario_id = u.id AND ur.revocado_en IS NULL AND ur.es_puesto = true
     WHERE upper(u.estado) = 'ACTIVO'
       AND e.fecha_egreso IS NULL
       AND NOT EXISTS (
         SELECT 1 FROM dimension_tech.usuario_roles admin_ur
         JOIN dimension_tech.roles admin_r ON admin_r.id = admin_ur.rol_id
          WHERE admin_ur.usuario_id = u.id AND admin_ur.revocado_en IS NULL
            AND admin_r.activo = true
            AND upper(admin_r.codigo) IN (
              'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
              'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
            )
       )
     GROUP BY al.puesto_id
    HAVING count(DISTINCT ur.rol_id) > 1
  ) THEN
    RAISE EXCEPTION 'Un puesto laboral tiene perfiles de permisos históricos contradictorios. Corregir antes de aplicar 0055.';
  END IF;

  IF EXISTS (
    SELECT 1
      FROM dimension_tech.usuarios u
      JOIN dimension_tech.empleados e ON e.id = u.empleado_id
     WHERE upper(u.estado) = 'ACTIVO' AND e.fecha_egreso IS NULL
       AND NOT EXISTS (
         SELECT 1 FROM dimension_tech.usuario_roles admin_ur
         JOIN dimension_tech.roles admin_r ON admin_r.id = admin_ur.rol_id
          WHERE admin_ur.usuario_id = u.id AND admin_ur.revocado_en IS NULL
            AND admin_r.activo = true
            AND upper(admin_r.codigo) IN (
              'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
              'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
            )
       )
       AND (
         (SELECT count(*) FROM dimension_tech.asignaciones_laborales al
           WHERE al.empleado_id = e.id AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
           AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)) <> 1
         OR (SELECT count(*) FROM dimension_tech.usuario_roles ur
           WHERE ur.usuario_id = u.id AND ur.es_puesto = true AND ur.revocado_en IS NULL) <> 1
         OR NOT EXISTS (
           SELECT 1
             FROM dimension_tech.asignaciones_laborales al
             JOIN dimension_tech.usuario_sucursal_asignaciones usa
               ON usa.usuario_id = u.id AND usa.sucursal_id = al.sucursal_id
              AND usa.revocado_en IS NULL
             JOIN dimension_tech.usuario_roles ur
               ON ur.usuario_id = u.id AND ur.es_puesto = true
              AND ur.revocado_en IS NULL AND ur.sucursal_id = al.sucursal_id
             JOIN dimension_tech.puestos p ON p.id = al.puesto_id AND p.activo = true
             JOIN dimension_tech.roles r ON r.id = ur.rol_id AND r.activo = true
            WHERE al.empleado_id = e.id AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
           AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
         )
       )
  ) THEN
    RAISE EXCEPTION 'Hay empleados activos sin una asignación de sucursal, puesto y perfil coherente. Corregir antes de aplicar 0055.';
  END IF;

  IF EXISTS (
    SELECT 1
      FROM dimension_tech.puesto_roles pr
      JOIN (
        SELECT DISTINCT al.puesto_id, ur.rol_id
          FROM dimension_tech.usuarios u
          JOIN dimension_tech.empleados e ON e.id = u.empleado_id
          JOIN dimension_tech.asignaciones_laborales al
            ON al.empleado_id = e.id AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
           AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
          JOIN dimension_tech.usuario_roles ur
            ON ur.usuario_id = u.id AND ur.es_puesto = true AND ur.revocado_en IS NULL
           AND ur.sucursal_id = al.sucursal_id
         WHERE upper(u.estado) = 'ACTIVO' AND e.fecha_egreso IS NULL
           AND NOT EXISTS (
             SELECT 1 FROM dimension_tech.usuario_roles admin_ur
             JOIN dimension_tech.roles admin_r ON admin_r.id = admin_ur.rol_id
              WHERE admin_ur.usuario_id = u.id AND admin_ur.revocado_en IS NULL
                AND admin_r.activo = true
                AND upper(admin_r.codigo) IN (
                  'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                  'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
                )
           )
      ) historical ON historical.puesto_id = pr.puesto_id
     WHERE pr.activo = true AND pr.rol_id <> historical.rol_id
  ) THEN
    RAISE EXCEPTION 'El catálogo de puestos ya contiene un perfil distinto al utilizado por empleados activos. Corregir antes de aplicar 0055.';
  END IF;
END $$;

UPDATE dimension_tech.usuario_roles ur
   SET puesto_id = al.puesto_id
  FROM dimension_tech.usuarios u
  JOIN dimension_tech.empleados e ON e.id = u.empleado_id
  JOIN dimension_tech.asignaciones_laborales al
    ON al.empleado_id = e.id AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
           AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
 WHERE ur.usuario_id = u.id
   AND ur.es_puesto = true AND ur.revocado_en IS NULL
   AND ur.sucursal_id = al.sucursal_id
   AND upper(u.estado) = 'ACTIVO' AND e.fecha_egreso IS NULL
   AND ur.puesto_id IS NULL
   AND NOT EXISTS (
     SELECT 1 FROM dimension_tech.usuario_roles admin_ur
     JOIN dimension_tech.roles admin_r ON admin_r.id = admin_ur.rol_id
      WHERE admin_ur.usuario_id = u.id AND admin_ur.revocado_en IS NULL
        AND admin_r.activo = true
        AND upper(admin_r.codigo) IN (
          'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
          'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
        )
   );

INSERT INTO dimension_tech.puesto_roles
    (id, puesto_id, rol_id, activo, asignado_por, asignado_en)
SELECT gen_random_uuid(), source.puesto_id, source.rol_id, true,
       source.asignado_por, source.asignado_en
  FROM (
    SELECT DISTINCT ON (al.puesto_id)
           al.puesto_id, ur.rol_id, ur.asignado_por, ur.asignado_en
      FROM dimension_tech.usuarios u
      JOIN dimension_tech.empleados e ON e.id = u.empleado_id
      JOIN dimension_tech.asignaciones_laborales al
        ON al.empleado_id = e.id AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
           AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
      JOIN dimension_tech.usuario_roles ur
        ON ur.usuario_id = u.id AND ur.es_puesto = true AND ur.revocado_en IS NULL
       AND ur.sucursal_id = al.sucursal_id AND ur.puesto_id = al.puesto_id
     WHERE upper(u.estado) = 'ACTIVO' AND e.fecha_egreso IS NULL
       AND NOT EXISTS (
         SELECT 1 FROM dimension_tech.usuario_roles admin_ur
         JOIN dimension_tech.roles admin_r ON admin_r.id = admin_ur.rol_id
          WHERE admin_ur.usuario_id = u.id AND admin_ur.revocado_en IS NULL
            AND admin_r.activo = true
            AND upper(admin_r.codigo) IN (
              'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
              'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
            )
       )
     ORDER BY al.puesto_id, ur.asignado_en, ur.id
  ) source
 WHERE NOT EXISTS (
   SELECT 1 FROM dimension_tech.puesto_roles existing
    WHERE existing.puesto_id = source.puesto_id AND existing.activo = true
 );

-- No permitir que una cuenta operativa vigente quede sin el vínculo explícito.
DO $$
BEGIN
  IF EXISTS (
    SELECT 1
      FROM dimension_tech.usuarios u
      JOIN dimension_tech.empleados e ON e.id = u.empleado_id
     WHERE upper(u.estado) = 'ACTIVO' AND e.fecha_egreso IS NULL
       AND NOT EXISTS (
         SELECT 1 FROM dimension_tech.usuario_roles admin_ur
         JOIN dimension_tech.roles admin_r ON admin_r.id = admin_ur.rol_id
          WHERE admin_ur.usuario_id = u.id AND admin_ur.revocado_en IS NULL
            AND admin_r.activo = true
            AND upper(admin_r.codigo) IN (
              'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
              'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
            )
       )
       AND NOT EXISTS (
         SELECT 1
           FROM dimension_tech.usuario_roles ur
           JOIN dimension_tech.asignaciones_laborales al
             ON al.empleado_id = e.id AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
           AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
            AND al.puesto_id = ur.puesto_id AND al.sucursal_id = ur.sucursal_id
           JOIN dimension_tech.puesto_roles pr
             ON pr.puesto_id = ur.puesto_id AND pr.rol_id = ur.rol_id AND pr.activo = true
          WHERE ur.usuario_id = u.id AND ur.es_puesto = true AND ur.revocado_en IS NULL
       )
  ) THEN
    RAISE EXCEPTION 'La migración no pudo completar el vínculo puesto-perfil de todos los empleados activos.';
  END IF;
END $$;

COMMIT;
