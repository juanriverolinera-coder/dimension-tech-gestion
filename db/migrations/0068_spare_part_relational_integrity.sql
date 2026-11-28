-- Dimensión Tech — cierre de integridad relacional para repuestos, custodia y ubicaciones.
-- No cambia reglas comerciales: hace cumplir en PostgreSQL los vínculos ya usados por los servicios.
BEGIN;

-- Fallar con un diagnóstico explícito antes de instalar claves compuestas.
DO $preflight$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM dimension_tech.orden_repuestos r
          JOIN dimension_tech.ordenes o ON o.id = r.orden_id
         WHERE r.sucursal_id IS DISTINCT FROM o.sucursal_id
    ) THEN
        RAISE EXCEPTION 'Hay requerimientos de repuestos cuya sucursal no coincide con la orden';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.orden_repuestos r
          JOIN dimension_tech.depositos d ON d.id = r.deposito_id
         WHERE r.sucursal_id IS DISTINCT FROM d.sucursal_id
    ) THEN
        RAISE EXCEPTION 'Hay requerimientos de repuestos cuyo depósito pertenece a otra sucursal';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.orden_repuestos_reservas rr
          JOIN dimension_tech.orden_repuestos n ON n.id = rr.orden_repuesto_id
          JOIN dimension_tech.inventario_reservas r ON r.id = rr.reserva_inventario_id
         WHERE r.orden_id IS DISTINCT FROM n.orden_id
            OR r.producto_id IS DISTINCT FROM n.producto_id
            OR r.deposito_id IS DISTINCT FROM n.deposito_id
            OR r.intervencion_id IS DISTINCT FROM n.intervencion_id
            OR rr.cantidad IS DISTINCT FROM r.cantidad
    ) THEN
        RAISE EXCEPTION 'Hay asociaciones de requerimiento/reserva con orden, SKU, depósito, intervención o cantidad incompatibles';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.inventario_custodias c
          LEFT JOIN dimension_tech.inventario_reservas r ON r.id = c.reserva_id
         WHERE r.id IS NULL
            OR r.orden_id IS DISTINCT FROM c.orden_id
            OR r.producto_id IS DISTINCT FROM c.producto_id
            OR r.deposito_id IS DISTINCT FROM c.deposito_id
            OR r.ubicacion_id IS DISTINCT FROM c.ubicacion_origen_id
            OR (r.intervencion_id IS NOT NULL
                AND r.intervencion_id IS DISTINCT FROM c.intervencion_id)
    ) THEN
        RAISE EXCEPTION 'Hay custodias cuyo origen no coincide con su reserva';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.inventario_movimientos m
          JOIN dimension_tech.inventario_custodias c ON c.id = m.custodia_id
         WHERE m.custodia_id IS NOT NULL
           AND (
                m.orden_id IS DISTINCT FROM c.orden_id
             OR m.intervencion_id IS DISTINCT FROM c.intervencion_id
             OR m.producto_id IS DISTINCT FROM c.producto_id
             OR m.deposito_id IS DISTINCT FROM c.deposito_id
             OR (m.tipo_movimiento IN ('retiro_taller', 'consumo_custodia', 'devolucion_taller')
                 AND m.ubicacion_id IS DISTINCT FROM c.ubicacion_origen_id)
             OR (m.tipo_movimiento = 'cuarentena_taller'
                 AND NOT EXISTS (
                     SELECT 1
                       FROM dimension_tech.inventario_devoluciones d
                      WHERE d.id = m.inventario_devolucion_id
                        AND d.tipo_devolucion = 'taller'
                        AND d.producto_id = c.producto_id
                        AND d.deposito_cuarentena_id = c.deposito_id
                        AND d.ubicacion_cuarentena_id = m.ubicacion_id
                 ))
           )
    ) THEN
        RAISE EXCEPTION 'Hay movimientos de custodia que no coinciden con su custodia o devolución de taller';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.orden_repuestos r
          JOIN dimension_tech.solicitudes_compra s ON s.id = r.solicitud_compra_id
         WHERE s.orden_repuesto_id IS DISTINCT FROM r.id
    ) OR EXISTS (
        SELECT 1
          FROM dimension_tech.solicitudes_compra s
          JOIN dimension_tech.orden_repuestos r ON r.id = s.orden_repuesto_id
         WHERE r.solicitud_compra_id IS DISTINCT FROM s.id
    ) THEN
        RAISE EXCEPTION 'Hay vínculos no recíprocos entre requerimientos de repuestos y solicitudes de compra';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.solicitudes_compra s
          JOIN dimension_tech.orden_repuestos r ON r.id = s.orden_repuesto_id
         WHERE s.sucursal_id IS DISTINCT FROM r.sucursal_id
    ) THEN
        RAISE EXCEPTION 'Hay solicitudes de compra de repuestos asignadas a una sucursal distinta de su requerimiento';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.orden_repuestos_historial h
          LEFT JOIN dimension_tech.usuarios u ON u.id = h.actor_usuario_id
         WHERE u.id IS NULL
    ) THEN
        RAISE EXCEPTION 'Hay eventos de historial de repuestos con actor inexistente';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.inventario_custodias c
         WHERE c.cantidad_retirada <> COALESCE((
                   SELECT sum(m.cantidad) FROM dimension_tech.inventario_movimientos m
                    WHERE m.custodia_id = c.id AND m.tipo_movimiento = 'retiro_taller'
               ), 0)
            OR c.cantidad_consumida <> COALESCE((
                   SELECT sum(m.cantidad) FROM dimension_tech.inventario_movimientos m
                    WHERE m.custodia_id = c.id AND m.tipo_movimiento = 'consumo_custodia'
               ), 0)
            OR c.cantidad_devuelta <> COALESCE((
                   SELECT sum(m.cantidad) FROM dimension_tech.inventario_movimientos m
                    WHERE m.custodia_id = c.id AND m.tipo_movimiento = 'devolucion_taller'
               ), 0)
            OR c.cantidad_cuarentena <> COALESCE((
                   SELECT sum(m.cantidad) FROM dimension_tech.inventario_movimientos m
                    WHERE m.custodia_id = c.id AND m.tipo_movimiento = 'cuarentena_taller'
               ), 0)
    ) THEN
        RAISE EXCEPTION 'Hay custodias cuyo detalle de cantidades no coincide con sus movimientos de inventario';
    END IF;
END;
$preflight$;

-- Claves candidatas para que las FK compuestas expresen el alcance real.
CREATE UNIQUE INDEX uq_ordenes_id_sucursal_integridad
    ON dimension_tech.ordenes (id, sucursal_id);
CREATE UNIQUE INDEX uq_depositos_id_sucursal_integridad
    ON dimension_tech.depositos (id, sucursal_id);
CREATE UNIQUE INDEX uq_orden_repuestos_scope_integridad
    ON dimension_tech.orden_repuestos (id, orden_id, producto_id, deposito_id);
CREATE UNIQUE INDEX uq_orden_repuestos_id_sucursal_integridad
    ON dimension_tech.orden_repuestos (id, sucursal_id);
CREATE UNIQUE INDEX uq_orden_repuestos_solicitud_scope_integridad
    ON dimension_tech.orden_repuestos (id, solicitud_compra_id);
CREATE UNIQUE INDEX uq_inventario_reservas_need_scope_integridad
    ON dimension_tech.inventario_reservas (id, orden_id, producto_id, deposito_id, cantidad);
CREATE UNIQUE INDEX uq_inventario_reservas_custodia_scope_integridad
    ON dimension_tech.inventario_reservas
       (id, orden_id, producto_id, deposito_id, ubicacion_id);
CREATE UNIQUE INDEX uq_inventario_custodias_movimiento_scope_integridad
    ON dimension_tech.inventario_custodias
       (id, orden_id, intervencion_id, producto_id, deposito_id);
CREATE UNIQUE INDEX uq_solicitudes_compra_necesidad_scope_integridad
    ON dimension_tech.solicitudes_compra (id, orden_repuesto_id);

ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT fk_orden_repuestos_orden_sucursal_integridad
    FOREIGN KEY (orden_id, sucursal_id)
    REFERENCES dimension_tech.ordenes (id, sucursal_id)
    ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT fk_orden_repuestos_deposito_sucursal_integridad
    FOREIGN KEY (deposito_id, sucursal_id)
    REFERENCES dimension_tech.depositos (id, sucursal_id)
    ON UPDATE RESTRICT ON DELETE RESTRICT;

-- La solicitud y el requerimiento deben ser el mismo vínculo en ambos sentidos.
ALTER TABLE dimension_tech.solicitudes_compra
    ADD CONSTRAINT fk_solicitud_compra_necesidad_sucursal_integridad
    FOREIGN KEY (orden_repuesto_id, sucursal_id)
    REFERENCES dimension_tech.orden_repuestos (id, sucursal_id)
    ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT fk_orden_repuestos_solicitud_misma_necesidad_integridad
    FOREIGN KEY (solicitud_compra_id, id)
    REFERENCES dimension_tech.solicitudes_compra (id, orden_repuesto_id)
    DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE dimension_tech.solicitudes_compra
    ADD CONSTRAINT fk_solicitud_compra_necesidad_reciproca_integridad
    FOREIGN KEY (orden_repuesto_id, id)
    REFERENCES dimension_tech.orden_repuestos (id, solicitud_compra_id)
    DEFERRABLE INITIALLY DEFERRED;

-- Materializa el alcance de cada asociación para que dos FK compuestas puedan
-- comprobar que la reserva pertenece exactamente al requerimiento asociado.
ALTER TABLE dimension_tech.orden_repuestos_reservas
    ADD COLUMN orden_id UUID,
    ADD COLUMN producto_id UUID,
    ADD COLUMN deposito_id UUID;

UPDATE dimension_tech.orden_repuestos_reservas rr
   SET orden_id = n.orden_id,
       producto_id = n.producto_id,
       deposito_id = n.deposito_id
  FROM dimension_tech.orden_repuestos n
 WHERE n.id = rr.orden_repuesto_id;

ALTER TABLE dimension_tech.orden_repuestos_reservas
    ALTER COLUMN orden_id SET NOT NULL,
    ALTER COLUMN producto_id SET NOT NULL,
    ALTER COLUMN deposito_id SET NOT NULL;

CREATE INDEX ix_orden_repuestos_reservas_scope_integridad
    ON dimension_tech.orden_repuestos_reservas
       (orden_repuesto_id, orden_id, producto_id, deposito_id);

ALTER TABLE dimension_tech.orden_repuestos_reservas
    ADD CONSTRAINT fk_orden_repuestos_reservas_necesidad_scope
    FOREIGN KEY (orden_repuesto_id, orden_id, producto_id, deposito_id)
    REFERENCES dimension_tech.orden_repuestos (id, orden_id, producto_id, deposito_id)
    ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech.orden_repuestos_reservas
    ADD CONSTRAINT fk_orden_repuestos_reservas_reserva_scope
    FOREIGN KEY (reserva_inventario_id, orden_id, producto_id, deposito_id, cantidad)
    REFERENCES dimension_tech.inventario_reservas (id, orden_id, producto_id, deposito_id, cantidad)
    ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_vinculo_orden_repuesto_reserva()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_need RECORD;
    v_reservation RECORD;
BEGIN
    SELECT orden_id, producto_id, deposito_id, intervencion_id
      INTO v_need
      FROM dimension_tech.orden_repuestos
     WHERE id = NEW.orden_repuesto_id
     FOR KEY SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'El requerimiento de repuesto asociado no existe'
            USING ERRCODE = '23503';
    END IF;

    SELECT orden_id, producto_id, deposito_id, intervencion_id, cantidad
      INTO v_reservation
      FROM dimension_tech.inventario_reservas
     WHERE id = NEW.reserva_inventario_id
     FOR KEY SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'La reserva de inventario asociada no existe'
            USING ERRCODE = '23503';
    END IF;

    IF v_reservation.orden_id IS DISTINCT FROM v_need.orden_id
       OR v_reservation.producto_id IS DISTINCT FROM v_need.producto_id
       OR v_reservation.deposito_id IS DISTINCT FROM v_need.deposito_id
       OR v_reservation.intervencion_id IS DISTINCT FROM v_need.intervencion_id THEN
        RAISE EXCEPTION 'La reserva debe corresponder a la misma orden, intervención, SKU y depósito del requerimiento'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.cantidad IS DISTINCT FROM v_reservation.cantidad THEN
        RAISE EXCEPTION 'La cantidad asociada debe coincidir exactamente con la cantidad original de la reserva'
            USING ERRCODE = '23514';
    END IF;

    NEW.orden_id := v_need.orden_id;
    NEW.producto_id := v_need.producto_id;
    NEW.deposito_id := v_need.deposito_id;
    RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_orden_repuestos_reservas_validar_scope
BEFORE INSERT ON dimension_tech.orden_repuestos_reservas
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_vinculo_orden_repuesto_reserva();

-- Una custodia conserva para siempre su reserva, orden, intervención, SKU,
-- depósito, ubicación de origen y datos de retiro.
ALTER TABLE dimension_tech.inventario_custodias
    ADD CONSTRAINT fk_inventario_custodia_reserva_scope_integridad
    FOREIGN KEY (reserva_id, orden_id, producto_id, deposito_id, ubicacion_origen_id)
    REFERENCES dimension_tech.inventario_reservas
       (id, orden_id, producto_id, deposito_id, ubicacion_id)
    ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech.inventario_movimientos
    ADD CONSTRAINT fk_inventario_movimiento_custodia_scope_integridad
    FOREIGN KEY (custodia_id, orden_id, intervencion_id, producto_id, deposito_id)
    REFERENCES dimension_tech.inventario_custodias
       (id, orden_id, intervencion_id, producto_id, deposito_id)
    ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_origen_custodia_taller()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_reservation RECORD;
    v_location RECORD;
    v_already_withdrawn NUMERIC(18,4);
    v_direct_consumed NUMERIC(18,4);
BEGIN
    IF TG_OP = 'UPDATE'
       AND ROW(NEW.reserva_id, NEW.orden_id, NEW.intervencion_id, NEW.producto_id,
               NEW.deposito_id, NEW.ubicacion_origen_id, NEW.cantidad_retirada,
               NEW.idempotencia, NEW.motivo_retiro, NEW.retirado_por, NEW.retirado_en)
           IS DISTINCT FROM
           ROW(OLD.reserva_id, OLD.orden_id, OLD.intervencion_id, OLD.producto_id,
               OLD.deposito_id, OLD.ubicacion_origen_id, OLD.cantidad_retirada,
               OLD.idempotencia, OLD.motivo_retiro, OLD.retirado_por, OLD.retirado_en) THEN
        RAISE EXCEPTION 'La identidad y el origen de una custodia son inmutables'
            USING ERRCODE = '23514';
    END IF;

    SELECT producto_id, deposito_id, orden_id, intervencion_id, ubicacion_id,
           cantidad, estado
      INTO v_reservation
      FROM dimension_tech.inventario_reservas
     WHERE id = NEW.reserva_id
     FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'La reserva de origen de la custodia no existe'
            USING ERRCODE = '23503';
    END IF;

    IF TG_OP = 'INSERT' THEN
        IF v_reservation.estado IS DISTINCT FROM 'activa' THEN
            RAISE EXCEPTION 'Solo una reserva activa puede originar una nueva custodia'
                USING ERRCODE = '23514';
        END IF;

        SELECT COALESCE(sum(cantidad_retirada), 0)
          INTO v_already_withdrawn
          FROM dimension_tech.inventario_custodias
         WHERE reserva_id = NEW.reserva_id;

        SELECT COALESCE(sum(cantidad), 0)
          INTO v_direct_consumed
          FROM dimension_tech.inventario_movimientos
         WHERE reserva_id = NEW.reserva_id
           AND tipo_movimiento IN ('consumo_reparacion', 'venta');

        IF v_already_withdrawn + v_direct_consumed + NEW.cantidad_retirada
           > v_reservation.cantidad THEN
            RAISE EXCEPTION 'La cantidad retirada y consumida supera la reserva original'
                USING ERRCODE = '23514';
        END IF;
    END IF;

    SELECT producto_id, deposito_id, zona, estado
      INTO v_location
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = NEW.ubicacion_origen_id
     FOR KEY SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'La ubicación de origen de la custodia no existe'
            USING ERRCODE = '23503';
    END IF;

    IF v_reservation.producto_id IS DISTINCT FROM NEW.producto_id
       OR v_reservation.deposito_id IS DISTINCT FROM NEW.deposito_id
       OR v_reservation.orden_id IS DISTINCT FROM NEW.orden_id
       OR v_reservation.ubicacion_id IS DISTINCT FROM NEW.ubicacion_origen_id
       OR (v_reservation.intervencion_id IS NOT NULL
           AND v_reservation.intervencion_id IS DISTINCT FROM NEW.intervencion_id)
       OR v_location.producto_id IS DISTINCT FROM NEW.producto_id
       OR v_location.deposito_id IS DISTINCT FROM NEW.deposito_id
       OR v_location.zona IS DISTINCT FROM 'ALMACENAMIENTO'
       OR v_location.estado IS DISTINCT FROM 'ACTIVA' THEN
        RAISE EXCEPTION 'La custodia debe corresponder a la reserva y ubicación activa de almacenamiento originales'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_inventario_custodia_origen_valido
    ON dimension_tech.inventario_custodias;

CREATE TRIGGER trg_inventario_custodia_origen_valido
BEFORE INSERT OR UPDATE OF reserva_id, orden_id, intervencion_id, producto_id,
                           deposito_id, ubicacion_origen_id, cantidad_retirada,
                           idempotencia, motivo_retiro, retirado_por, retirado_en
ON dimension_tech.inventario_custodias
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_origen_custodia_taller();

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_zona_movimiento_custodia()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_custody RECORD;
    v_location RECORD;
    v_return RECORD;
    v_expected_zone VARCHAR(20);
BEGIN
    IF NEW.custodia_id IS NULL THEN
        RETURN NEW;
    END IF;

    SELECT reserva_id, orden_id, intervencion_id, producto_id, deposito_id,
           ubicacion_origen_id
      INTO v_custody
      FROM dimension_tech.inventario_custodias
     WHERE id = NEW.custodia_id
     FOR KEY SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'La custodia del movimiento no existe'
            USING ERRCODE = '23503';
    END IF;

    IF NEW.orden_id IS DISTINCT FROM v_custody.orden_id
       OR NEW.intervencion_id IS DISTINCT FROM v_custody.intervencion_id
       OR NEW.producto_id IS DISTINCT FROM v_custody.producto_id
       OR NEW.deposito_id IS DISTINCT FROM v_custody.deposito_id THEN
        RAISE EXCEPTION 'El movimiento debe conservar la orden, intervención, SKU y depósito de la custodia'
            USING ERRCODE = '23514';
    END IF;

    v_expected_zone := CASE
        WHEN NEW.tipo_movimiento = 'cuarentena_taller' THEN 'CUARENTENA'
        WHEN NEW.tipo_movimiento IN ('retiro_taller', 'consumo_custodia', 'devolucion_taller')
            THEN 'ALMACENAMIENTO'
        ELSE NULL
    END;

    SELECT zona, producto_id, deposito_id, estado
      INTO v_location
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = NEW.ubicacion_id
     FOR KEY SHARE;

    IF v_expected_zone IS NULL
       OR NOT FOUND
       OR v_location.zona IS DISTINCT FROM v_expected_zone
       OR v_location.producto_id IS DISTINCT FROM v_custody.producto_id
       OR v_location.deposito_id IS DISTINCT FROM v_custody.deposito_id
       OR v_location.estado IS DISTINCT FROM 'ACTIVA' THEN
        RAISE EXCEPTION 'El movimiento de custodia debe apuntar a una ubicación activa de la zona, SKU y depósito correctos'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.tipo_movimiento IN ('retiro_taller', 'consumo_custodia', 'devolucion_taller')
       AND NEW.ubicacion_id IS DISTINCT FROM v_custody.ubicacion_origen_id THEN
        RAISE EXCEPTION 'El movimiento de almacenamiento debe conservar la ubicación de origen de la custodia'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.tipo_movimiento = 'cuarentena_taller' THEN
        SELECT tipo_devolucion, producto_id, cantidad, deposito_cuarentena_id, ubicacion_cuarentena_id
          INTO v_return
          FROM dimension_tech.inventario_devoluciones
         WHERE id = NEW.inventario_devolucion_id
         FOR KEY SHARE;

        IF NOT FOUND
           OR v_return.tipo_devolucion IS DISTINCT FROM 'taller'
           OR v_return.producto_id IS DISTINCT FROM v_custody.producto_id
           OR v_return.cantidad IS DISTINCT FROM NEW.cantidad
           OR v_return.deposito_cuarentena_id IS DISTINCT FROM v_custody.deposito_id
           OR v_return.ubicacion_cuarentena_id IS DISTINCT FROM NEW.ubicacion_id THEN
            RAISE EXCEPTION 'La cuarentena del taller debe vincular una devolución de taller del mismo SKU, depósito y ubicación'
                USING ERRCODE = '23514';
        END IF;
    ELSIF NEW.inventario_devolucion_id IS NOT NULL THEN
        RAISE EXCEPTION 'Solo un movimiento de cuarentena de taller puede vincular una devolución'
            USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_inventario_movimiento_custodia_zona
    ON dimension_tech.inventario_movimientos;

CREATE TRIGGER trg_inventario_movimiento_custodia_zona
BEFORE INSERT ON dimension_tech.inventario_movimientos
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_zona_movimiento_custodia();

-- El detalle de la custodia y sus movimientos deben coincidir al finalizar
-- cada transacción; los servicios actualizan ambos dentro de la misma unidad.
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_custodia_ledger_conciliado()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_custody_id UUID;
    v_custody RECORD;
    v_movements RECORD;
BEGIN
    IF TG_TABLE_NAME = 'inventario_custodias' THEN
        v_custody_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.id ELSE NEW.id END;
    ELSE
        v_custody_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.custodia_id ELSE NEW.custodia_id END;
    END IF;

    IF v_custody_id IS NULL THEN
        RETURN NULL;
    END IF;

    SELECT id, cantidad_retirada, cantidad_consumida, cantidad_devuelta, cantidad_cuarentena
      INTO v_custody
      FROM dimension_tech.inventario_custodias
     WHERE id = v_custody_id;

    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    SELECT COALESCE(sum(cantidad) FILTER (WHERE tipo_movimiento = 'retiro_taller'), 0) AS retirado,
           COALESCE(sum(cantidad) FILTER (WHERE tipo_movimiento = 'consumo_custodia'), 0) AS consumido,
           COALESCE(sum(cantidad) FILTER (WHERE tipo_movimiento = 'devolucion_taller'), 0) AS devuelto,
           COALESCE(sum(cantidad) FILTER (WHERE tipo_movimiento = 'cuarentena_taller'), 0) AS cuarentena
      INTO v_movements
      FROM dimension_tech.inventario_movimientos
     WHERE custodia_id = v_custody_id;

    IF v_movements.retirado IS DISTINCT FROM v_custody.cantidad_retirada
       OR v_movements.consumido IS DISTINCT FROM v_custody.cantidad_consumida
       OR v_movements.devuelto IS DISTINCT FROM v_custody.cantidad_devuelta
       OR v_movements.cuarentena IS DISTINCT FROM v_custody.cantidad_cuarentena THEN
        RAISE EXCEPTION 'Las cantidades de la custodia % no coinciden con su libro de movimientos', v_custody_id
            USING ERRCODE = '23514';
    END IF;
    RETURN NULL;
END;
$function$;

CREATE CONSTRAINT TRIGGER ct_inventario_custodia_ledger_conciliado
AFTER INSERT OR UPDATE ON dimension_tech.inventario_custodias
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_custodia_ledger_conciliado();

CREATE CONSTRAINT TRIGGER ct_inventario_movimiento_custodia_ledger_conciliado
AFTER INSERT ON dimension_tech.inventario_movimientos
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_custodia_ledger_conciliado();

-- La identidad de una ubicación QR no se puede reasignar a otro SKU o depósito.
CREATE OR REPLACE FUNCTION dimension_tech.fn_inventario_ubicacion_identidad_inmutable()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
    IF ROW(NEW.producto_id, NEW.deposito_id, NEW.qr_token)
       IS DISTINCT FROM ROW(OLD.producto_id, OLD.deposito_id, OLD.qr_token) THEN
        RAISE EXCEPTION 'La identidad de una ubicación QR es inmutable; crear otra ubicación para un nuevo SKU o depósito'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_inventario_ubicacion_identidad_inmutable
BEFORE UPDATE OF producto_id, deposito_id, qr_token
ON dimension_tech.inventario_ubicaciones
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_inventario_ubicacion_identidad_inmutable();

-- No se puede inactivar una ubicación que todavía participa en una operación
-- abierta, aunque su saldo proyectado sea cero.
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_inactivacion_ubicacion_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
    IF NEW.estado = 'INACTIVA' AND OLD.estado IS DISTINCT FROM NEW.estado THEN
        IF EXISTS (
            SELECT 1
              FROM dimension_tech.inventario_ubicacion_existencias
             WHERE ubicacion_id = OLD.id
               AND (cantidad_fisica <> 0 OR cantidad_reservada <> 0
                    OR cantidad_bloqueada <> 0 OR cantidad_disponible <> 0)
        ) OR EXISTS (
            SELECT 1
              FROM dimension_tech.inventario_reservas
             WHERE ubicacion_id = OLD.id
               AND lower(estado) = 'activa'
        ) OR EXISTS (
            SELECT 1
              FROM dimension_tech.inventario_custodias
             WHERE ubicacion_origen_id = OLD.id
               AND cantidad_pendiente > 0
        ) OR EXISTS (
            SELECT 1
              FROM dimension_tech.inventario_devoluciones
             WHERE ubicacion_cuarentena_id = OLD.id
               AND estado IN ('cuarentena', 'evaluacion')
        ) THEN
            RAISE EXCEPTION 'No se puede inactivar una ubicación con stock, reserva, custodia o devolución pendiente'
                USING ERRCODE = '23514';
        END IF;
    END IF;
    RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_inventario_ubicacion_no_inactivar_con_referencias
BEFORE UPDATE OF estado
ON dimension_tech.inventario_ubicaciones
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_inactivacion_ubicacion_inventario();

-- Valida ambos lados de la proyección global/ubicaciones. El bloqueo del saldo
-- global serializa las escrituras por SKU y depósito antes de comparar sumas.
CREATE OR REPLACE FUNCTION dimension_tech.fn_assert_saldos_ubicacion_inventario(
    p_producto_id UUID,
    p_deposito_id UUID
)
RETURNS void
LANGUAGE plpgsql
AS $function$
DECLARE
    v_global RECORD;
    v_totals RECORD;
    v_has_global BOOLEAN;
BEGIN
    IF p_producto_id IS NULL OR p_deposito_id IS NULL THEN
        RETURN;
    END IF;

    PERFORM 1
      FROM dimension_tech.inventario_existencias
     WHERE producto_id = p_producto_id AND deposito_id = p_deposito_id
     FOR UPDATE;

    SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada, cantidad_disponible
      INTO v_global
      FROM dimension_tech.inventario_existencias
     WHERE producto_id = p_producto_id AND deposito_id = p_deposito_id;
    v_has_global := FOUND;

    SELECT COALESCE(sum(le.cantidad_fisica), 0) AS fisica,
           COALESCE(sum(le.cantidad_reservada), 0) AS reservada,
           COALESCE(sum(le.cantidad_bloqueada), 0) AS bloqueada,
           COALESCE(sum(le.cantidad_disponible), 0) AS disponible,
           COALESCE(bool_or(
               l.zona = 'CUARENTENA'
               AND (COALESCE(le.cantidad_reservada, 0) <> 0
                    OR COALESCE(le.cantidad_bloqueada, 0) <> COALESCE(le.cantidad_fisica, 0)
                    OR COALESCE(le.cantidad_disponible, 0) <> 0)
           ), false) AS cuarentena_inconsistente,
           COALESCE(bool_or(
               l.estado <> 'ACTIVA'
               AND (COALESCE(le.cantidad_fisica, 0) <> 0
                    OR COALESCE(le.cantidad_reservada, 0) <> 0
                    OR COALESCE(le.cantidad_bloqueada, 0) <> 0
                    OR COALESCE(le.cantidad_disponible, 0) <> 0)
           ), false) AS ubicacion_inactiva_con_saldo
      INTO v_totals
      FROM dimension_tech.inventario_ubicaciones l
      LEFT JOIN dimension_tech.inventario_ubicacion_existencias le
        ON le.ubicacion_id = l.id
     WHERE l.producto_id = p_producto_id AND l.deposito_id = p_deposito_id;

    IF v_totals.cuarentena_inconsistente THEN
        RAISE EXCEPTION 'El saldo de cuarentena debe estar totalmente bloqueado y no disponible para producto % y depósito %',
            p_producto_id, p_deposito_id USING ERRCODE = '23514';
    END IF;

    IF v_totals.ubicacion_inactiva_con_saldo THEN
        RAISE EXCEPTION 'Una ubicación inactiva no puede conservar saldo para producto % y depósito %',
            p_producto_id, p_deposito_id USING ERRCODE = '23514';
    END IF;

    IF NOT v_has_global THEN
        IF v_totals.fisica <> 0 OR v_totals.reservada <> 0
           OR v_totals.bloqueada <> 0 OR v_totals.disponible <> 0 THEN
            RAISE EXCEPTION 'Hay saldo en ubicaciones sin saldo global para producto % y depósito %',
                p_producto_id, p_deposito_id USING ERRCODE = '23514';
        END IF;
        RETURN;
    END IF;

    IF v_totals.fisica > v_global.cantidad_fisica
       OR v_totals.reservada > v_global.cantidad_reservada
       OR v_totals.bloqueada > v_global.cantidad_bloqueada
       OR v_totals.disponible > v_global.cantidad_disponible THEN
        RAISE EXCEPTION 'Los saldos por ubicación superan el saldo global del producto % en depósito %',
            p_producto_id, p_deposito_id USING ERRCODE = '23514';
    END IF;
END;
$function$;

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_saldos_ubicacion_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_product_id UUID;
    v_warehouse_id UUID;
    v_location_id UUID;
BEGIN
    IF TG_TABLE_NAME = 'inventario_existencias' THEN
        IF TG_OP IN ('UPDATE', 'DELETE') THEN
            PERFORM dimension_tech.fn_assert_saldos_ubicacion_inventario(
                OLD.producto_id, OLD.deposito_id);
        END IF;
        IF TG_OP IN ('INSERT', 'UPDATE') THEN
            PERFORM dimension_tech.fn_assert_saldos_ubicacion_inventario(
                NEW.producto_id, NEW.deposito_id);
        END IF;
    ELSIF TG_TABLE_NAME = 'inventario_ubicacion_existencias' THEN
        IF TG_OP IN ('UPDATE', 'DELETE') THEN
            v_location_id := OLD.ubicacion_id;
            SELECT producto_id, deposito_id INTO v_product_id, v_warehouse_id
              FROM dimension_tech.inventario_ubicaciones WHERE id = v_location_id;
            IF FOUND THEN
                PERFORM dimension_tech.fn_assert_saldos_ubicacion_inventario(
                    v_product_id, v_warehouse_id);
            END IF;
        END IF;
        IF TG_OP IN ('INSERT', 'UPDATE') THEN
            v_location_id := NEW.ubicacion_id;
            SELECT producto_id, deposito_id INTO v_product_id, v_warehouse_id
              FROM dimension_tech.inventario_ubicaciones WHERE id = v_location_id;
            IF FOUND THEN
                PERFORM dimension_tech.fn_assert_saldos_ubicacion_inventario(
                    v_product_id, v_warehouse_id);
            END IF;
        END IF;
    ELSIF TG_TABLE_NAME = 'inventario_ubicaciones' THEN
        IF TG_OP = 'UPDATE' THEN
            PERFORM dimension_tech.fn_assert_saldos_ubicacion_inventario(
                OLD.producto_id, OLD.deposito_id);
            PERFORM dimension_tech.fn_assert_saldos_ubicacion_inventario(
                NEW.producto_id, NEW.deposito_id);
        END IF;
    END IF;
    RETURN NULL;
END;
$function$;

DROP TRIGGER IF EXISTS ct_inventario_ubicacion_saldos_conciliados
    ON dimension_tech.inventario_ubicacion_existencias;

CREATE CONSTRAINT TRIGGER ct_inventario_ubicacion_saldos_conciliados
AFTER INSERT OR UPDATE OR DELETE ON dimension_tech.inventario_ubicacion_existencias
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_saldos_ubicacion_inventario();

CREATE CONSTRAINT TRIGGER ct_inventario_saldos_globales_conciliados
AFTER INSERT OR UPDATE OR DELETE ON dimension_tech.inventario_existencias
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_saldos_ubicacion_inventario();

CREATE CONSTRAINT TRIGGER ct_inventario_ubicacion_metadata_conciliada
AFTER UPDATE OF zona, estado, producto_id, deposito_id
ON dimension_tech.inventario_ubicaciones
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_saldos_ubicacion_inventario();

-- Los historiales y las asignaciones son append-only: las correcciones se
-- registran con nuevos eventos, no editando o eliminando los anteriores.
CREATE OR REPLACE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
    RAISE EXCEPTION 'El historial y las asociaciones confirmadas son append-only'
        USING ERRCODE = '55000';
END;
$function$;

ALTER TABLE dimension_tech.orden_repuestos_historial
    ADD CONSTRAINT fk_orden_repuestos_historial_actor
    FOREIGN KEY (actor_usuario_id)
    REFERENCES dimension_tech.usuarios(id)
    ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE TRIGGER trg_orden_repuestos_historial_no_mutar
BEFORE UPDATE OR DELETE ON dimension_tech.orden_repuestos_historial
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_inventario();

CREATE TRIGGER trg_orden_repuestos_historial_no_truncate
BEFORE TRUNCATE ON dimension_tech.orden_repuestos_historial
FOR EACH STATEMENT
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_inventario();

CREATE TRIGGER trg_inventario_ubicaciones_historial_no_mutar
BEFORE UPDATE OR DELETE ON dimension_tech.inventario_ubicaciones_historial
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_inventario();

CREATE TRIGGER trg_inventario_ubicaciones_historial_no_truncate
BEFORE TRUNCATE ON dimension_tech.inventario_ubicaciones_historial
FOR EACH STATEMENT
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_inventario();

CREATE TRIGGER trg_orden_repuestos_reservas_no_mutar
BEFORE UPDATE OR DELETE ON dimension_tech.orden_repuestos_reservas
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_inventario();

CREATE TRIGGER trg_orden_repuestos_reservas_no_truncate
BEFORE TRUNCATE ON dimension_tech.orden_repuestos_reservas
FOR EACH STATEMENT
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_inventario();

COMMIT;
