BEGIN;

ALTER TABLE dimension_tech.productos
    ADD COLUMN sucursal_id UUID REFERENCES dimension_tech.sucursales(id),
    ADD COLUMN tipo_item VARCHAR(20) NOT NULL DEFAULT 'PRODUCTO',
    ADD COLUMN marca_dispositivo VARCHAR(100),
    ADD COLUMN modelo_compatible VARCHAR(150),
    ADD COLUMN calidad_repuesto VARCHAR(80),
    ADD COLUMN ubicacion_gaveta VARCHAR(80),
    ADD COLUMN categoria_comercial VARCHAR(100),
    ADD COLUMN codigo_barras_fabricante VARCHAR(100);

UPDATE dimension_tech.productos SET tipo_item = 'REPUESTO' WHERE lower(tipo_producto) = 'repuesto';

-- Los escritores del catálogo histórico siguen usando tipo_producto.
CREATE FUNCTION dimension_tech.sincronizar_tipo_item_inventario() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    NEW.tipo_item := CASE WHEN lower(NEW.tipo_producto) = 'repuesto' THEN 'REPUESTO' ELSE 'PRODUCTO' END;
    RETURN NEW;
END
$$;

CREATE TRIGGER sincronizar_tipo_item_inventario
    BEFORE INSERT OR UPDATE OF tipo_producto ON dimension_tech.productos
    FOR EACH ROW EXECUTE FUNCTION dimension_tech.sincronizar_tipo_item_inventario();

ALTER TABLE dimension_tech.productos
    ADD CONSTRAINT ck_productos_tipo_item CHECK (
        tipo_item IN ('REPUESTO', 'PRODUCTO')
        AND tipo_item = CASE WHEN lower(tipo_producto) = 'repuesto' THEN 'REPUESTO' ELSE 'PRODUCTO' END
    ),
    ADD CONSTRAINT ck_productos_campos_por_tipo CHECK (
        (tipo_item = 'REPUESTO' AND categoria_comercial IS NULL AND codigo_barras_fabricante IS NULL)
        OR (tipo_item = 'PRODUCTO' AND num_nonnulls(marca_dispositivo, modelo_compatible,
                                                   calidad_repuesto, ubicacion_gaveta) = 0)
    );

CREATE INDEX idx_productos_sucursal_tipo_item ON dimension_tech.productos (sucursal_id, tipo_item);
CREATE INDEX idx_productos_sucursal_sku ON dimension_tech.productos (sucursal_id, sku);

-- Saldo entero de cuarentena resoluble por B2, incluido en el saldo bloqueado del depósito.
ALTER TABLE dimension_tech.inventario_existencias
    ADD COLUMN stock_cuarentena INTEGER NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_existencias_stock_cuarentena
        CHECK (stock_cuarentena >= 0 AND stock_cuarentena <= cantidad_bloqueada);

CREATE FUNCTION dimension_tech.validar_sucursal_existencia_inventario() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM dimension_tech.productos p CROSS JOIN dimension_tech.depositos d
         WHERE p.id = NEW.producto_id AND d.id = NEW.deposito_id
           AND p.sucursal_id IS NOT NULL AND p.sucursal_id <> d.sucursal_id
    ) THEN
        RAISE EXCEPTION 'El ítem y el depósito deben pertenecer a la misma sucursal' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END
$$;

CREATE TRIGGER validar_sucursal_existencia_inventario
    BEFORE INSERT OR UPDATE OF producto_id, deposito_id ON dimension_tech.inventario_existencias
    FOR EACH ROW EXECUTE FUNCTION dimension_tech.validar_sucursal_existencia_inventario();

ALTER TABLE dimension_tech.inventario_movimientos
    ADD COLUMN tipo_movimiento_b2 VARCHAR(32),
    ADD COLUMN referencia_externa VARCHAR(120),
    ADD COLUMN sucursal_id UUID REFERENCES dimension_tech.sucursales(id),
    ADD CONSTRAINT ck_inventario_movimiento_b2 CHECK (
        tipo_movimiento_b2 IS NULL OR (
            sucursal_id IS NOT NULL AND cantidad = trunc(cantidad)
            AND CASE
                WHEN tipo_movimiento_b2 = 'INGRESO' THEN tipo_movimiento = 'apertura' AND sentido = 'entrada'
                WHEN tipo_movimiento_b2 = 'BAJA_RMA' THEN tipo_movimiento = 'baja' AND sentido = 'salida'
                WHEN tipo_movimiento_b2 IN ('ENVIO_CUARENTENA', 'EGRESO') THEN tipo_movimiento = 'ajuste' AND sentido = 'salida'
                WHEN tipo_movimiento_b2 IN ('DEVOLUCION_CLIENTE', 'REINGRESO_APROBADO') THEN tipo_movimiento = 'ajuste' AND sentido = 'entrada'
                ELSE false
            END
        )
    );

-- Asegura que la sucursal registrada coincida con la del depósito.
ALTER TABLE dimension_tech.depositos ADD CONSTRAINT uq_depositos_id_sucursal UNIQUE (id, sucursal_id);
ALTER TABLE dimension_tech.inventario_movimientos ADD CONSTRAINT fk_movimientos_deposito_sucursal
    FOREIGN KEY (deposito_id, sucursal_id) REFERENCES dimension_tech.depositos(id, sucursal_id);
CREATE INDEX idx_movimientos_b2_sucursal_item ON dimension_tech.inventario_movimientos
    (sucursal_id, producto_id, confirmado_en) WHERE tipo_movimiento_b2 IS NOT NULL;

COMMIT;
