-- Dimensión Tech — retiro físico, custodia temporal y resolución de repuestos.
-- La reserva sigue siendo administrativa; el retiro registra la salida física
-- y crea una custodia que debe terminar en consumo, devolución o cuarentena.
BEGIN;

ALTER TABLE dimension_tech.orden_repuestos
    ADD COLUMN cantidad_retirada_pendiente NUMERIC(18,4) NOT NULL DEFAULT 0;

ALTER TABLE dimension_tech.orden_repuestos
    DROP CONSTRAINT ck_orden_repuestos_cantidades;

ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT ck_orden_repuestos_cantidades CHECK (
        cantidad_requerida > 0
        AND cantidad_disponible_snapshot >= 0
        AND cantidad_reservada >= 0
        AND cantidad_retirada_pendiente >= 0
        AND cantidad_consumida >= 0
        AND cantidad_faltante >= 0
        AND cantidad_cancelada >= 0
        AND cantidad_reservada + cantidad_retirada_pendiente + cantidad_consumida
            + cantidad_faltante + cantidad_cancelada = cantidad_requerida
    );

-- Una necesidad sigue activa mientras haya unidades retiradas pendientes de
-- resolución. Evita que recepción/taller creen un segundo requerimiento para
-- el mismo SKU y orden durante la custodia física.
DROP INDEX IF EXISTS dimension_tech.uq_orden_repuestos_orden_producto_activo;

CREATE UNIQUE INDEX uq_orden_repuestos_orden_producto_activo
    ON dimension_tech.orden_repuestos(orden_id, producto_id)
    WHERE estado <> 'CANCELADO'
      AND (cantidad_reservada > 0 OR cantidad_retirada_pendiente > 0
           OR cantidad_faltante > 0);

CREATE TABLE dimension_tech.inventario_custodias (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reserva_id UUID NOT NULL REFERENCES dimension_tech.inventario_reservas(id) ON DELETE RESTRICT,
    orden_id UUID NOT NULL REFERENCES dimension_tech.ordenes(id) ON DELETE RESTRICT,
    intervencion_id UUID NOT NULL,
    producto_id UUID NOT NULL REFERENCES dimension_tech.productos(id) ON DELETE RESTRICT,
    deposito_id UUID NOT NULL REFERENCES dimension_tech.depositos(id) ON DELETE RESTRICT,
    ubicacion_origen_id UUID NOT NULL REFERENCES dimension_tech.inventario_ubicaciones(id) ON DELETE RESTRICT,
    cantidad_retirada NUMERIC(18,4) NOT NULL,
    cantidad_pendiente NUMERIC(18,4) NOT NULL,
    cantidad_consumida NUMERIC(18,4) NOT NULL DEFAULT 0,
    cantidad_devuelta NUMERIC(18,4) NOT NULL DEFAULT 0,
    cantidad_cuarentena NUMERIC(18,4) NOT NULL DEFAULT 0,
    estado VARCHAR(16) NOT NULL DEFAULT 'PENDIENTE',
    idempotencia VARCHAR(128) NOT NULL UNIQUE,
    motivo_retiro TEXT NOT NULL,
    retirado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    retirado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    resuelto_en TIMESTAMPTZ,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_inventario_custodia_intervencion_orden
        FOREIGN KEY (intervencion_id, orden_id)
        REFERENCES dimension_tech.orden_intervenciones(id, orden_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT ck_inventario_custodia_cantidades CHECK (
        cantidad_retirada > 0
        AND cantidad_pendiente >= 0
        AND cantidad_consumida >= 0
        AND cantidad_devuelta >= 0
        AND cantidad_cuarentena >= 0
        AND cantidad_retirada = cantidad_pendiente + cantidad_consumida
            + cantidad_devuelta + cantidad_cuarentena
    ),
    CONSTRAINT ck_inventario_custodia_estado CHECK (
        (estado = 'PENDIENTE' AND cantidad_pendiente > 0 AND resuelto_en IS NULL)
        OR (estado = 'RESUELTA' AND cantidad_pendiente = 0 AND resuelto_en IS NOT NULL)
    )
);

CREATE INDEX ix_inventario_custodias_orden_pendientes
    ON dimension_tech.inventario_custodias(orden_id, retirado_en)
    WHERE cantidad_pendiente > 0;

CREATE INDEX ix_inventario_custodias_intervencion
    ON dimension_tech.inventario_custodias(intervencion_id, retirado_en);

CREATE INDEX ix_inventario_custodias_reserva
    ON dimension_tech.inventario_custodias(reserva_id, retirado_en);

-- Backfill de reservas activas anteriores a la trazabilidad por ubicación.
-- Si no existe un compartimiento utilizable inequívoco, queda NULL y el retiro
-- se bloquea hasta que administración complete la asignación física.
UPDATE dimension_tech.inventario_reservas r
   SET ubicacion_id = l.id
  FROM dimension_tech.inventario_ubicaciones l
 WHERE r.ubicacion_id IS NULL
   AND lower(r.estado) = 'activa'
   AND l.producto_id = r.producto_id
   AND l.deposito_id = r.deposito_id
   AND l.zona = 'ALMACENAMIENTO'
   AND l.estado = 'ACTIVA';

-- Garantiza que las reservas de inventario solo comprometan ubicaciones
-- utilizables del mismo producto y depósito, nunca ubicaciones de cuarentena.
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_ubicacion_reserva_utilizable()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_product_id UUID;
    v_warehouse_id UUID;
    v_zone VARCHAR(20);
    v_state VARCHAR(16);
BEGIN
    IF NEW.ubicacion_id IS NULL THEN
        RETURN NEW;
    END IF;

    SELECT producto_id, deposito_id, zona, estado
      INTO v_product_id, v_warehouse_id, v_zone, v_state
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = NEW.ubicacion_id;

    IF NOT FOUND OR v_product_id <> NEW.producto_id
       OR v_warehouse_id <> NEW.deposito_id
       OR v_zone <> 'ALMACENAMIENTO' OR v_state <> 'ACTIVA' THEN
        RAISE EXCEPTION 'Una reserva solo puede vincularse a una ubicación activa de almacenamiento del mismo producto y depósito'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_inventario_reserva_ubicacion_utilizable
BEFORE INSERT OR UPDATE OF ubicacion_id, producto_id, deposito_id
ON dimension_tech.inventario_reservas
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_ubicacion_reserva_utilizable();

-- Cada custodia nace de la reserva exacta y del compartimiento de
-- almacenamiento del que salió físicamente el repuesto.
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_origen_custodia_taller()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_reservation RECORD;
    v_location RECORD;
BEGIN
    SELECT producto_id, deposito_id, orden_id, ubicacion_id
      INTO v_reservation
      FROM dimension_tech.inventario_reservas
     WHERE id = NEW.reserva_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'La reserva de origen de la custodia no existe'
            USING ERRCODE = '23503';
    END IF;

    SELECT producto_id, deposito_id, zona, estado
      INTO v_location
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = NEW.ubicacion_origen_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION 'La ubicación de origen de la custodia no existe'
            USING ERRCODE = '23503';
    END IF;

    IF v_reservation.producto_id IS DISTINCT FROM NEW.producto_id
       OR v_reservation.deposito_id IS DISTINCT FROM NEW.deposito_id
       OR v_reservation.orden_id IS DISTINCT FROM NEW.orden_id
       OR v_reservation.ubicacion_id IS DISTINCT FROM NEW.ubicacion_origen_id
       OR v_location.producto_id IS DISTINCT FROM NEW.producto_id
       OR v_location.deposito_id IS DISTINCT FROM NEW.deposito_id
       OR v_location.zona IS DISTINCT FROM 'ALMACENAMIENTO'
       OR v_location.estado IS DISTINCT FROM 'ACTIVA' THEN
        RAISE EXCEPTION 'La custodia debe corresponder a la reserva, orden y ubicación de almacenamiento originales'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_inventario_custodia_origen_valido
BEFORE INSERT ON dimension_tech.inventario_custodias
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_origen_custodia_taller();

-- Los movimientos de custodia solo pueden registrar cada etapa en su zona:
-- retiro/consumo/devolución desde almacenamiento; cuarentena hacia cuarentena.
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_zona_movimiento_custodia()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_zone VARCHAR(20);
    v_product_id UUID;
    v_warehouse_id UUID;
    v_expected_zone VARCHAR(20);
BEGIN
    IF NEW.custodia_id IS NULL THEN
        RETURN NEW;
    END IF;

    v_expected_zone := CASE
        WHEN NEW.tipo_movimiento = 'cuarentena_taller' THEN 'CUARENTENA'
        WHEN NEW.tipo_movimiento IN ('retiro_taller', 'consumo_custodia', 'devolucion_taller')
            THEN 'ALMACENAMIENTO'
        ELSE NULL
    END;

    SELECT zona, producto_id, deposito_id
      INTO v_zone, v_product_id, v_warehouse_id
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = NEW.ubicacion_id;

    IF v_expected_zone IS NULL
       OR v_zone IS DISTINCT FROM v_expected_zone
       OR v_product_id IS DISTINCT FROM NEW.producto_id
       OR v_warehouse_id IS DISTINCT FROM NEW.deposito_id THEN
        RAISE EXCEPTION 'El movimiento de custodia debe apuntar a la zona, producto y depósito correctos'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_inventario_movimiento_custodia_zona
BEFORE INSERT ON dimension_tech.inventario_movimientos
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_zona_movimiento_custodia();

ALTER TABLE dimension_tech.inventario_devoluciones
    ADD COLUMN nota_vinculacion_proveedor TEXT;

ALTER TABLE dimension_tech.inventario_devoluciones
    DROP CONSTRAINT ck_inventario_devoluciones_tipo_origen;

ALTER TABLE dimension_tech.inventario_devoluciones
    ADD CONSTRAINT ck_inventario_devoluciones_tipo_origen CHECK (
        (tipo_devolucion = 'cliente'
            AND venta_detalle_id IS NOT NULL AND recepcion_compra_detalle_id IS NULL)
        OR
        (tipo_devolucion = 'proveedor'
            AND venta_detalle_id IS NULL AND recepcion_compra_detalle_id IS NOT NULL)
        OR
        (tipo_devolucion = 'taller'
            AND venta_detalle_id IS NULL AND recepcion_compra_detalle_id IS NULL)
    );

ALTER TABLE dimension_tech.inventario_movimientos
    ADD COLUMN custodia_id UUID
    REFERENCES dimension_tech.inventario_custodias(id) ON DELETE RESTRICT;

CREATE INDEX ix_inventario_movimientos_custodia
    ON dimension_tech.inventario_movimientos(custodia_id)
    WHERE custodia_id IS NOT NULL;

ALTER TABLE dimension_tech.inventario_movimientos
    ADD CONSTRAINT ck_movimiento_inventario_custodia_tipo
    CHECK (
        custodia_id IS NULL
        OR tipo_movimiento IN ('retiro_taller', 'consumo_custodia',
                               'devolucion_taller', 'cuarentena_taller')
    );

ALTER TABLE dimension_tech.inventario_movimientos
    DROP CONSTRAINT ck_movimiento_inventario_tipo_sentido_origen;

ALTER TABLE dimension_tech.inventario_movimientos
    ADD CONSTRAINT ck_movimiento_inventario_tipo_sentido_origen CHECK (
        (
          tipo_movimiento = 'recepcion_compra' AND sentido = 'entrada'
          AND compra_recepcion_detalle_id IS NOT NULL
          AND num_nonnulls(orden_id, venta_detalle_id, inventario_devolucion_id) = 0
        )
        OR (
          tipo_movimiento = 'venta' AND sentido = 'salida'
          AND venta_detalle_id IS NOT NULL
          AND num_nonnulls(orden_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
        )
        OR (
          tipo_movimiento = 'consumo_reparacion' AND sentido = 'salida'
          AND orden_id IS NOT NULL
          AND num_nonnulls(venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
        )
        OR (
          tipo_movimiento = 'devolucion_cliente' AND sentido = 'entrada'
          AND inventario_devolucion_id IS NOT NULL
          AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id) = 0
        )
        OR (
          tipo_movimiento = 'devolucion_proveedor' AND sentido = 'salida'
          AND inventario_devolucion_id IS NOT NULL
          AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id) = 0
        )
        OR (
          tipo_movimiento = 'transferencia_entrada' AND sentido = 'entrada'
          AND movimiento_relacionado_id IS NOT NULL
          AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
        )
        OR (
          tipo_movimiento = 'transferencia_salida' AND sentido = 'salida'
          AND movimiento_relacionado_id IS NOT NULL
          AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
        )
        OR (
          tipo_movimiento = 'apertura' AND sentido = 'entrada'
          AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
          AND NULLIF(btrim(motivo_ajuste), '') IS NOT NULL
        )
        OR (
          tipo_movimiento = 'ajuste' AND sentido IN ('entrada', 'salida')
          AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
          AND NULLIF(btrim(motivo_ajuste), '') IS NOT NULL
        )
        OR (
          tipo_movimiento = 'baja' AND sentido = 'salida'
          AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
          AND NULLIF(btrim(motivo_ajuste), '') IS NOT NULL
        )
        OR (
          tipo_movimiento = 'cuarentena_interna' AND sentido = 'bloqueo'
          AND ubicacion_id IS NOT NULL AND inventario_devolucion_id IS NOT NULL
          AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id) = 0
        )
        OR (
          tipo_movimiento = 'retiro_taller' AND sentido = 'salida'
          AND custodia_id IS NOT NULL AND ubicacion_id IS NOT NULL
          AND orden_id IS NOT NULL AND intervencion_id IS NOT NULL
          AND num_nonnulls(venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
        )
        OR (
          tipo_movimiento = 'consumo_custodia' AND sentido = 'consumo'
          AND custodia_id IS NOT NULL AND ubicacion_id IS NOT NULL
          AND orden_id IS NOT NULL AND intervencion_id IS NOT NULL
          AND num_nonnulls(venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
        )
        OR (
          tipo_movimiento = 'devolucion_taller' AND sentido = 'entrada'
          AND custodia_id IS NOT NULL AND ubicacion_id IS NOT NULL
          AND orden_id IS NOT NULL AND intervencion_id IS NOT NULL
          AND num_nonnulls(venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
        )
        OR (
          tipo_movimiento = 'cuarentena_taller' AND sentido = 'entrada'
          AND custodia_id IS NOT NULL AND ubicacion_id IS NOT NULL
          AND orden_id IS NOT NULL AND intervencion_id IS NOT NULL
          AND inventario_devolucion_id IS NOT NULL
          AND num_nonnulls(venta_detalle_id, compra_recepcion_detalle_id) = 0
        )
    );

ALTER TABLE dimension_tech.inventario_reservas
    DROP CONSTRAINT ck_reserva_inventario_estado;

ALTER TABLE dimension_tech.inventario_reservas
    ADD CONSTRAINT ck_reserva_inventario_estado
    CHECK (estado IN ('activa', 'consumida', 'liberada', 'vencida', 'resuelta'));

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_transicion_reserva_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_cantidad_consumida NUMERIC(18,4);
    v_cantidad_retirada NUMERIC(18,4);
    v_cantidad_pendiente NUMERIC(18,4);
BEGIN
    IF TG_OP = 'INSERT' THEN
        IF NEW.estado <> 'activa' THEN
            RAISE EXCEPTION 'Una reserva nueva debe comenzar en estado activa'
                USING ERRCODE = '23514';
        END IF;
        RETURN NEW;
    END IF;

    IF OLD.estado IN ('consumida', 'liberada', 'resuelta')
       AND NEW.estado IS DISTINCT FROM OLD.estado THEN
        RAISE EXCEPTION 'No se puede reabrir una reserva consumida, liberada o resuelta'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.estado = 'consumida' AND OLD.estado IS DISTINCT FROM NEW.estado THEN
        SELECT COALESCE(sum(m.cantidad), 0) + COALESCE((
                   SELECT sum(c.cantidad_consumida)
                     FROM dimension_tech.inventario_custodias c
                    WHERE c.reserva_id = NEW.id
               ), 0)
          INTO v_cantidad_consumida
          FROM dimension_tech.inventario_movimientos m
         WHERE m.reserva_id = NEW.id
           AND m.tipo_movimiento IN ('consumo_reparacion', 'venta');

        IF v_cantidad_consumida <> NEW.cantidad THEN
            RAISE EXCEPTION 'La reserva no puede marcarse consumida: consumo % distinto de cantidad %',
                v_cantidad_consumida, NEW.cantidad USING ERRCODE = '23514';
        END IF;
    END IF;

    IF NEW.estado = 'resuelta' AND OLD.estado IS DISTINCT FROM NEW.estado THEN
        SELECT COALESCE(sum(c.cantidad_retirada), 0)
                 + COALESCE((SELECT sum(m.cantidad)
                               FROM dimension_tech.inventario_movimientos m
                              WHERE m.reserva_id = NEW.id
                                AND m.tipo_movimiento IN ('consumo_reparacion', 'venta')), 0),
               COALESCE(sum(c.cantidad_pendiente), 0)
          INTO v_cantidad_retirada, v_cantidad_pendiente
          FROM dimension_tech.inventario_custodias c
         WHERE c.reserva_id = NEW.id;

        IF v_cantidad_retirada <> NEW.cantidad OR v_cantidad_pendiente <> 0 THEN
            RAISE EXCEPTION 'La reserva solo puede cerrarse como resuelta cuando todo lo retirado está conciliado'
                USING ERRCODE = '23514';
        END IF;
    END IF;

    RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_inventario_reservas_validar_transicion
    ON dimension_tech.inventario_reservas;

CREATE TRIGGER trg_inventario_reservas_validar_transicion
BEFORE INSERT OR UPDATE OF estado ON dimension_tech.inventario_reservas
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_transicion_reserva_inventario();

COMMIT;
