BEGIN;

ALTER TABLE dimension_tech.categorias_productos
    ADD COLUMN IF NOT EXISTS tipo_item VARCHAR(20) CHECK (tipo_item IN ('PRODUCTO', 'REPUESTO')),
    ADD COLUMN IF NOT EXISTS orden_visual SMALLINT,
    ADD COLUMN IF NOT EXISTS activa BOOLEAN;

UPDATE dimension_tech.categorias_productos c
   SET tipo_item = CASE WHEN left(upper(c.codigo), 4) = 'REP_' OR (
        EXISTS (SELECT 1 FROM dimension_tech.productos p WHERE p.categoria_id = c.id AND p.tipo_item = 'REPUESTO')
        AND NOT EXISTS (SELECT 1 FROM dimension_tech.productos p WHERE p.categoria_id = c.id AND p.tipo_item = 'PRODUCTO'))
        THEN 'REPUESTO' ELSE 'PRODUCTO' END
 WHERE c.tipo_item IS NULL;

UPDATE dimension_tech.categorias_productos
   SET orden_visual = COALESCE(orden_visual, 0), activa = COALESCE(activa, true)
 WHERE orden_visual IS NULL OR activa IS NULL;

ALTER TABLE dimension_tech.categorias_productos
    ALTER COLUMN orden_visual SET DEFAULT 0,
    ALTER COLUMN orden_visual SET NOT NULL,
    ALTER COLUMN activa SET DEFAULT true,
    ALTER COLUMN activa SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uq_rubro_comercial_nombre
    ON dimension_tech.categorias_productos (lower(nombre)) WHERE tipo_item = 'PRODUCTO';

CREATE TABLE IF NOT EXISTS dimension_tech.puesto_permisos (
    puesto_id UUID NOT NULL REFERENCES dimension_tech.puestos(id),
    permiso_id UUID NOT NULL REFERENCES dimension_tech.permisos(id),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (puesto_id, permiso_id)
);

INSERT INTO dimension_tech.permisos (codigo, modulo, accion, recurso, descripcion)
VALUES ('configuracion.administrar', 'configuracion', 'administrar', 'configuracion',
        'Consultar y editar comercio, sucursales, identidad, comprobantes y distribución Android')
ON CONFLICT (codigo) DO NOTHING;

INSERT INTO dimension_tech.rol_permisos (rol_id, permiso_id, alcance, creado_en)
SELECT r.id, p.id, 'GLOBAL', now()
  FROM dimension_tech.roles r CROSS JOIN dimension_tech.permisos p
 WHERE r.activo AND upper(btrim(r.codigo)) IN ('ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                                             'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO')
   AND p.codigo LIKE 'configuracion.%'
ON CONFLICT DO NOTHING;

-- La excepción pertenece al puesto existente, incluso cuando comparte un rol con otros puestos.
INSERT INTO dimension_tech.puesto_permisos (puesto_id, permiso_id)
SELECT puesto.id, permiso.id
  FROM dimension_tech.puestos puesto
  JOIN dimension_tech.areas area ON area.id = puesto.area_id AND area.activa
 CROSS JOIN dimension_tech.permisos permiso
 WHERE puesto.activo
   AND lower(btrim(puesto.nombre)) IN ('administración y supervisión', 'administracion y supervision')
   AND permiso.codigo LIKE 'configuracion.%'
ON CONFLICT DO NOTHING;

COMMIT;
