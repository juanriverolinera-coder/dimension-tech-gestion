BEGIN;

-- Repara objetos ausentes aunque la base ya tenga registrada su migración original.
ALTER TABLE dimension_tech.productos
    ADD COLUMN IF NOT EXISTS sucursal_id UUID REFERENCES dimension_tech.sucursales(id),
    ADD COLUMN IF NOT EXISTS tipo_item VARCHAR(20) NOT NULL DEFAULT 'PRODUCTO'
        CHECK (tipo_item IN ('REPUESTO', 'PRODUCTO')),
    ADD COLUMN IF NOT EXISTS marca_dispositivo VARCHAR(100),
    ADD COLUMN IF NOT EXISTS modelo_compatible VARCHAR(150),
    ADD COLUMN IF NOT EXISTS calidad_repuesto VARCHAR(80),
    ADD COLUMN IF NOT EXISTS ubicacion_gaveta VARCHAR(80),
    ADD COLUMN IF NOT EXISTS categoria_comercial VARCHAR(100),
    ADD COLUMN IF NOT EXISTS codigo_barras_fabricante VARCHAR(100),
    ADD COLUMN IF NOT EXISTS precio_venta_ars NUMERIC(18,2),
    ADD COLUMN IF NOT EXISTS precio_venta_usd NUMERIC(18,2),
    ADD COLUMN IF NOT EXISTS modelo_producto VARCHAR(150),
    ADD COLUMN IF NOT EXISTS color_producto VARCHAR(80);
UPDATE dimension_tech.productos
   SET tipo_item = CASE WHEN lower(tipo_producto) = 'repuesto' THEN 'REPUESTO' ELSE 'PRODUCTO' END
 WHERE tipo_item IS DISTINCT FROM CASE WHEN lower(tipo_producto) = 'repuesto' THEN 'REPUESTO' ELSE 'PRODUCTO' END;

ALTER TABLE dimension_tech.sucursales
    ADD COLUMN IF NOT EXISTS horarios_atencion VARCHAR(500);
ALTER TABLE dimension_tech.inventario_existencias
    ADD COLUMN IF NOT EXISTS stock_cuarentena INTEGER NOT NULL DEFAULT 0 CHECK (stock_cuarentena >= 0);
ALTER TABLE dimension_tech.inventario_movimientos
    ADD COLUMN IF NOT EXISTS sucursal_id UUID REFERENCES dimension_tech.sucursales(id),
    ADD COLUMN IF NOT EXISTS tipo_movimiento_b2 VARCHAR(32),
    ADD COLUMN IF NOT EXISTS referencia_externa VARCHAR(120);

UPDATE dimension_tech.inventario_movimientos m
   SET sucursal_id = d.sucursal_id
  FROM dimension_tech.depositos d
 WHERE m.deposito_id = d.id AND m.tipo_movimiento_b2 IS NOT NULL AND m.sucursal_id IS NULL;

-- Recupera la sucursal de un ítem B2 solo cuando su movimiento de alta la identifica inequívocamente.
WITH sucursal_b2 AS (
    SELECT producto_id, (array_agg(DISTINCT sucursal_id))[1] AS sucursal_id
      FROM dimension_tech.inventario_movimientos
     WHERE tipo_movimiento_b2 = 'INGRESO' AND sucursal_id IS NOT NULL
     GROUP BY producto_id
    HAVING count(DISTINCT sucursal_id) = 1
)
UPDATE dimension_tech.productos p
   SET sucursal_id = b.sucursal_id
  FROM sucursal_b2 b
 WHERE p.id = b.producto_id AND p.sucursal_id IS NULL;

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
    ADD COLUMN IF NOT EXISTS tipo_item VARCHAR(20) CHECK (tipo_item IN ('PRODUCTO', 'REPUESTO')),
    ADD COLUMN IF NOT EXISTS orden_visual SMALLINT,
    ADD COLUMN IF NOT EXISTS activa BOOLEAN;

UPDATE dimension_tech.categorias_productos c
   SET tipo_item = CASE WHEN left(upper(c.codigo), 4) = 'REP_' OR (
        EXISTS (SELECT 1 FROM dimension_tech.productos p WHERE p.categoria_id = c.id AND p.tipo_item = 'REPUESTO')
        AND NOT EXISTS (SELECT 1 FROM dimension_tech.productos p WHERE p.categoria_id = c.id AND p.tipo_item = 'PRODUCTO'))
        THEN 'REPUESTO' ELSE 'PRODUCTO' END
 WHERE c.tipo_item IS NULL;

UPDATE dimension_tech.categorias_productos
   SET orden_visual = COALESCE(orden_visual, 0), activa = COALESCE(activa, true)
 WHERE orden_visual IS NULL OR activa IS NULL;

ALTER TABLE dimension_tech.categorias_productos
    ALTER COLUMN orden_visual SET DEFAULT 0,
    ALTER COLUMN orden_visual SET NOT NULL,
    ALTER COLUMN activa SET DEFAULT true,
    ALTER COLUMN activa SET NOT NULL;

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

ALTER TABLE dimension_tech.rrhh_legajos
    ADD COLUMN IF NOT EXISTS dni_cuil VARCHAR(30),
    ADD COLUMN IF NOT EXISTS telefono VARCHAR(50),
    ADD COLUMN IF NOT EXISTS direccion VARCHAR(200),
    ADD COLUMN IF NOT EXISTS contacto_emergencia_nombre VARCHAR(120),
    ADD COLUMN IF NOT EXISTS contacto_emergencia_telefono VARCHAR(50),
    ADD COLUMN IF NOT EXISTS puesto VARCHAR(80),
    ADD COLUMN IF NOT EXISTS modalidad VARCHAR(50),
    ADD COLUMN IF NOT EXISTS observaciones TEXT,
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT now();

CREATE TABLE IF NOT EXISTS dimension_tech.rrhh_historial_laboral (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    empleado_id UUID NOT NULL REFERENCES dimension_tech.empleados(id),
    sucursal_id UUID REFERENCES dimension_tech.sucursales(id),
    tipo_evento VARCHAR(30) NOT NULL CHECK (tipo_evento IN
        ('INGRESO', 'CAMBIO_PUESTO', 'CAMBIO_SUCURSAL', 'RECONOCIMIENTO', 'APERCIBIMIENTO', 'EGRESO')),
    titulo VARCHAR(150) NOT NULL CHECK (btrim(titulo) <> ''),
    detalle TEXT,
    fecha_evento DATE NOT NULL,
    registrado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS dimension_tech.rrhh_licencias (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    empleado_id UUID NOT NULL REFERENCES dimension_tech.empleados(id),
    sucursal_id UUID REFERENCES dimension_tech.sucursales(id),
    tipo_licencia VARCHAR(30) NOT NULL CHECK (tipo_licencia IN ('VACACIONES', 'MEDICA', 'PERSONAL', 'ESTUDIO', 'OTRA')),
    fecha_inicio DATE NOT NULL,
    fecha_fin DATE NOT NULL,
    dias_totales INTEGER NOT NULL CHECK (dias_totales > 0),
    estado VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE' CHECK (estado IN ('PENDIENTE', 'APROBADA', 'RECHAZADA')),
    motivo TEXT,
    aprobado_por UUID REFERENCES dimension_tech.usuarios(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (fecha_fin >= fecha_inicio AND dias_totales = fecha_fin - fecha_inicio + 1),
    CHECK ((estado = 'PENDIENTE') = (aprobado_por IS NULL))
);

CREATE TABLE IF NOT EXISTS dimension_tech.rrhh_adjuntos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    empleado_id UUID NOT NULL REFERENCES dimension_tech.empleados(id),
    tipo_documento VARCHAR(30) NOT NULL CHECK (tipo_documento IN ('DNI', 'ALTA_TEMPRANA', 'CONTRATO', 'CERTIFICADO_MEDICO', 'OTRO')),
    nombre_archivo VARCHAR(255) NOT NULL,
    content_type VARCHAR(100) NOT NULL CHECK (content_type IN ('application/pdf', 'image/jpeg', 'image/png')),
    tamano_bytes BIGINT NOT NULL CHECK (tamano_bytes BETWEEN 1 AND 10485760),
    storage_key VARCHAR(500) NOT NULL UNIQUE,
    sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[a-f0-9]{64}$'),
    observacion VARCHAR(255),
    subido_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS ix_rrhh_historial_empleado ON dimension_tech.rrhh_historial_laboral (empleado_id, fecha_evento DESC);
CREATE INDEX IF NOT EXISTS ix_rrhh_licencias_empleado ON dimension_tech.rrhh_licencias (empleado_id, fecha_inicio DESC);
CREATE INDEX IF NOT EXISTS ix_rrhh_adjuntos_empleado ON dimension_tech.rrhh_adjuntos (empleado_id, created_at DESC);



CREATE TABLE IF NOT EXISTS dimension_tech.rrhh_fichas_base (
    empleado_id UUID PRIMARY KEY REFERENCES dimension_tech.empleados(id),
    datos JSONB NOT NULL CHECK (jsonb_typeof(datos) = 'object'),
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT now()
);

ALTER TABLE dimension_tech.rrhh_adjuntos
    ADD COLUMN IF NOT EXISTS carpeta VARCHAR(24) CHECK (carpeta IN ('INGRESO', 'DESARROLLO', 'EGRESO')),
    ADD COLUMN IF NOT EXISTS clase_documental VARCHAR(100),
    ADD COLUMN IF NOT EXISTS fecha_documento DATE;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                   WHERE conrelid = 'dimension_tech.rrhh_adjuntos'::regclass
                     AND conname = 'ck_rrhh_adjunto_cronologico') THEN
        ALTER TABLE dimension_tech.rrhh_adjuntos ADD CONSTRAINT ck_rrhh_adjunto_cronologico
        CHECK (num_nonnulls(carpeta, clase_documental, fecha_documento) IN (0, 3));
    END IF;
END;
$$;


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

CREATE OR REPLACE FUNCTION dimension_tech.asegurar_deposito_operativo(sucursal UUID) RETURNS void
LANGUAGE sql
AS $$
    INSERT INTO dimension_tech.depositos (sucursal_id, codigo, nombre, tipo, permite_venta, activo)
    SELECT s.id, 'PRINCIPAL', 'Depósito principal', 'PRINCIPAL', true, true
      FROM dimension_tech.sucursales s
     WHERE s.id = sucursal AND NOT EXISTS (
        SELECT 1 FROM dimension_tech.depositos d
         WHERE d.sucursal_id = s.id AND d.activo AND upper(d.tipo) <> 'CUARENTENA'
     )
    ON CONFLICT (sucursal_id) WHERE activo AND upper(tipo) <> 'CUARENTENA' DO NOTHING;
$$;

SELECT dimension_tech.asegurar_deposito_operativo(id) FROM dimension_tech.sucursales;

-- Las existencias previas quedan íntegramente en depósito salvo transferencias ya registradas.
INSERT INTO dimension_tech.inventario_salon_saldos (producto_id, deposito_id, cantidad)
SELECT e.producto_id, e.deposito_id, 0
  FROM dimension_tech.inventario_existencias e
  JOIN dimension_tech.productos p ON p.id = e.producto_id
 WHERE p.tipo_item = 'PRODUCTO'
   AND NOT EXISTS (SELECT 1 FROM dimension_tech.inventario_salon_saldos s
                    WHERE s.producto_id = e.producto_id AND s.deposito_id = e.deposito_id)
ON CONFLICT DO NOTHING;

COMMIT;
