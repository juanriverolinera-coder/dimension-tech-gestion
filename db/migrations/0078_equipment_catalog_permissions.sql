-- Permisos operativos del catálogo y la ficha de equipos.
BEGIN;

INSERT INTO dimension_tech.permisos (id, codigo, modulo, accion, recurso, descripcion)
VALUES
  (gen_random_uuid(), 'equipos.ver', 'equipos', 'ver', 'equipo', 'Consultar equipos'),
  (gen_random_uuid(), 'equipos.crear', 'equipos', 'crear', 'equipo', 'Registrar equipos'),
  (gen_random_uuid(), 'equipos.editar', 'equipos', 'editar', 'equipo', 'Editar equipos')
ON CONFLICT (codigo) DO NOTHING;

INSERT INTO dimension_tech.rol_permisos (id, rol_id, permiso_id, alcance, creado_en)
SELECT gen_random_uuid(), r.id, p.id,
       CASE WHEN r.codigo IN ('RECEPCION', 'TALLER_TECNICO') THEN 'SUCURSAL' ELSE 'GLOBAL' END,
       now()
  FROM dimension_tech.roles r
 CROSS JOIN dimension_tech.permisos p
 WHERE p.codigo IN ('equipos.ver', 'equipos.crear', 'equipos.editar')
   AND (r.codigo IN ('RECEPCION', 'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                     'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO')
        OR (r.codigo = 'TALLER_TECNICO' AND p.codigo = 'equipos.ver'))
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

COMMIT;
