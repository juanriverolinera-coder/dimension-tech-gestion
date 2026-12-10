BEGIN;

ALTER TABLE dimension_tech.productos
    ADD COLUMN precio_venta_ars NUMERIC(18,2),
    ADD COLUMN precio_venta_usd NUMERIC(18,2),
    ADD CONSTRAINT ck_productos_precios_b2_no_negativos CHECK (
        (precio_venta_ars IS NULL OR precio_venta_ars >= 0)
        AND (precio_venta_usd IS NULL OR precio_venta_usd >= 0)
    );

COMMIT;
