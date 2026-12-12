BEGIN;

-- Repara objetos ausentes aunque la base ya tenga registrada su migración original.
ALTER TABLE dimension_tech.productos
    ADD COLUMN IF NOT EXISTS sucursal_id UUID REFERENCES dimension_tech.sucursales(id);
ALTER TABLE dimension_tech.inventario_movimientos
    ADD COLUMN IF NOT EXISTS sucursal_id UUID REFERENCES dimension_tech.sucursales(id);

UPDATE dimension_tech.inventario_movimientos m
   SET sucursal_id = d.sucursal_id
  FROM dimension_tech.depositos d
 WHERE m.deposito_id = d.id AND m.tipo_movimiento_b2 IS NOT NULL AND m.sucursal_id IS NULL;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                    WHERE conrelid = 'dimension_tech.inventario_movimientos'::regclass
                      AND conname = 'ck_inventario_movimiento_b2') THEN
        ALTER TABLE dimension_tech.inventario_movimientos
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
    END IF;
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                    WHERE conrelid = 'dimension_tech.inventario_movimientos'::regclass
                      AND conname = 'fk_movimientos_deposito_sucursal') THEN
        ALTER TABLE dimension_tech.inventario_movimientos ADD CONSTRAINT fk_movimientos_deposito_sucursal
            FOREIGN KEY (deposito_id, sucursal_id) REFERENCES dimension_tech.depositos(id, sucursal_id);
    END IF;
END
$$;

CREATE INDEX IF NOT EXISTS idx_productos_sucursal_tipo_item ON dimension_tech.productos (sucursal_id, tipo_item);
CREATE INDEX IF NOT EXISTS idx_productos_sucursal_sku ON dimension_tech.productos (sucursal_id, sku);
CREATE INDEX IF NOT EXISTS idx_movimientos_b2_sucursal_item ON dimension_tech.inventario_movimientos
    (sucursal_id, producto_id, confirmado_en) WHERE tipo_movimiento_b2 IS NOT NULL;

ALTER TABLE dimension_tech.categorias_productos
    ADD COLUMN IF NOT EXISTS tipo_item VARCHAR(20) CHECK (tipo_item IN ('PRODUCTO', 'REPUESTO'));

UPDATE dimension_tech.categorias_productos
   SET tipo_item = 'REPUESTO'
 WHERE tipo_item IS NULL AND (
       left(upper(codigo), 4) = 'REP_'
       OR EXISTS (SELECT 1 FROM dimension_tech.productos p
                   WHERE p.categoria_id = categorias_productos.id AND p.tipo_item = 'REPUESTO'
                     AND NOT EXISTS (SELECT 1 FROM dimension_tech.productos venta
                                      WHERE venta.categoria_id = p.categoria_id AND venta.tipo_item = 'PRODUCTO')));

-- Estos códigos se reservan para rubros creados por la migración 0091 y el alta comercial.
UPDATE dimension_tech.categorias_productos
   SET tipo_item = 'PRODUCTO'
 WHERE tipo_item IS NULL
   AND (codigo IN ('COM_AURICULARES', 'COM_CARGADORES', 'COM_FUNDAS', 'COM_GENERAL')
        OR codigo ~ '^COM-[0-9a-f]{28}$');

CREATE UNIQUE INDEX IF NOT EXISTS uq_rubro_comercial_nombre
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

CREATE TABLE IF NOT EXISTS dimension_tech.rrhh_legajos (
    empleado_id UUID PRIMARY KEY REFERENCES dimension_tech.empleados(id),
    numero_legajo VARCHAR(40) NOT NULL UNIQUE CHECK (btrim(numero_legajo) <> ''),
    dni_cuil VARCHAR(30),
    telefono VARCHAR(50),
    direccion VARCHAR(200),
    contacto_emergencia_nombre VARCHAR(120),
    contacto_emergencia_telefono VARCHAR(50),
    fecha_ingreso DATE NOT NULL,
    puesto VARCHAR(80),
    modalidad VARCHAR(50),
    estado_laboral VARCHAR(30) NOT NULL CHECK (estado_laboral IN ('ACTIVO', 'LICENCIA', 'SUSPENDIDO', 'BAJA')),
    observaciones TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS dimension_tech.inventario_salon_saldos (
    producto_id UUID NOT NULL,
    deposito_id UUID NOT NULL,
    cantidad NUMERIC(18,4) NOT NULL CHECK (cantidad >= 0),
    PRIMARY KEY (producto_id, deposito_id),
    FOREIGN KEY (producto_id, deposito_id) REFERENCES dimension_tech.inventario_existencias(producto_id, deposito_id)
);

CREATE TABLE IF NOT EXISTS dimension_tech.inventario_transferencias_internas (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    producto_id UUID NOT NULL REFERENCES dimension_tech.productos(id),
    deposito_id UUID NOT NULL REFERENCES dimension_tech.depositos(id),
    hacia_salon BOOLEAN NOT NULL,
    cantidad NUMERIC(18,4) NOT NULL CHECK (cantidad > 0),
    actor_usuario_id UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    ocurrido_en TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- El salón contiene únicamente stock disponible. Ajustes, reservas y cuarentena
-- consumen primero el remanente del depósito y reducen el saldo del salón si hace falta.
CREATE OR REPLACE FUNCTION dimension_tech.limitar_salon_al_disponible() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    UPDATE dimension_tech.inventario_salon_saldos
       SET cantidad = NEW.cantidad_disponible
     WHERE producto_id = NEW.producto_id AND deposito_id = NEW.deposito_id
       AND cantidad > NEW.cantidad_disponible;
    RETURN NEW;
END;
$$;

CREATE OR REPLACE TRIGGER tr_inventario_salon_disponible
AFTER UPDATE OF cantidad_disponible ON dimension_tech.inventario_existencias
FOR EACH ROW WHEN (NEW.cantidad_disponible < OLD.cantidad_disponible)
EXECUTE FUNCTION dimension_tech.limitar_salon_al_disponible();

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
ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING;

COMMIT;
