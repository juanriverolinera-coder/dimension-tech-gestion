BEGIN;

-- La autenticación reconoce códigos administrativos sin distinguir mayúsculas.
-- La concesión inicial de C2 solo incluía los códigos escritos en mayúsculas.
INSERT INTO dimension_tech.rol_permisos (rol_id, permiso_id, alcance, creado_en)
SELECT r.id, p.id, 'GLOBAL', now()
  FROM dimension_tech.roles r CROSS JOIN dimension_tech.permisos p
 WHERE r.activo AND r.codigo <> upper(r.codigo)
   AND upper(r.codigo) IN ('ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO', 'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO')
   AND p.codigo = 'configuracion.administrar'
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

COMMIT;
