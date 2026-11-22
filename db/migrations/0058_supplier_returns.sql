-- Devoluciones al proveedor de unidades rechazadas durante la recepción.
-- Las unidades rechazadas nunca ingresaron al stock aceptado; este flujo documenta
-- su salida física sin descontar existencias vendibles por segunda vez.
BEGIN;

ALTER TABLE dimension_tech.ordenes_compra
    ADD CONSTRAINT uq_orden_compra_id_proveedor UNIQUE (id, proveedor_id);

ALTER TABLE dimension_tech.compras_recepciones
    ADD CONSTRAINT uq_compras_recepcion_id_orden UNIQUE (id, orden_compra_id);

CREATE TABLE dimension_tech.proveedor_devoluciones (
    id UUID PRIMARY KEY,
    proveedor_id UUID NOT NULL REFERENCES dimension_tech.proveedores(id) ON DELETE RESTRICT,
    orden_compra_id UUID NOT NULL REFERENCES dimension_tech.ordenes_compra(id) ON DELETE RESTRICT,
    recepcion_id UUID NOT NULL REFERENCES dimension_tech.compras_recepciones(id) ON DELETE RESTRICT,
    numero_devolucion VARCHAR(32) NOT NULL UNIQUE,
    estado VARCHAR(16) NOT NULL,
    motivo TEXT NOT NULL,
    remito_salida VARCHAR(100),
    referencia_proveedor VARCHAR(100),
    idempotencia VARCHAR(128) NOT NULL UNIQUE,
    payload_hash CHAR(64) NOT NULL,
    creado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    creado_en TIMESTAMPTZ NOT NULL,
    enviado_por UUID REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    enviado_en TIMESTAMPTZ,
    confirmado_por UUID REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    confirmado_en TIMESTAMPTZ,
    CONSTRAINT fk_proveedor_devolucion_orden_proveedor
        FOREIGN KEY (orden_compra_id, proveedor_id)
        REFERENCES dimension_tech.ordenes_compra(id, proveedor_id) ON DELETE RESTRICT,
    CONSTRAINT fk_proveedor_devolucion_recepcion_orden
        FOREIGN KEY (recepcion_id, orden_compra_id)
        REFERENCES dimension_tech.compras_recepciones(id, orden_compra_id) ON DELETE RESTRICT,
    CONSTRAINT uq_proveedor_devolucion_id_recepcion UNIQUE (id, recepcion_id),
    CONSTRAINT ck_proveedor_devolucion_estado
        CHECK (estado IN ('PREPARADA', 'ENVIADA', 'CONFIRMADA', 'CANCELADA')),
    CONSTRAINT ck_proveedor_devolucion_motivo
        CHECK (NULLIF(btrim(motivo), '') IS NOT NULL),
    CONSTRAINT ck_proveedor_devolucion_envio
        CHECK ((enviado_por IS NULL AND enviado_en IS NULL AND remito_salida IS NULL)
            OR (enviado_por IS NOT NULL AND enviado_en IS NOT NULL
                AND NULLIF(btrim(remito_salida), '') IS NOT NULL)),
    CONSTRAINT ck_proveedor_devolucion_confirmacion
        CHECK ((confirmado_por IS NULL AND confirmado_en IS NULL)
            OR (confirmado_por IS NOT NULL AND confirmado_en IS NOT NULL
                AND estado = 'CONFIRMADA')),
    CONSTRAINT ck_proveedor_devolucion_hash
        CHECK (payload_hash ~ '^[0-9a-f]{64}$')
);

ALTER TABLE dimension_tech.compras_recepciones_detalles
    ADD CONSTRAINT uq_compras_recepcion_detalle_id_recepcion UNIQUE (id, recepcion_id);

CREATE TABLE dimension_tech.proveedor_devoluciones_detalles (
    id UUID PRIMARY KEY,
    proveedor_devolucion_id UUID NOT NULL
        REFERENCES dimension_tech.proveedor_devoluciones(id) ON DELETE RESTRICT,
    recepcion_id UUID NOT NULL,
    recepcion_detalle_id UUID NOT NULL,
    cantidad NUMERIC(18,4) NOT NULL,
    motivo TEXT,
    CONSTRAINT fk_proveedor_devolucion_detalle_recepcion
        FOREIGN KEY (recepcion_detalle_id, recepcion_id)
        REFERENCES dimension_tech.compras_recepciones_detalles(id, recepcion_id) ON DELETE RESTRICT,
    CONSTRAINT fk_proveedor_devolucion_detalle_cabecera
        FOREIGN KEY (proveedor_devolucion_id, recepcion_id)
        REFERENCES dimension_tech.proveedor_devoluciones(id, recepcion_id) ON DELETE RESTRICT,
    CONSTRAINT uq_proveedor_devolucion_detalle
        UNIQUE (proveedor_devolucion_id, recepcion_detalle_id),
    CONSTRAINT ck_proveedor_devolucion_detalle_cantidad
        CHECK (cantidad > 0)
);

CREATE INDEX ix_proveedor_devoluciones_proveedor_estado
    ON dimension_tech.proveedor_devoluciones (proveedor_id, estado, creado_en DESC);

CREATE INDEX ix_proveedor_devoluciones_detalle_recepcion
    ON dimension_tech.proveedor_devoluciones_detalles (recepcion_detalle_id);

COMMIT;
