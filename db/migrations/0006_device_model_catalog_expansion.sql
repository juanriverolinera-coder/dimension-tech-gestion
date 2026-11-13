-- Ampliación del catálogo de modelos basada en catálogos públicos de mayoristas.
-- Son modelos seleccionables; la existencia de repuestos compatibles depende de una relación específica.
BEGIN;
INSERT INTO dimension_tech.modelos(marca_id,nombre,codigo_fabricante,variante,estado,creado_en)
SELECT b.id,v.nombre,NULL,NULL,'activo',now()
FROM (VALUES
 ('Apple','iPhone 8'),('Apple','iPhone 8 Plus'),('Apple','iPhone X'),('Apple','iPhone XR'),
 ('Apple','iPhone XS'),('Apple','iPhone XS Max'),('Apple','iPhone 11'),('Apple','iPhone 11 Pro'),
 ('Apple','iPhone 11 Pro Max'),('Apple','iPhone 12'),('Apple','iPhone 12 mini'),('Apple','iPhone 12 Pro'),
 ('Apple','iPhone 12 Pro Max'),('Apple','iPhone 13'),('Apple','iPhone 13 mini'),('Apple','iPhone 13 Pro'),
 ('Apple','iPhone 13 Pro Max'),('Apple','iPhone 14'),('Apple','iPhone 14 Plus'),('Apple','iPhone 14 Pro'),
 ('Apple','iPhone 14 Pro Max'),('Apple','iPhone 15'),('Apple','iPhone 15 Plus'),('Apple','iPhone 15 Pro'),
 ('Apple','iPhone 15 Pro Max'),('Apple','iPhone 16'),('Apple','iPhone 16e'),('Apple','iPhone 16 Plus'),
 ('Apple','iPhone 16 Pro'),('Apple','iPhone 16 Pro Max'),('Apple','iPhone 17'),('Apple','iPhone 17 Pro'),
 ('Apple','iPhone 17 Pro Max'),
 ('Samsung','Galaxy A33'),('Samsung','Galaxy A34'),('Samsung','Galaxy A52 5G'),
 ('Samsung','Galaxy A54'),('Samsung','Galaxy A71'),('Samsung','Galaxy A72'),
 ('Samsung','Galaxy M12'),('Samsung','Galaxy M13'),('Samsung','Galaxy M33'),
 ('Samsung','Galaxy S20 FE'),('Samsung','Galaxy S23 Ultra'),('Samsung','Galaxy S25 Ultra'),
 ('Motorola','Moto G8 Power'),('Motorola','Moto G8 Play'),('Motorola','Moto G9 Plus'),
 ('Motorola','Moto G9 Power'),('Motorola','Moto G13'),('Motorola','Moto G20'),
 ('Motorola','Moto G22'),('Motorola','Moto G23'),('Motorola','Moto G31'),
 ('Motorola','Moto G32'),('Motorola','Moto G41'),('Motorola','Moto G42'),
 ('Motorola','Moto G51'),('Motorola','Moto G52'),('Motorola','Moto G54'),
 ('Motorola','Moto G60'),('Motorola','Moto G71'),('Motorola','Moto G72'),
 ('Motorola','Moto G82'),('Motorola','Moto G84'),('Motorola','Moto Edge 40'),
 ('Motorola','Moto Edge 50'),
 ('Xiaomi','Redmi 9'),('Xiaomi','Redmi 10'),('Xiaomi','Redmi 12'),
 ('Xiaomi','Redmi Note 8'),('Xiaomi','Redmi Note 10'),('Xiaomi','Redmi Note 11'),
 ('Xiaomi','Redmi Note 12'),('Xiaomi','Redmi Note 13'),
 ('Huawei','P30'),('Huawei','P30 Lite'),('Huawei','Y9 2019'),('Huawei','Y9 Prime 2019'),
 ('TCL','30 SE'),('TCL','40 SE'),('ZTE','Blade A31'),('ZTE','Blade A51'),
 ('Infinix','Hot 30i'),('Tecno','Spark 10')
) AS v(marca,nombre)
JOIN dimension_tech.marcas b ON lower(b.nombre)=lower(v.marca)
ON CONFLICT DO NOTHING;
COMMIT;
