BEGIN;

SELECT dimension_tech.asegurar_deposito_operativo(id) FROM dimension_tech.sucursales;

INSERT INTO dimension_tech.permisos (codigo, modulo, accion, recurso, descripcion)
VALUES ('configuracion.administrar', 'configuracion', 'administrar', 'configuracion',
        'Consultar y editar comercio, sucursales, identidad, comprobantes y distribución Android')
ON CONFLICT (codigo) DO NOTHING;

INSERT INTO dimension_tech.rol_permisos (rol_id, permiso_id, alcance, creado_en)
SELECT r.id, p.id, 'GLOBAL', now()
  FROM dimension_tech.roles r CROSS JOIN dimension_tech.permisos p
 WHERE r.activo AND upper(btrim(r.codigo)) IN ('ADMIN', 'ADMIN_PRINCIPAL', 'ADMINISTRADOR_PRINCIPAL')
   AND p.codigo = 'configuracion.administrar'
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

COMMIT;
