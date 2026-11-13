-- DIMENSION TECH — catálogo inicial de equipos y equivalencias de repuestos
-- Fuentes comerciales consultadas: fichas públicas de proveedores; no implica stock ni validación física.
-- Toda compatibilidad importada queda pendiente de verificación técnica en el taller.
BEGIN;
SET search_path TO dimension_tech, public;

CREATE UNIQUE INDEX IF NOT EXISTS uq_marcas_nombre_catalogo
  ON dimension_tech.marcas (lower(nombre));

CREATE TABLE IF NOT EXISTS dimension_tech.productos_compatibilidades_fuentes (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  producto_compatibilidad_id UUID NOT NULL
    REFERENCES dimension_tech.productos_compatibilidades(id) ON DELETE RESTRICT,
  proveedor_nombre VARCHAR(120) NOT NULL,
  url_fuente TEXT NOT NULL,
  referencia_publicada TEXT NOT NULL,
  consultado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
  estado_revision VARCHAR(20) NOT NULL DEFAULT 'pendiente',
  observaciones TEXT,
  CONSTRAINT ck_productos_compatibilidades_fuentes_estado
    CHECK (estado_revision IN ('pendiente','corroborada','discrepancia','obsoleta'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_productos_compatibilidades_fuente_ref
  ON dimension_tech.productos_compatibilidades_fuentes(producto_compatibilidad_id, proveedor_nombre, url_fuente, referencia_publicada);

INSERT INTO dimension_tech.marcas(nombre, estado, creado_en)
VALUES
 ('Samsung','activo',now()),('Motorola','activo',now()),('Xiaomi','activo',now()),
 ('Apple','activo',now()),('Huawei','activo',now()),('TCL','activo',now()),
 ('ZTE','activo',now()),('Infinix','activo',now()),('Tecno','activo',now()),
 ('Nokia','activo',now()),('LG','activo',now()),('Sony','activo',now())
ON CONFLICT DO NOTHING;

INSERT INTO dimension_tech.modelos(marca_id,nombre,codigo_fabricante,variante,estado,creado_en)
SELECT m.id,v.nombre,v.codigo,v.variante,'activo',now()
FROM (VALUES
 ('Samsung','Galaxy A02','SM-A022',NULL),
 ('Samsung','Galaxy A02s','SM-A025',NULL),
 ('Samsung','Galaxy A03','SM-A035',NULL),
 ('Samsung','Galaxy A03 Core','SM-A032',NULL),
 ('Samsung','Galaxy A03s','SM-A037',NULL),
 ('Samsung','Galaxy A04','SM-A045',NULL),
 ('Samsung','Galaxy A04e','SM-A042',NULL),
 ('Samsung','Galaxy A04s','SM-A047',NULL),
 ('Samsung','Galaxy A05','SM-A055',NULL),
 ('Samsung','Galaxy A05s','SM-A057',NULL),
 ('Samsung','Galaxy A06','SM-A065',NULL),
 ('Samsung','Galaxy A10s','SM-A107',NULL),
 ('Samsung','Galaxy A12','SM-A125',NULL),
 ('Samsung','Galaxy A13','SM-A135',NULL),
 ('Samsung','Galaxy A14 4G','SM-A145',NULL),
 ('Samsung','Galaxy A14 5G','SM-A146',NULL),
 ('Samsung','Galaxy A15 4G','SM-A155',NULL),
 ('Samsung','Galaxy A16 4G','SM-A165',NULL),
 ('Samsung','Galaxy A20','SM-A205',NULL),
 ('Samsung','Galaxy A21s','SM-A217',NULL),
 ('Samsung','Galaxy A22 4G','SM-A225',NULL),
 ('Samsung','Galaxy A22 5G','SM-A226',NULL),
 ('Samsung','Galaxy A23 4G','SM-A235',NULL),
 ('Samsung','Galaxy A23 5G','SM-A236',NULL),
 ('Samsung','Galaxy A24','SM-A245',NULL),
 ('Samsung','Galaxy A30','SM-A305',NULL),
 ('Samsung','Galaxy A30s','SM-A307',NULL),
 ('Samsung','Galaxy A31','SM-A315',NULL),
 ('Samsung','Galaxy A32','SM-A325','4G'),
 ('Samsung','Galaxy A50','SM-A505',NULL),
 ('Samsung','Galaxy A51','SM-A515',NULL),
 ('Samsung','Galaxy A52','SM-A525',NULL),
 ('Motorola','Moto E13',NULL,NULL),
 ('Motorola','Moto E14',NULL,NULL),
 ('Motorola','Moto E15',NULL,NULL),
 ('Motorola','Moto E20',NULL,NULL),
 ('Motorola','Moto E22',NULL,NULL),
 ('Xiaomi','Redmi 9A',NULL,NULL),
 ('Xiaomi','Redmi 13C',NULL,NULL),
 ('Xiaomi','Redmi Note 9 Pro',NULL,NULL)
) AS v(marca,nombre,codigo,variante)
JOIN dimension_tech.marcas m ON lower(m.nombre)=lower(v.marca)
ON CONFLICT DO NOTHING;

INSERT INTO dimension_tech.categorias_productos
(codigo,nombre,descripcion,orden_visual,activa,creado_en)
VALUES
 ('REP_MODULO','Módulos y pantallas','Pantallas y conjuntos display por modelo y variante.',10,true,now()),
 ('REP_CARGA','Placas y pines de carga','Subplacas, flex y conectores de carga; distinguir USB-C y micro USB.',20,true,now())
ON CONFLICT (codigo) DO NOTHING;

-- Catálogo de repuestos: se crean fichas sin precio ni existencia inicial.
-- El SKU identifica el conjunto comercial exacto; las equivalencias se cargan por separado.
INSERT INTO dimension_tech.productos
(sku,nombre,descripcion,categoria_id,tipo_producto,unidad_medida,controla_stock,
 permite_stock_negativo,requiere_numero_serie,stock_minimo,estado,creado_en,actualizado_en)
SELECT v.sku,v.nombre,v.descripcion,c.id,'repuesto','unidad',true,false,false,0,'activo',now(),now()
FROM (VALUES
 ('REP-MOD-SAM-A02','Módulo Samsung Galaxy A02','Referencia de proveedor; confirmar código exacto y versión antes de instalar.','REP_MODULO'),
 ('REP-MOD-SAM-A02S-A03-A03S','Módulo Samsung A02s / A03 / A03s','Grupo de compatibilidad publicado por proveedores; no extender a A03 Core ni A04e. Verificar flex, marco y revisión.','REP_MODULO'),
 ('REP-MOD-SAM-A03CORE','Módulo Samsung Galaxy A03 Core','Producto separado del A03 y A03s. Confirmar código de placa/display.','REP_MODULO'),
 ('REP-MOD-SAM-A04','Módulo Samsung Galaxy A04','Referencia de proveedor; confirmar variante y si incluye marco.','REP_MODULO'),
 ('REP-MOD-SAM-A04E','Módulo Samsung Galaxy A04e','Referencia individual; no asumir equivalencia con A03/A03s.','REP_MODULO'),
 ('REP-MOD-SAM-A04S','Módulo Samsung Galaxy A04s','Referencia individual; confirmar versión y marco.','REP_MODULO'),
 ('REP-MOD-SAM-A05','Módulo Samsung Galaxy A05','Referencia de proveedor; confirmar versión y marco.','REP_MODULO'),
 ('REP-MOD-SAM-A05S','Módulo Samsung Galaxy A05s','Referencia de proveedor; confirmar versión y marco.','REP_MODULO'),
 ('REP-MOD-SAM-A06','Módulo Samsung Galaxy A06','Referencia de proveedor; confirmar versión y marco.','REP_MODULO'),
 ('REP-MOD-SAM-A12','Módulo Samsung Galaxy A12','Referencia de proveedor; confirmar código exacto.','REP_MODULO'),
 ('REP-MOD-SAM-A13','Módulo Samsung Galaxy A13','Referencia de proveedor; confirmar código exacto.','REP_MODULO'),
 ('REP-MOD-SAM-A14-5G','Módulo Samsung Galaxy A14 5G','No intercambiar con A14 4G sin validación expresa.','REP_MODULO'),
 ('REP-MOD-SAM-A21S','Módulo Samsung Galaxy A21s','Referencia de proveedor; confirmar marco y revisión.','REP_MODULO'),
 ('REP-MOD-SAM-A22-5G','Módulo Samsung Galaxy A22 5G','No intercambiar con A22 4G sin validación expresa.','REP_MODULO'),
 ('REP-MOD-SAM-A23-4G','Módulo Samsung Galaxy A23 4G','No intercambiar con A23 5G sin validación expresa.','REP_MODULO'),
 ('REP-MOD-SAM-A23-5G','Módulo Samsung Galaxy A23 5G','No intercambiar con A23 4G sin validación expresa.','REP_MODULO'),
 ('REP-MOD-XIA-REDMI13C','Módulo Xiaomi Redmi 13C','Referencia de proveedor; confirmar versión y marco.','REP_MODULO'),
 ('REP-MOD-XIA-REDMI9A','Módulo Xiaomi Redmi 9A','Referencia de proveedor; confirmar versión y marco.','REP_MODULO'),
 ('REP-MOD-XIA-NOTE9PRO','Módulo Xiaomi Redmi Note 9 Pro','Referencia de proveedor; confirmar variante regional.','REP_MODULO'),
 ('REP-PIN-SAM-A02','Placa de carga Samsung Galaxy A02','Placa inferior de carga; confirmar conector, flex y revisión de placa.','REP_CARGA'),
 ('REP-PIN-SAM-A02S','Placa de carga Samsung Galaxy A02s','No asumir equivalencia con A02.','REP_CARGA'),
 ('REP-PIN-SAM-A03','Placa de carga Samsung Galaxy A03','Modelo A035; separado de A03 Core y A03s.','REP_CARGA'),
 ('REP-PIN-SAM-A03CORE','Placa de carga Samsung Galaxy A03 Core','Modelo A032; separado de A03 y A03s.','REP_CARGA'),
 ('REP-PIN-SAM-A03S','Placa de carga Samsung Galaxy A03s','Modelo A037; separado de A03 y A03 Core.','REP_CARGA'),
 ('REP-PIN-SAM-A04E','Placa de carga Samsung Galaxy A04e','Modelo A042; confirmar ficha exacta.','REP_CARGA'),
 ('REP-PIN-SAM-A04S','Placa de carga Samsung Galaxy A04s','Modelo A047; confirmar ficha exacta.','REP_CARGA'),
 ('REP-PIN-SAM-A05','Placa de carga Samsung Galaxy A05','Confirmar revisión, conector y accesorios de la subplaca.','REP_CARGA'),
 ('REP-PIN-SAM-A10S','Placa de carga Samsung Galaxy A10s','Proveedor advierte distintas versiones; cotejar la subplaca instalada.','REP_CARGA'),
 ('REP-PIN-SAM-A12','Placa de carga Samsung Galaxy A12','Confirmar código de modelo y revisión.','REP_CARGA'),
 ('REP-PIN-SAM-A13','Placa de carga Samsung Galaxy A13','Confirmar código de modelo y revisión.','REP_CARGA'),
 ('REP-PIN-SAM-A14-4G','Placa de carga Samsung Galaxy A14 4G','No intercambiar con A14 5G sin validación.','REP_CARGA'),
 ('REP-PIN-SAM-A14-5G','Placa de carga Samsung Galaxy A14 5G','No intercambiar con A14 4G sin validación.','REP_CARGA'),
 ('REP-PIN-SAM-A15','Placa de carga Samsung Galaxy A15','Confirmar revisión y variante regional.','REP_CARGA'),
 ('REP-PIN-SAM-A16-4G','Placa de carga Samsung Galaxy A16 4G','Confirmar revisión y variante regional.','REP_CARGA'),
 ('REP-PIN-MOT-E13','Placa de carga Motorola Moto E13','Confirmar conector, micrófono y revisión de subplaca.','REP_CARGA'),
 ('REP-PIN-MOT-E14','Placa de carga Motorola Moto E14','Confirmar conector, micrófono y revisión de subplaca.','REP_CARGA'),
 ('REP-PIN-MOT-E15','Placa de carga Motorola Moto E15','Confirmar conector, micrófono y revisión de subplaca.','REP_CARGA'),
 ('REP-PIN-MOT-E20','Placa de carga Motorola Moto E20','Confirmar conector, micrófono y revisión de subplaca.','REP_CARGA'),
 ('REP-PIN-MOT-E22','Placa de carga Motorola Moto E22','Confirmar conector, micrófono y revisión de subplaca.','REP_CARGA')
) AS v(sku,nombre,descripcion,categoria)
JOIN dimension_tech.categorias_productos c ON c.codigo=v.categoria
ON CONFLICT (sku) DO NOTHING;

-- Relaciones de equivalencia publicadas. Se dejan NO validadas: solo son sugerencias para recepción.
WITH rel AS (
 SELECT p.id producto_id, m.id modelo_id, 'compatible'::varchar(20) tipo,
        v.proveedor, v.url, v.referencia
 FROM (VALUES
  ('REP-MOD-SAM-A02','Samsung','Galaxy A02','Lalo Cell','https://lalocell.com.ar/','Módulo Samsung A02'),
  ('REP-MOD-SAM-A02S-A03-A03S','Samsung','Galaxy A02s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A03/A03S/A02S universal CT'),
  ('REP-MOD-SAM-A02S-A03-A03S','Samsung','Galaxy A03','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A03/A03S/A02S universal CT'),
  ('REP-MOD-SAM-A02S-A03-A03S','Samsung','Galaxy A03s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A03/A03S/A02S universal CT'),
  ('REP-MOD-SAM-A03CORE','Samsung','Galaxy A03 Core','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A03 Core CT'),
  ('REP-MOD-SAM-A04','Samsung','Galaxy A04','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A04 CT'),
  ('REP-MOD-SAM-A04E','Samsung','Galaxy A04e','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A04E CT'),
  ('REP-MOD-SAM-A04S','Samsung','Galaxy A04s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A04S CT'),
  ('REP-MOD-SAM-A05','Samsung','Galaxy A05','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A05 CT'),
  ('REP-MOD-SAM-A05S','Samsung','Galaxy A05s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A05S CT'),
  ('REP-MOD-SAM-A06','Samsung','Galaxy A06','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A06 CT'),
  ('REP-MOD-SAM-A12','Samsung','Galaxy A12','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A12 A125 con marco CT'),
  ('REP-MOD-SAM-A13','Samsung','Galaxy A13','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A13 CT'),
  ('REP-MOD-SAM-A14-5G','Samsung','Galaxy A14 5G','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A14 5G CT'),
  ('REP-MOD-SAM-A21S','Samsung','Galaxy A21s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A21S CT'),
  ('REP-MOD-SAM-A22-5G','Samsung','Galaxy A22 5G','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A22 5G CT'),
  ('REP-MOD-SAM-A23-4G','Samsung','Galaxy A23 4G','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A23 CT'),
  ('REP-MOD-SAM-A23-5G','Samsung','Galaxy A23 5G','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A23 5G CT'),
  ('REP-MOD-XIA-REDMI13C','Xiaomi','Redmi 13C','Cover Tec','https://covertec.ar/cover-tec','Módulo Xiaomi Redmi 13C CT'),
  ('REP-MOD-XIA-REDMI9A','Xiaomi','Redmi 9A','Cover Tec','https://covertec.ar/cover-tec','Módulo Xiaomi Redmi 9A CT'),
  ('REP-MOD-XIA-NOTE9PRO','Xiaomi','Redmi Note 9 Pro','Cover Tec','https://covertec.ar/cover-tec','Módulo Xiaomi Redmi Note 9 Pro CT'),
  ('REP-PIN-SAM-A02','Samsung','Galaxy A02','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A02'),
  ('REP-PIN-SAM-A02S','Samsung','Galaxy A02s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A02s A025'),
  ('REP-PIN-SAM-A03','Samsung','Galaxy A03','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A03 A035'),
  ('REP-PIN-SAM-A03CORE','Samsung','Galaxy A03 Core','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A03 Core A032'),
  ('REP-PIN-SAM-A03S','Samsung','Galaxy A03s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A03s A037'),
  ('REP-PIN-SAM-A04E','Samsung','Galaxy A04e','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A04e A042'),
  ('REP-PIN-SAM-A04S','Samsung','Galaxy A04s','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A04S'),
  ('REP-PIN-SAM-A05','Samsung','Galaxy A05','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A05'),
  ('REP-PIN-SAM-A10S','Samsung','Galaxy A10s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A10s A107; el proveedor advierte variantes de placa'),
  ('REP-PIN-SAM-A12','Samsung','Galaxy A12','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A12/A125/A127'),
  ('REP-PIN-SAM-A13','Samsung','Galaxy A13','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A13 A135'),
  ('REP-PIN-SAM-A14-4G','Samsung','Galaxy A14 4G','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A14 A145'),
  ('REP-PIN-SAM-A14-5G','Samsung','Galaxy A14 5G','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A14 A146; variante 5G'),
  ('REP-PIN-SAM-A15','Samsung','Galaxy A15 4G','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A15'),
  ('REP-PIN-SAM-A16-4G','Samsung','Galaxy A16 4G','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A16 4G'),
  ('REP-PIN-MOT-E13','Motorola','Moto E13','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E13'),
  ('REP-PIN-MOT-E14','Motorola','Moto E14','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E14'),
  ('REP-PIN-MOT-E15','Motorola','Moto E15','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E15'),
  ('REP-PIN-MOT-E20','Motorola','Moto E20','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E20'),
  ('REP-PIN-MOT-E22','Motorola','Moto E22','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E22')
 ) v(sku,marca,modelo,proveedor,url,referencia)
 JOIN dimension_tech.productos p ON p.sku=v.sku
 JOIN dimension_tech.marcas b ON lower(b.nombre)=lower(v.marca)
 JOIN dimension_tech.modelos m ON m.marca_id=b.id AND m.nombre=v.modelo
)
INSERT INTO dimension_tech.productos_compatibilidades
(producto_id,modelo_id,tipo_compatibilidad,observaciones,validado)
SELECT producto_id,modelo_id,tipo,
       'Sugerencia importada de catálogo público. Verificar código de modelo, revisión, flex, marco y conector físicamente antes de comprar/instalar.',
       false
FROM rel
ON CONFLICT DO NOTHING;

WITH src AS (
 SELECT pc.id pc_id, p.sku, b.nombre marca, m.nombre modelo, x.proveedor, x.url, x.referencia
 FROM (VALUES
  ('REP-MOD-SAM-A02','Samsung','Galaxy A02','Lalo Cell','https://lalocell.com.ar/','Módulo Samsung A02'),
  ('REP-MOD-SAM-A02S-A03-A03S','Samsung','Galaxy A02s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A03/A03S/A02S universal CT'),
  ('REP-MOD-SAM-A02S-A03-A03S','Samsung','Galaxy A03','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A03/A03S/A02S universal CT'),
  ('REP-MOD-SAM-A02S-A03-A03S','Samsung','Galaxy A03s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A03/A03S/A02S universal CT'),
  ('REP-MOD-SAM-A03CORE','Samsung','Galaxy A03 Core','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A03 Core CT'),
  ('REP-MOD-SAM-A04','Samsung','Galaxy A04','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A04 CT'),
  ('REP-MOD-SAM-A04E','Samsung','Galaxy A04e','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A04E CT'),
  ('REP-MOD-SAM-A04S','Samsung','Galaxy A04s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A04S CT'),
  ('REP-MOD-SAM-A05','Samsung','Galaxy A05','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A05 CT'),
  ('REP-MOD-SAM-A05S','Samsung','Galaxy A05s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A05S CT'),
  ('REP-MOD-SAM-A06','Samsung','Galaxy A06','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A06 CT'),
  ('REP-MOD-SAM-A12','Samsung','Galaxy A12','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A12 A125 con marco CT'),
  ('REP-MOD-SAM-A13','Samsung','Galaxy A13','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A13 CT'),
  ('REP-MOD-SAM-A14-5G','Samsung','Galaxy A14','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A14 5G CT'),
  ('REP-MOD-SAM-A21S','Samsung','Galaxy A21s','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A21S CT'),
  ('REP-MOD-SAM-A22-5G','Samsung','Galaxy A22','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A22 5G CT'),
  ('REP-MOD-SAM-A23-4G','Samsung','Galaxy A23','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A23 CT'),
  ('REP-MOD-SAM-A23-5G','Samsung','Galaxy A23','Cover Tec','https://covertec.ar/cover-tec','Módulo Samsung A23 5G CT'),
  ('REP-MOD-XIA-REDMI13C','Xiaomi','Redmi 13C','Cover Tec','https://covertec.ar/cover-tec','Módulo Xiaomi Redmi 13C CT'),
  ('REP-MOD-XIA-REDMI9A','Xiaomi','Redmi 9A','Cover Tec','https://covertec.ar/cover-tec','Módulo Xiaomi Redmi 9A CT'),
  ('REP-MOD-XIA-NOTE9PRO','Xiaomi','Redmi Note 9 Pro','Cover Tec','https://covertec.ar/cover-tec','Módulo Xiaomi Redmi Note 9 Pro CT'),
  ('REP-PIN-SAM-A02','Samsung','Galaxy A02','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A02'),
  ('REP-PIN-SAM-A02S','Samsung','Galaxy A02s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A02s A025'),
  ('REP-PIN-SAM-A03','Samsung','Galaxy A03','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A03 A035'),
  ('REP-PIN-SAM-A03CORE','Samsung','Galaxy A03 Core','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A03 Core A032'),
  ('REP-PIN-SAM-A03S','Samsung','Galaxy A03s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A03s A037'),
  ('REP-PIN-SAM-A04E','Samsung','Galaxy A04e','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A04e A042'),
  ('REP-PIN-SAM-A04S','Samsung','Galaxy A04s','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A04S'),
  ('REP-PIN-SAM-A05','Samsung','Galaxy A05','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A05'),
  ('REP-PIN-SAM-A10S','Samsung','Galaxy A10s','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A10s A107; variantes'),
  ('REP-PIN-SAM-A12','Samsung','Galaxy A12','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A12/A125/A127'),
  ('REP-PIN-SAM-A13','Samsung','Galaxy A13','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A13 A135'),
  ('REP-PIN-SAM-A14-4G','Samsung','Galaxy A14','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A14 A145'),
  ('REP-PIN-SAM-A14-5G','Samsung','Galaxy A14','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A14 A146'),
  ('REP-PIN-SAM-A15','Samsung','Galaxy A15','Wifix Argentina','https://www.wifixargentina.com.ar/placa-de-carga','Galaxy A15'),
  ('REP-PIN-SAM-A16-4G','Samsung','Galaxy A16','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Samsung A16 4G'),
  ('REP-PIN-MOT-E13','Motorola','Moto E13','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E13'),
  ('REP-PIN-MOT-E14','Motorola','Moto E14','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E14'),
  ('REP-PIN-MOT-E15','Motorola','Moto E15','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E15'),
  ('REP-PIN-MOT-E20','Motorola','Moto E20','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E20'),
  ('REP-PIN-MOT-E22','Motorola','Moto E22','Lalo Cell','https://lalocell.com.ar/placas-de-carga','Placa de carga Motorola E22')
 ) x(sku,marca,modelo,proveedor,url,referencia)
 JOIN dimension_tech.productos p ON p.sku=x.sku
 JOIN dimension_tech.marcas b ON lower(b.nombre)=lower(x.marca)
 JOIN dimension_tech.modelos m ON m.marca_id=b.id AND m.nombre=x.modelo
 JOIN dimension_tech.productos_compatibilidades pc ON pc.producto_id=p.id AND pc.modelo_id=m.id
)
INSERT INTO dimension_tech.productos_compatibilidades_fuentes
(producto_compatibilidad_id,proveedor_nombre,url_fuente,referencia_publicada,estado_revision,observaciones)
SELECT pc_id,proveedor,url,referencia,'pendiente',
       'Fuente comercial consultada para precargar sugerencia. No constituye certificación de compatibilidad ni garantía de disponibilidad.'
FROM src
ON CONFLICT DO NOTHING;

COMMIT;
