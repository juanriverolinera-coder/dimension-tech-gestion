BEGIN;

ALTER TABLE dimension_tech.productos ADD COLUMN IF NOT EXISTS sku_anterior varchar(48);
CREATE UNIQUE INDEX IF NOT EXISTS uq_productos_sku_anterior ON dimension_tech.productos (sku_anterior);
ALTER TABLE dimension_tech.ventas_detalles ADD COLUMN IF NOT EXISTS descripcion_ticket text;

CREATE TABLE IF NOT EXISTS dimension_tech.correlativos_sku (
    prefijo varchar(3) PRIMARY KEY,
    ultimo bigint NOT NULL
);

CREATE OR REPLACE FUNCTION dimension_tech.siguiente_sku(etiqueta text, alternativa text) RETURNS text
LANGUAGE plpgsql AS $$
DECLARE
    prefijo_item text := left(regexp_replace(upper(translate(coalesce(etiqueta, ''),
        'áéíóúüñÁÉÍÓÚÜÑ', 'aeiouunAEIOUUN')), '[^A-Z]', '', 'g'), 3);
    correlativo bigint;
    candidato text;
BEGIN
    IF length(prefijo_item) < 3 THEN
        prefijo_item := alternativa;
    END IF;
    LOOP
        INSERT INTO dimension_tech.correlativos_sku(prefijo, ultimo) VALUES (prefijo_item, 1)
        ON CONFLICT (prefijo) DO UPDATE SET ultimo = correlativos_sku.ultimo + 1
        RETURNING ultimo INTO correlativo;
        candidato := prefijo_item || '-' || lpad(correlativo::text, greatest(3, length(correlativo::text)), '0');
        IF NOT EXISTS (SELECT 1 FROM dimension_tech.productos WHERE sku = candidato) THEN
            RETURN candidato;
        END IF;
    END LOOP;
END;
$$;

DO $$
DECLARE
    item record;
BEGIN
    FOR item IN
        SELECT p.id, p.tipo_item,
               coalesce(nullif(p.categoria_comercial, ''), nullif(c.nombre, 'Productos'), p.nombre) AS etiqueta
          FROM dimension_tech.productos p
          LEFT JOIN dimension_tech.categorias_productos c ON c.id = p.categoria_id
         WHERE p.sku ~* '^(PROD|REP)-[0-9a-f]{32}$' AND p.sku_anterior IS NULL
         ORDER BY p.creado_en, p.id
    LOOP
        UPDATE dimension_tech.productos
           SET sku_anterior = sku,
               sku = dimension_tech.siguiente_sku(item.etiqueta, CASE WHEN item.tipo_item = 'REPUESTO' THEN 'REP' ELSE 'PRD' END)
         WHERE id = item.id;
    END LOOP;
END;
$$;

CREATE OR REPLACE FUNCTION dimension_tech.completar_descripcion_ticket() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    SELECT concat_ws(' ', NEW.descripcion_snapshot, coalesce(nullif(m.nombre, ''), nullif(p.marca_dispositivo, '')),
                     coalesce(nullif(p.modelo_producto, ''), nullif(p.modelo_compatible, '')), nullif(p.color_producto, ''))
      INTO NEW.descripcion_ticket
      FROM dimension_tech.productos p
      LEFT JOIN dimension_tech.marcas_productos m ON m.id = p.marca_producto_id
     WHERE p.id = NEW.producto_id;
    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_descripcion_ticket ON dimension_tech.ventas_detalles;
CREATE TRIGGER trg_descripcion_ticket BEFORE INSERT ON dimension_tech.ventas_detalles
FOR EACH ROW EXECUTE FUNCTION dimension_tech.completar_descripcion_ticket();

CREATE UNIQUE INDEX IF NOT EXISTS uq_factura_mostrador_venta ON dimension_tech.comprobantes_fiscales (venta_id)
    WHERE venta_id IS NOT NULL AND clave_idempotencia LIKE 'mostrador-%';

COMMIT;
