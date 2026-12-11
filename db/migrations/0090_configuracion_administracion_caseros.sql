BEGIN;

ALTER TABLE dimension_tech.sucursales ADD COLUMN horarios_atencion VARCHAR(500);

INSERT INTO dimension_tech.permisos (codigo, modulo, accion, recurso, descripcion)
VALUES ('informes.ver', 'informes', 'ver', 'informes', 'Consultar informes gerenciales'),
       ('rrhh.gestionar', 'rrhh', 'gestionar', 'legajos', 'Gestionar legajos laborales')
ON CONFLICT (codigo) DO NOTHING;

INSERT INTO dimension_tech.rol_permisos (rol_id, permiso_id, alcance, creado_en)
SELECT r.id, p.id, 'GLOBAL', now()
  FROM dimension_tech.roles r CROSS JOIN dimension_tech.permisos p
 WHERE r.activo
   AND upper(r.codigo) IN ('ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO', 'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO')
   AND p.codigo IN ('configuracion.administrar', 'informes.ver', 'rrhh.gestionar')
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

COMMIT;
