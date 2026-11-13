-- DIMENSION TECH — ampliación de equivalencias con referencias de proveedores públicos
-- Importación conservadora: grupos comerciales se registran como sugerencias no validadas.
BEGIN;
SET search_path TO dimension_tech, public;

INSERT INTO dimension_tech.marcas(nombre,estado,creado_en)
VALUES ('Realme','activo',now()),('OPPO','activo',now()),('HONOR','activo',now()),('Alcatel','activo',now())
ON CONFLICT DO NOTHING;

INSERT INTO dimension_tech.modelos(marca_id,nombre,codigo_fabricante,variante,estado,creado_en)
SELECT b.id,v.nombre,v.codigo,NULL,'activo',now()
FROM (VALUES
 ('Samsung','Galaxy A07',NULL),('Samsung','Galaxy A25 4G',NULL),('Samsung','Galaxy A25 5G',NULL),
 ('Samsung','Galaxy A35',NULL),('Samsung','Galaxy A53',NULL),('Samsung','Galaxy A55',NULL),
 ('Samsung','Galaxy A70',NULL),('Samsung','Galaxy A71',NULL),('Samsung','Galaxy S21 FE',NULL),
 ('Samsung','Galaxy S23 FE',NULL),('Samsung','Galaxy S24 FE',NULL),('Samsung','Galaxy M15',NULL),
 ('Samsung','Galaxy M16',NULL),
 ('Motorola','Moto G06',NULL),('Motorola','Moto G14',NULL),('Motorola','Moto G30',NULL),
 ('Motorola','Moto G34',NULL),('Motorola','Moto G56 5G',NULL),('Motorola','Moto G60s',NULL),
 ('Motorola','Moto Edge 40 Neo',NULL),('Motorola','Moto Edge 50 5G',NULL),
 ('Motorola','Moto Edge 50 Pro',NULL),('Motorola','Moto Edge 60',NULL),
 ('Motorola','Moto Edge 60 Fusion',NULL),('Motorola','Moto Edge 60s',NULL),
 ('Xiaomi','Redmi 10',NULL),('Xiaomi','Redmi 12',NULL),('Xiaomi','Redmi Note 10',NULL),
 ('Xiaomi','Redmi Note 11',NULL),('Xiaomi','Redmi Note 12',NULL),('Xiaomi','Redmi Note 13',NULL),
 ('Realme','C51',NULL),('Realme','C53',NULL),('Realme','Note 50',NULL),
 ('Infinix','Hot 40',NULL),('Infinix','Hot 40 Pro',NULL),('Infinix','Hot 50i',NULL),
 ('Tecno','Spark 20 Pro',NULL),('Tecno','Spark 20C',NULL),
 ('ZTE','Blade A52',NULL),('ZTE','Blade A54',NULL),('ZTE','Blade A72',NULL),
 ('ZTE','Blade A34',NULL),('ZTE','Blade A74',NULL),('ZTE','Blade V50 Design 4G',NULL),
 ('ZTE','Axon 50 Lite',NULL),('ZTE','Blade V60 Design',NULL)
) v(marca,nombre,codigo)
JOIN dimension_tech.marcas b ON lower(b.nombre)=lower(v.marca)
ON CONFLICT DO NOTHING;

INSERT INTO dimension_tech.categorias_productos
(codigo,nombre,descripcion,orden_visual,activa,creado_en)
VALUES ('REP_BATERIA','Baterías','Baterías por código de celda y modelos compatibles.',30,true,now())
ON CONFLICT (codigo) DO NOTHING;

INSERT INTO dimension_tech.productos
(sku,nombre,descripcion,categoria_id,tipo_producto,unidad_medida,controla_stock,
 permite_stock_negativo,requiere_numero_serie,stock_minimo,estado,creado_en,actualizado_en)
SELECT v.sku,v.nombre,v.descripcion,c.id,'repuesto','unidad',true,false,false,0,'activo',now(),now()
FROM (VALUES
 ('REP-MOD-SAM-A03-A035','Módulo Samsung Galaxy A03 A035','Módulo publicado para A035; confirmar calidad, marco y revisión.','REP_MODULO'),
 ('REP-MOD-SAM-A07','Módulo Samsung Galaxy A07','Referencia comercial publicada; confirmar código exacto del equipo.','REP_MODULO'),
 ('REP-MOD-MOT-G06','Módulo Motorola Moto G06','Referencia comercial publicada; confirmar XT y versión.','REP_MODULO'),
 ('REP-MOD-MOT-G23','Módulo Motorola Moto G23 XT2333','Módulo publicado con código XT2333; confirmar marco/calidad.','REP_MODULO'),
 ('REP-MOD-MOT-G32','Módulo Motorola Moto G32 XT2235','Módulo OLED con marco según publicación; confirmar variante.','REP_MODULO'),
 ('REP-MOD-MOT-G42','Módulo Motorola Moto G42 XT2233','Módulo Incell según publicación; confirmar variante.','REP_MODULO'),
 ('REP-MOD-MOT-G56','Módulo Motorola Moto G56 5G','Referencia de proveedor; verificar código XT y calidad.','REP_MODULO'),
 ('REP-MOD-MOT-EDGE40-NEO','Módulo Motorola Edge 40 / Edge 40 Neo / Edge 2024','Grupo publicado por proveedor; validar código exacto y marco.','REP_MODULO'),
 ('REP-MOD-MOT-EDGE50','Módulo Motorola Edge 50 5G / Edge 50 Pro','Grupo publicado por proveedor; validar modelo y revisión.','REP_MODULO'),
 ('REP-MOD-MOT-EDGE60','Módulo Motorola Edge 60 / Edge 60 Fusion / Edge 60s','Grupo publicado por proveedor; validar código exacto.','REP_MODULO'),
 ('REP-MOD-REALME-C51-C53-N50','Módulo Realme C51 / C53 / Note 50','Grupo comercial publicado; validar revisión y flex.','REP_MODULO'),
 ('REP-MOD-INFINIX-TECNO-HOT40','Módulo Infinix Hot 40 / Hot 40 Pro / Tecno Spark 20 Pro','Grupo comercial publicado; validar código de cada equipo.','REP_MODULO'),
 ('REP-MOD-ZTE-A52-A72','Módulo ZTE Blade A52 / A72','Grupo comercial publicado; validar versión y flex.','REP_MODULO'),
 ('REP-MOD-ZTE-A34-A54-A74','Módulo ZTE Blade A34 / A54 / A74','Grupo comercial publicado; validar revisión y marco.','REP_MODULO'),
 ('REP-MOD-ZTE-V50-AXON50','Módulo ZTE Blade V50 Design 4G / Axon 50 Lite','Grupo comercial publicado; confirmar código de modelo.','REP_MODULO'),
 ('REP-MOD-ZTE-V60','Módulo ZTE Blade V60 Design','Referencia comercial publicada; validar revisión.','REP_MODULO'),
 ('REP-BAT-MOT-PC50-G14-G54','Batería Motorola PC50 Moto G14 / G54','Referencia de celda PC50 publicada para G14/G54; cotejar código impreso en batería original.','REP_BATERIA')
) v(sku,nombre,descripcion,categoria)
JOIN dimension_tech.categorias_productos c ON c.codigo=v.categoria
ON CONFLICT (sku) DO NOTHING;

WITH rel AS (
 SELECT p.id producto_id,b.id marca_id,m.id modelo_id,x.proveedor,x.url,x.ref
 FROM (VALUES
  ('REP-MOD-SAM-A03-A035','Samsung','Galaxy A03','Comercial Antártica','https://www.comercialantartica.com/shop','Módulo Samsung A03 A035 OLED'),
  ('REP-MOD-SAM-A07','Samsung','Galaxy A07','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Samsung A07'),
  ('REP-MOD-MOT-G06','Motorola','Moto G06','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Motorola G06'),
  ('REP-MOD-MOT-G23','Motorola','Moto G23','Comercial Antártica','https://www.comercialantartica.com/shop','Módulo Motorola G23 XT2333'),
  ('REP-MOD-MOT-G32','Motorola','Moto G32','Comercial Antártica','https://www.comercialantartica.com/shop','Módulo Motorola G32 XT2235 OLED con marco'),
  ('REP-MOD-MOT-G42','Motorola','Moto G42','Comercial Antártica','https://www.comercialantartica.com/shop','Módulo Motorola G42 XT2233 Incell'),
  ('REP-MOD-MOT-G56','Motorola','Moto G56 5G','Koyology','https://koyology.com/','Módulo Motorola G56 5G'),
  ('REP-MOD-MOT-EDGE40-NEO','Motorola','Moto Edge 40 Neo','Koyology','https://koyology.com/','Módulo Edge 40 / Edge 40 Neo / Edge 2024'),
  ('REP-MOD-MOT-EDGE50','Motorola','Moto Edge 50 5G','Koyology','https://koyology.com/','Módulo Edge 50 5G / Edge 50 Pro'),
  ('REP-MOD-MOT-EDGE50','Motorola','Moto Edge 50 Pro','Koyology','https://koyology.com/','Módulo Edge 50 5G / Edge 50 Pro'),
  ('REP-MOD-MOT-EDGE60','Motorola','Moto Edge 60','Koyology','https://koyology.com/','Módulo Edge 60 / Edge 60 Fusion / Edge 60s'),
  ('REP-MOD-MOT-EDGE60','Motorola','Moto Edge 60 Fusion','Koyology','https://koyology.com/','Módulo Edge 60 / Edge 60 Fusion / Edge 60s'),
  ('REP-MOD-MOT-EDGE60','Motorola','Moto Edge 60s','Koyology','https://koyology.com/','Módulo Edge 60 / Edge 60 Fusion / Edge 60s'),
  ('REP-MOD-REALME-C51-C53-N50','Realme','C51','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Realme C51/C53/Note 50'),
  ('REP-MOD-REALME-C51-C53-N50','Realme','C53','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Realme C51/C53/Note 50'),
  ('REP-MOD-REALME-C51-C53-N50','Realme','Note 50','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Realme C51/C53/Note 50'),
  ('REP-MOD-INFINIX-TECNO-HOT40','Infinix','Hot 40','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Infinix Hot 40/Hot 40 Pro/Spark 20 Pro'),
  ('REP-MOD-INFINIX-TECNO-HOT40','Infinix','Hot 40 Pro','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Infinix Hot 40/Hot 40 Pro/Spark 20 Pro'),
  ('REP-MOD-INFINIX-TECNO-HOT40','Tecno','Spark 20 Pro','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Infinix Hot 40/Hot 40 Pro/Spark 20 Pro'),
  ('REP-MOD-ZTE-A52-A72','ZTE','Blade A52','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A52/A72'),
  ('REP-MOD-ZTE-A52-A72','ZTE','Blade A72','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A52/A72'),
  ('REP-MOD-ZTE-A34-A54-A74','ZTE','Blade A34','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A34/A54/A74'),
  ('REP-MOD-ZTE-A34-A54-A74','ZTE','Blade A54','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A34/A54/A74'),
  ('REP-MOD-ZTE-A34-A54-A74','ZTE','Blade A74','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A34/A54/A74'),
  ('REP-MOD-ZTE-V50-AXON50','ZTE','Blade V50 Design 4G','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE Blade V50 Design 4G/Axon 50 Lite'),
  ('REP-MOD-ZTE-V50-AXON50','ZTE','Axon 50 Lite','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE Blade V50 Design 4G/Axon 50 Lite'),
  ('REP-MOD-ZTE-V60','ZTE','Blade V60 Design','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE Blade V60 Design'),
  ('REP-BAT-MOT-PC50-G14-G54','Motorola','Moto G14','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Batería Motorola G14/G54 (PC50)'),
  ('REP-BAT-MOT-PC50-G14-G54','Motorola','Moto G54','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Batería Motorola G14/G54 (PC50)')
 ) x(sku,marca,modelo,proveedor,url,ref)
 JOIN dimension_tech.productos p ON p.sku=x.sku
 JOIN dimension_tech.marcas b ON lower(b.nombre)=lower(x.marca)
 JOIN dimension_tech.modelos m ON m.marca_id=b.id AND m.nombre=x.modelo
)
INSERT INTO dimension_tech.productos_compatibilidades
(producto_id,modelo_id,tipo_compatibilidad,observaciones,validado)
SELECT producto_id,modelo_id,'compatible',
 'Grupo de compatibilidad publicado por proveedor. Sugerencia pendiente de cotejo de código de modelo, revisión, flex, marco y conector.',
 false
FROM rel
ON CONFLICT DO NOTHING;

WITH src AS (
 SELECT pc.id pc_id,p.sku,b.nombre marca,m.nombre modelo,x.proveedor,x.url,x.ref
 FROM (VALUES
  ('REP-MOD-SAM-A03-A035','Samsung','Galaxy A03','Comercial Antártica','https://www.comercialantartica.com/shop','Módulo Samsung A03 A035 OLED'),
  ('REP-MOD-SAM-A07','Samsung','Galaxy A07','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Samsung A07'),
  ('REP-MOD-MOT-G06','Motorola','Moto G06','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Motorola G06'),
  ('REP-MOD-MOT-G23','Motorola','Moto G23','Comercial Antártica','https://www.comercialantartica.com/shop','Módulo Motorola G23 XT2333'),
  ('REP-MOD-MOT-G32','Motorola','Moto G32','Comercial Antártica','https://www.comercialantartica.com/shop','Módulo Motorola G32 XT2235 OLED con marco'),
  ('REP-MOD-MOT-G42','Motorola','Moto G42','Comercial Antártica','https://www.comercialantartica.com/shop','Módulo Motorola G42 XT2233 Incell'),
  ('REP-MOD-MOT-G56','Motorola','Moto G56 5G','Koyology','https://koyology.com/','Módulo Motorola G56 5G'),
  ('REP-MOD-MOT-EDGE40-NEO','Motorola','Moto Edge 40 Neo','Koyology','https://koyology.com/','Módulo Edge 40 / Edge 40 Neo / Edge 2024'),
  ('REP-MOD-MOT-EDGE50','Motorola','Moto Edge 50 5G','Koyology','https://koyology.com/','Módulo Edge 50 5G / Edge 50 Pro'),
  ('REP-MOD-MOT-EDGE50','Motorola','Moto Edge 50 Pro','Koyology','https://koyology.com/','Módulo Edge 50 5G / Edge 50 Pro'),
  ('REP-MOD-MOT-EDGE60','Motorola','Moto Edge 60','Koyology','https://koyology.com/','Módulo Edge 60 / Edge 60 Fusion / Edge 60s'),
  ('REP-MOD-MOT-EDGE60','Motorola','Moto Edge 60 Fusion','Koyology','https://koyology.com/','Módulo Edge 60 / Edge 60 Fusion / Edge 60s'),
  ('REP-MOD-MOT-EDGE60','Motorola','Moto Edge 60s','Koyology','https://koyology.com/','Módulo Edge 60 / Edge 60 Fusion / Edge 60s'),
  ('REP-MOD-REALME-C51-C53-N50','Realme','C51','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Realme C51/C53/Note 50'),
  ('REP-MOD-REALME-C51-C53-N50','Realme','C53','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Realme C51/C53/Note 50'),
  ('REP-MOD-REALME-C51-C53-N50','Realme','Note 50','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Realme C51/C53/Note 50'),
  ('REP-MOD-INFINIX-TECNO-HOT40','Infinix','Hot 40','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Infinix Hot 40/Hot 40 Pro/Spark 20 Pro'),
  ('REP-MOD-INFINIX-TECNO-HOT40','Infinix','Hot 40 Pro','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Infinix Hot 40/Hot 40 Pro/Spark 20 Pro'),
  ('REP-MOD-INFINIX-TECNO-HOT40','Tecno','Spark 20 Pro','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo Infinix Hot 40/Hot 40 Pro/Spark 20 Pro'),
  ('REP-MOD-ZTE-A52-A72','ZTE','Blade A52','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A52/A72'),
  ('REP-MOD-ZTE-A52-A72','ZTE','Blade A72','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A52/A72'),
  ('REP-MOD-ZTE-A34-A54-A74','ZTE','Blade A34','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A34/A54/A74'),
  ('REP-MOD-ZTE-A34-A54-A74','ZTE','Blade A54','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A34/A54/A74'),
  ('REP-MOD-ZTE-A34-A54-A74','ZTE','Blade A74','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE A34/A54/A74'),
  ('REP-MOD-ZTE-V50-AXON50','ZTE','Blade V50 Design 4G','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE Blade V50 Design 4G/Axon 50 Lite'),
  ('REP-MOD-ZTE-V50-AXON50','ZTE','Axon 50 Lite','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE Blade V50 Design 4G/Axon 50 Lite'),
  ('REP-MOD-ZTE-V60','ZTE','Blade V60 Design','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Módulo ZTE Blade V60 Design'),
  ('REP-BAT-MOT-PC50-G14-G54','Motorola','Moto G14','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Batería Motorola G14/G54 (PC50)'),
  ('REP-BAT-MOT-PC50-G14-G54','Motorola','Moto G54','Macrocell Mayorista','https://www.macrocellmayorista.com.ar/repuestos','Batería Motorola G14/G54 (PC50)')
 ) x(sku,marca,modelo,proveedor,url,ref)
 JOIN dimension_tech.productos p ON p.sku=x.sku
 JOIN dimension_tech.marcas b ON lower(b.nombre)=lower(x.marca)
 JOIN dimension_tech.modelos m ON m.marca_id=b.id AND m.nombre=x.modelo
 JOIN dimension_tech.productos_compatibilidades pc ON pc.producto_id=p.id AND pc.modelo_id=m.id
)
INSERT INTO dimension_tech.productos_compatibilidades_fuentes
(producto_compatibilidad_id,proveedor_nombre,url_fuente,referencia_publicada,estado_revision,observaciones)
SELECT pc_id,proveedor,url,ref,'pendiente',
 'Referencia pública de proveedor. Compatibilidad pendiente de verificación física por el técnico.'
FROM src
ON CONFLICT DO NOTHING;

COMMIT;
