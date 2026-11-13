-- DIMENSION TECH — variantes de placas de carga con revisión comercial diferenciada
-- Wifix publica placas distintas para ciertas revisiones; no deben mezclarse en un SKU genérico.
BEGIN;
INSERT INTO dimension_tech.modelos(marca_id,nombre,codigo_fabricante,variante,estado,creado_en)
SELECT b.id,v.nombre,v.codigo,NULL,'activo',now()
FROM (VALUES
 ('Samsung','Galaxy A20s','SM-A207'),
 ('Samsung','Galaxy A25 4G','SM-A255'),
 ('Samsung','Galaxy A25 5G','SM-A256'),
 ('Samsung','Galaxy A35','SM-A356'),
 ('Samsung','Galaxy A53','SM-A536'),
 ('Samsung','Galaxy A55','SM-A556'),
 ('Samsung','Galaxy A70','SM-A705'),
 ('Samsung','Galaxy A71','SM-A715'),
 ('Samsung','Galaxy A72','SM-A725'),
 ('Samsung','Galaxy S21 FE','SM-G990'),
 ('Samsung','Galaxy S23 FE','SM-S711'),
 ('Samsung','Galaxy S24 FE','SM-S721')
) v(marca,nombre,codigo)
JOIN dimension_tech.marcas b ON lower(b.nombre)=lower(v.marca)
ON CONFLICT DO NOTHING;

-- El SKU genérico A10s se retira del selector activo: la fuente distingue M15 y M16.
UPDATE dimension_tech.productos SET estado='inactivo',actualizado_en=now()
WHERE sku='REP-PIN-SAM-A10S';

INSERT INTO dimension_tech.productos
(sku,nombre,descripcion,categoria_id,tipo_producto,unidad_medida,controla_stock,
 permite_stock_negativo,requiere_numero_serie,stock_minimo,estado,creado_en,actualizado_en)
SELECT v.sku,v.nombre,v.descripcion,c.id,'repuesto','unidad',true,false,false,0,'activo',now(),now()
FROM (VALUES
 ('REP-PIN-SAM-A10S-M15','Placa de carga Samsung Galaxy A10s — versión M15','Versión M15 impresa en la placa. No intercambiar con M16 sin cotejo físico.','REP_CARGA'),
 ('REP-PIN-SAM-A10S-M16','Placa de carga Samsung Galaxy A10s — versión M16','Versión M16 impresa en la placa. No intercambiar con M15 sin cotejo físico.','REP_CARGA'),
 ('REP-PIN-SAM-A20S-M12','Placa de carga Samsung Galaxy A20s — versión M12','Versión M12 impresa en la placa. Cotejar con placa original.','REP_CARGA'),
 ('REP-PIN-SAM-A20S-M14','Placa de carga Samsung Galaxy A20s — versión M14','Versión M14 impresa en la placa. Cotejar con placa original.','REP_CARGA'),
 ('REP-PIN-SAM-A52-COPIA','Placa de carga Samsung Galaxy A52 — copia','Versión comercial identificada como copia; confirmar revisión y disposición.','REP_CARGA'),
 ('REP-PIN-SAM-A52-OTRA','Placa de carga Samsung Galaxy A52 — otra versión','El proveedor distingue otra versión para A52; cotejar forma y flex antes de seleccionar.','REP_CARGA')
) v(sku,nombre,descripcion,categoria)
JOIN dimension_tech.categorias_productos c ON c.codigo=v.categoria
ON CONFLICT (sku) DO NOTHING;

WITH rel AS (
 SELECT p.id producto_id,m.id modelo_id,x.proveedor,x.url,x.ref
 FROM (VALUES
  ('REP-PIN-SAM-A10S-M15','Galaxy A10s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','A10s A107 versión M15'),
  ('REP-PIN-SAM-A10S-M16','Galaxy A10s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','A10s A107 versión M16'),
  ('REP-PIN-SAM-A20S-M12','Galaxy A20s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','A20s A207 versión M12'),
  ('REP-PIN-SAM-A20S-M14','Galaxy A20s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','A20s A207 versión M14'),
  ('REP-PIN-SAM-A52-COPIA','Galaxy A52','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','A52 versión copia'),
  ('REP-PIN-SAM-A52-OTRA','Galaxy A52','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','A52 otra versión')
 ) x(sku,modelo,proveedor,url,ref)
 JOIN dimension_tech.productos p ON p.sku=x.sku
 JOIN dimension_tech.marcas b ON b.nombre='Samsung'
 JOIN dimension_tech.modelos m ON m.marca_id=b.id AND m.nombre=x.modelo
)
INSERT INTO dimension_tech.productos_compatibilidades
(producto_id,modelo_id,tipo_compatibilidad,observaciones,validado)
SELECT producto_id,modelo_id,'compatible',
 'El proveedor identifica una variante física distinta. Seleccionar solo después de leer la marca de revisión impresa en la placa retirada y cotejar flex/conector.',
 false
FROM rel
ON CONFLICT DO NOTHING;

WITH src AS (
 SELECT pc.id pc_id,p.sku
 FROM dimension_tech.productos p
 JOIN dimension_tech.productos_compatibilidades pc ON pc.producto_id=p.id
 WHERE p.sku IN ('REP-PIN-SAM-A10S-M15','REP-PIN-SAM-A10S-M16',
                 'REP-PIN-SAM-A20S-M12','REP-PIN-SAM-A20S-M14',
                 'REP-PIN-SAM-A52-COPIA','REP-PIN-SAM-A52-OTRA')
)
INSERT INTO dimension_tech.productos_compatibilidades_fuentes
(producto_compatibilidad_id,proveedor_nombre,url_fuente,referencia_publicada,estado_revision,observaciones)
SELECT pc_id,'Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga',
       CASE
        WHEN sku='REP-PIN-SAM-A10S-M15' THEN 'Galaxy A10s A107 — versión M15'
        WHEN sku='REP-PIN-SAM-A10S-M16' THEN 'Galaxy A10s A107 — versión M16'
        WHEN sku='REP-PIN-SAM-A20S-M12' THEN 'Galaxy A20s A207 — versión M12'
        WHEN sku='REP-PIN-SAM-A20S-M14' THEN 'Galaxy A20s A207 — versión M14'
        WHEN sku='REP-PIN-SAM-A52-COPIA' THEN 'Galaxy A52 — copia'
        ELSE 'Galaxy A52 — otra versión'
       END,
       'pendiente','Variante comercial diferenciada; validar físicamente antes de comprar o instalar.'
FROM src
ON CONFLICT DO NOTHING;
COMMIT;
