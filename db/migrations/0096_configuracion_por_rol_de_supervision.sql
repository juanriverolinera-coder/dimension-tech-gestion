BEGIN;

-- Un rol compartido conserva su configuración únicamente al ejercer el puesto
-- vigente de Administración y supervisión (alcance PUESTO_SUPERVISION).
CREATE OR REPLACE FUNCTION dimension_tech.asegurar_configuracion_supervision() RETURNS void
LANGUAGE sql AS $$
    INSERT INTO dimension_tech.permisos (codigo, modulo, accion, recurso, descripcion)
    VALUES ('configuracion.administrar', 'configuracion', 'administrar', 'configuracion',
            'Consultar y editar comercio, sucursales, identidad, comprobantes y distribución Android')
    ON CONFLICT (codigo) DO NOTHING;

    INSERT INTO dimension_tech.rol_permisos (rol_id, permiso_id, alcance, creado_en)
    SELECT DISTINCT r.id, permiso.id, 'PUESTO_SUPERVISION', now()
      FROM dimension_tech.puestos puesto
      JOIN dimension_tech.areas area ON area.id = puesto.area_id AND area.activa
      JOIN dimension_tech.puesto_roles pr ON pr.puesto_id = puesto.id AND pr.activo
      JOIN dimension_tech.roles r ON r.id = pr.rol_id AND r.activo
     CROSS JOIN dimension_tech.permisos permiso
     WHERE puesto.activo
       AND lower(btrim(puesto.nombre)) IN ('administración y supervisión', 'administracion y supervision')
       AND permiso.codigo LIKE 'configuracion.%'
    ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;
$$;

SELECT dimension_tech.asegurar_configuracion_supervision();

COMMIT;
