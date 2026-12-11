BEGIN;

ALTER TABLE dimension_tech.categorias_productos
    ADD COLUMN tipo_item VARCHAR(20) CHECK (tipo_item IN ('PRODUCTO', 'REPUESTO'));

UPDATE dimension_tech.categorias_productos
   SET tipo_item = 'REPUESTO'
 WHERE upper(codigo) LIKE 'REP\_%' ESCAPE '\'
    OR EXISTS (SELECT 1 FROM dimension_tech.productos p
               WHERE p.categoria_id = categorias_productos.id AND p.tipo_item = 'REPUESTO'
               AND NOT EXISTS (SELECT 1 FROM dimension_tech.productos venta
                               WHERE venta.categoria_id = p.categoria_id AND venta.tipo_item = 'PRODUCTO'));

CREATE UNIQUE INDEX uq_rubro_comercial_nombre
    ON dimension_tech.categorias_productos (lower(nombre)) WHERE tipo_item = 'PRODUCTO';

INSERT INTO dimension_tech.categorias_productos (codigo, nombre, tipo_item, orden_visual, activa, creado_en)
VALUES ('COM_AURICULARES', 'Auriculares', 'PRODUCTO', 0, true, now()),
       ('COM_CARGADORES', 'Cargadores', 'PRODUCTO', 0, true, now()),
       ('COM_FUNDAS', 'Fundas', 'PRODUCTO', 0, true, now()),
       ('COM_GENERAL', 'Otros productos', 'PRODUCTO', 0, true, now())
ON CONFLICT DO NOTHING;

INSERT INTO dimension_tech.categorias_productos (codigo, nombre, tipo_item, orden_visual, activa, creado_en)
SELECT 'COM-' || substr(md5(lower(btrim(categoria_comercial))), 1, 28),
       min(btrim(categoria_comercial)), 'PRODUCTO', 0, true, now()
  FROM dimension_tech.productos
 WHERE tipo_item = 'PRODUCTO' AND btrim(categoria_comercial) <> ''
 GROUP BY lower(btrim(categoria_comercial))
ON CONFLICT DO NOTHING;

ALTER TABLE dimension_tech.productos
    ADD COLUMN modelo_producto VARCHAR(150),
    ADD COLUMN color_producto VARCHAR(80);

SELECT dimension_tech.asegurar_deposito_operativo(id) FROM dimension_tech.sucursales;

INSERT INTO dimension_tech.rol_permisos (rol_id, permiso_id, alcance, creado_en)
SELECT r.id, p.id, 'GLOBAL', now()
  FROM dimension_tech.roles r CROSS JOIN dimension_tech.permisos p
 WHERE r.activo AND upper(r.codigo) IN ('ADMIN', 'ADMIN_PRINCIPAL', 'ADMINISTRADOR_PRINCIPAL')
   AND p.codigo = 'configuracion.administrar'
ON CONFLICT DO NOTHING;

COMMIT;
