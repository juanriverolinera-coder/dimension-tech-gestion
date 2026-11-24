-- Requerimientos de repuestos vinculados a órdenes de reparación.
-- Una necesidad existe aunque el stock alcance; la solicitud de compra solo cubre el faltante.
BEGIN;

-- Permite que la FK compuesta garantice que la intervención pertenece a la misma orden.
CREATE UNIQUE INDEX uq_orden_intervenciones_id_orden
    ON dimension_tech.orden_intervenciones(id, orden_id);

CREATE TABLE dimension_tech.orden_repuestos (
    id UUID PRIMARY KEY,
    orden_id UUID NOT NULL REFERENCES dimension_tech.ordenes(id) ON DELETE RESTRICT,
    sucursal_id UUID NOT NULL REFERENCES dimension_tech.sucursales(id) ON DELETE RESTRICT,
    producto_id UUID NOT NULL REFERENCES dimension_tech.productos(id) ON DELETE RESTRICT,
    deposito_id UUID NOT NULL REFERENCES dimension_tech.depositos(id) ON DELETE RESTRICT,
    intervencion_id UUID,
    cantidad_requerida NUMERIC(18,4) NOT NULL,
    cantidad_disponible_snapshot NUMERIC(18,4) NOT NULL,
    cantidad_reservada NUMERIC(18,4) NOT NULL DEFAULT 0,
    cantidad_consumida NUMERIC(18,4) NOT NULL DEFAULT 0,
    cantidad_faltante NUMERIC(18,4) NOT NULL,
    origen VARCHAR(16) NOT NULL,
    estado VARCHAR(24) NOT NULL,
    solicitud_compra_id UUID,
    idempotency_key VARCHAR(100) NOT NULL,
    creado_por UUID NOT NULL,
    creado_en TIMESTAMPTZ NOT NULL,
    actualizado_en TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_orden_repuestos_cantidades CHECK (
        cantidad_requerida > 0 AND cantidad_disponible_snapshot >= 0
        AND cantidad_reservada >= 0 AND cantidad_consumida >= 0 AND cantidad_faltante >= 0
        AND cantidad_reservada + cantidad_consumida + cantidad_faltante = cantidad_requerida
    ),
    CONSTRAINT ck_orden_repuestos_origen CHECK (origen IN ('RECEPCION', 'TALLER')),
    CONSTRAINT ck_orden_repuestos_estado CHECK (
        estado IN ('RESERVADO', 'COMPRA_PENDIENTE', 'COMPRA_APROBADA',
                   'COMPRA_RECHAZADA', 'PARCIAL', 'CUBIERTO', 'CANCELADO')
    ),
    CONSTRAINT uq_orden_repuestos_idempotency UNIQUE (idempotency_key),
    CONSTRAINT uq_orden_repuestos_id_orden UNIQUE (id, orden_id),
    CONSTRAINT fk_orden_repuestos_intervencion_orden
        FOREIGN KEY (intervencion_id, orden_id)
        REFERENCES dimension_tech.orden_intervenciones(id, orden_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT
);

CREATE UNIQUE INDEX uq_orden_repuestos_orden_producto_activo
    ON dimension_tech.orden_repuestos(orden_id, producto_id)
    WHERE estado <> 'CANCELADO'
      AND (cantidad_reservada > 0 OR cantidad_faltante > 0);

ALTER TABLE dimension_tech.solicitudes_compra
    ADD COLUMN motivo_rechazo TEXT;

ALTER TABLE dimension_tech.solicitudes_compra
    ADD COLUMN orden_repuesto_id UUID
    REFERENCES dimension_tech.orden_repuestos(id) ON DELETE RESTRICT;

CREATE UNIQUE INDEX uq_solicitud_compra_orden_repuesto
    ON dimension_tech.solicitudes_compra(orden_repuesto_id)
    WHERE orden_repuesto_id IS NOT NULL;

CREATE TABLE dimension_tech.orden_repuestos_reservas (
    id UUID PRIMARY KEY,
    orden_repuesto_id UUID NOT NULL REFERENCES dimension_tech.orden_repuestos(id) ON DELETE RESTRICT,
    reserva_inventario_id UUID NOT NULL REFERENCES dimension_tech.inventario_reservas(id) ON DELETE RESTRICT,
    cantidad NUMERIC(18,4) NOT NULL CHECK (cantidad > 0),
    creado_en TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_orden_repuesto_reserva UNIQUE (orden_repuesto_id, reserva_inventario_id),
    CONSTRAINT uq_reserva_inventario_un_requerimiento UNIQUE (reserva_inventario_id)
);

CREATE TABLE dimension_tech.orden_repuestos_historial (
    id UUID PRIMARY KEY,
    orden_repuesto_id UUID NOT NULL REFERENCES dimension_tech.orden_repuestos(id) ON DELETE RESTRICT,
    actor_usuario_id UUID NOT NULL,
    accion VARCHAR(32) NOT NULL,
    estado_anterior VARCHAR(24),
    estado_nuevo VARCHAR(24) NOT NULL,
    cantidad NUMERIC(18,4),
    motivo TEXT,
    ocurrido_en TIMESTAMPTZ NOT NULL
);


ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT fk_orden_repuestos_solicitud_compra
    FOREIGN KEY (solicitud_compra_id)
    REFERENCES dimension_tech.solicitudes_compra(id) ON DELETE RESTRICT;

ALTER TABLE dimension_tech.ordenes_compra
    ADD COLUMN solicitud_compra_id UUID
    REFERENCES dimension_tech.solicitudes_compra(id) ON DELETE RESTRICT;

CREATE INDEX ix_orden_repuestos_orden_estado
    ON dimension_tech.orden_repuestos(orden_id, estado);
CREATE INDEX ix_orden_repuestos_sucursal_estado
    ON dimension_tech.orden_repuestos(sucursal_id, estado);
CREATE INDEX ix_orden_repuestos_historial_need_time
    ON dimension_tech.orden_repuestos_historial(orden_repuesto_id, ocurrido_en);

COMMIT;
