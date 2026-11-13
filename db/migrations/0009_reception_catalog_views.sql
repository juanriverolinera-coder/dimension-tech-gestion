-- DIMENSION TECH — vistas de consulta para recepción y sugerencias de repuestos
-- No escribe movimientos ni stock; expone el catálogo con procedencia y validación.
BEGIN;

CREATE INDEX IF NOT EXISTS ix_productos_compatibilidades_modelo_producto
  ON dimension_tech.productos_compatibilidades(modelo_id,producto_id);

CREATE INDEX IF NOT EXISTS ix_inventario_existencias_producto
  ON dimension_tech.inventario_existencias(producto_id);

CREATE OR REPLACE VIEW dimension_tech.vw_recepcion_selector_modelos
WITH (security_invoker = true)
AS
SELECT
  b.id AS marca_id,
  b.nombre AS marca,
  m.id AS modelo_id,
  m.nombre AS modelo,
  m.codigo_fabricante,
  m.variante
FROM dimension_tech.marcas b
JOIN dimension_tech.modelos m ON m.marca_id=b.id
WHERE b.estado='activo'
  AND m.estado='activo';

CREATE OR REPLACE VIEW dimension_tech.vw_recepcion_repuestos_compatibles
WITH (security_invoker = true)
AS
SELECT
  b.id AS marca_id,
  b.nombre AS marca,
  m.id AS modelo_id,
  m.nombre AS modelo,
  m.codigo_fabricante,
  m.variante,
  p.id AS producto_id,
  p.sku,
  p.nombre AS repuesto,
  c.codigo AS categoria_codigo,
  c.nombre AS categoria,
  pc.tipo_compatibilidad,
  pc.observaciones AS nota_compatibilidad,
  pc.validado AS compatibilidad_validada,
  COALESCE(stock.cantidad_disponible,0)::NUMERIC(18,4) AS stock_disponible_total,
  COALESCE(fuentes.fuentes,'[]'::JSONB) AS fuentes
FROM dimension_tech.productos_compatibilidades pc
JOIN dimension_tech.productos p ON p.id=pc.producto_id
JOIN dimension_tech.categorias_productos c ON c.id=p.categoria_id
JOIN dimension_tech.modelos m ON m.id=pc.modelo_id
JOIN dimension_tech.marcas b ON b.id=m.marca_id
LEFT JOIN LATERAL (
  SELECT sum(ie.cantidad_disponible) AS cantidad_disponible
  FROM dimension_tech.inventario_existencias ie
  WHERE ie.producto_id=p.id
) stock ON true
LEFT JOIN LATERAL (
  SELECT jsonb_agg(
    jsonb_build_object(
      'proveedor',f.proveedor_nombre,
      'url',f.url_fuente,
      'referencia',f.referencia_publicada,
      'estado_revision',f.estado_revision,
      'consultado_en',f.consultado_en
    ) ORDER BY f.consultado_en DESC
  ) AS fuentes
  FROM dimension_tech.productos_compatibilidades_fuentes f
  WHERE f.producto_compatibilidad_id=pc.id
) fuentes ON true
WHERE p.estado='activo'
  AND b.estado='activo'
  AND m.estado='activo';

COMMIT;
