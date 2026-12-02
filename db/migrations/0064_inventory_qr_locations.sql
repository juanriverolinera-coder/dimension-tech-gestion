-- Dimensión Tech — ubicaciones físicas de repuestos identificadas por QR.
-- El QR identifica una ubicación estable; sucursal, depósito y producto se resuelven en servidor.
BEGIN;

CREATE TABLE dimension_tech.inventario_ubicaciones (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    deposito_id UUID NOT NULL REFERENCES dimension_tech.depositos(id) ON DELETE RESTRICT,
    codigo VARCHAR(40) NOT NULL,
    nombre VARCHAR(100) NOT NULL,
    producto_id UUID NOT NULL REFERENCES dimension_tech.productos(id) ON DELETE RESTRICT,
    qr_token UUID NOT NULL DEFAULT gen_random_uuid(),
    estado VARCHAR(16) NOT NULL DEFAULT 'ACTIVA',
    creada_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    creada_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    actualizada_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_inventario_ubicacion_codigo UNIQUE (deposito_id, codigo),
    CONSTRAINT uq_inventario_ubicacion_qr_token UNIQUE (qr_token),
    CONSTRAINT ck_inventario_ubicacion_estado CHECK (estado IN ('ACTIVA', 'INACTIVA')),
    CONSTRAINT ck_inventario_ubicacion_codigo CHECK (NULLIF(btrim(codigo), '') IS NOT NULL),
    CONSTRAINT ck_inventario_ubicacion_nombre CHECK (NULLIF(btrim(nombre), '') IS NOT NULL)
);

-- Regla operativa: un compartimiento activo contiene un solo SKU y cada SKU
-- tiene una ubicación principal por depósito. Los SKU similares no se mezclan.
CREATE UNIQUE INDEX uq_inventario_ubicacion_producto_deposito_activo
    ON dimension_tech.inventario_ubicaciones (deposito_id, producto_id)
    WHERE estado = 'ACTIVA';

CREATE INDEX ix_inventario_ubicaciones_deposito_estado
    ON dimension_tech.inventario_ubicaciones (deposito_id, estado);

CREATE TABLE dimension_tech.inventario_ubicaciones_historial (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ubicacion_id UUID NOT NULL REFERENCES dimension_tech.inventario_ubicaciones(id) ON DELETE RESTRICT,
    producto_anterior_id UUID REFERENCES dimension_tech.productos(id) ON DELETE RESTRICT,
    producto_nuevo_id UUID NOT NULL REFERENCES dimension_tech.productos(id) ON DELETE RESTRICT,
    actor_usuario_id UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    motivo TEXT NOT NULL,
    ocurrido_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_inventario_ubicacion_historial_motivo
        CHECK (NULLIF(btrim(motivo), '') IS NOT NULL)
);

-- La reserva y sus movimientos conservan la ubicación de origen cuando existe.
-- Se permiten NULL para no romper movimientos y reservas históricos.
ALTER TABLE dimension_tech.inventario_reservas
    ADD COLUMN ubicacion_id UUID
    REFERENCES dimension_tech.inventario_ubicaciones(id) ON DELETE RESTRICT;

ALTER TABLE dimension_tech.inventario_movimientos
    ADD COLUMN ubicacion_id UUID
    REFERENCES dimension_tech.inventario_ubicaciones(id) ON DELETE RESTRICT;

COMMIT;
