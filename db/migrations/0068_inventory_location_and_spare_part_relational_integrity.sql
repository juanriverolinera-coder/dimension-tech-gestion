-- Dimensión Tech — cierre de relaciones y proyecciones del ciclo de repuestos.
-- Refuerza contexto de sucursal/orden, reservas, solicitudes, custodia y ubicaciones.
-- No define políticas comerciales ni altera saldos: solo valida referencias existentes.
BEGIN;

-- ---------------------------------------------------------------------------
-- 1. Contexto relacional: una necesidad debe pertenecer a la sucursal de su
--    orden y de su depósito. Una solicitud vinculada debe pertenecer a la
--    misma sucursal y apuntar recíprocamente al requerimiento.
-- ---------------------------------------------------------------------------
ALTER TABLE dimension_tech.ordenes
    ADD CONSTRAINT uq_ordenes_id_sucursal_integridad_0068
    UNIQUE (id, sucursal_id);

ALTER TABLE dimension_tech.depositos
    ADD CONSTRAINT uq_depositos_id_sucursal_integridad_0068
    UNIQUE (id, sucursal_id);

ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT uq_orden_repuestos_id_sucursal_integridad_0068
        UNIQUE (id, sucursal_id),
    ADD CONSTRAINT uq_orden_repuestos_contexto_integridad_0068
        UNIQUE (id, orden_id, producto_id, deposito_id),
    ADD CONSTRAINT uq_orden_repuestos_solicitud_integridad_0068
        UNIQUE (id, solicitud_compra_id);

ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT fk_orden_repuestos_orden_sucursal_integridad_0068
        FOREIGN KEY (orden_id, sucursal_id)
        REFERENCES dimension_tech.ordenes (id, sucursal_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    ADD CONSTRAINT fk_orden_repuestos_deposito_sucursal_integridad_0068
        FOREIGN KEY (deposito_id, sucursal_id)
        REFERENCES dimension_tech.depositos (id, sucursal_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech.solicitudes_compra
    ADD CONSTRAINT uq_solicitudes_compra_id_repuesto_integridad_0068
        UNIQUE (id, orden_repuesto_id);

ALTER TABLE dimension_tech.solicitudes_compra
    ADD CONSTRAINT fk_solicitudes_compra_repuesto_sucursal_integridad_0068
        FOREIGN KEY (orden_repuesto_id, sucursal_id)
        REFERENCES dimension_tech.orden_repuestos (id, sucursal_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    ADD CONSTRAINT fk_solicitudes_compra_requerimiento_reciproco_integridad_0068
        FOREIGN KEY (orden_repuesto_id, id)
        REFERENCES dimension_tech.orden_repuestos (id, solicitud_compra_id)
        DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE dimension_tech.orden_repuestos
    ADD CONSTRAINT fk_orden_repuestos_solicitud_reciproca_integridad_0068
        FOREIGN KEY (solicitud_compra_id, id)
        REFERENCES dimension_tech.solicitudes_compra (id, orden_repuesto_id)
        DEFERRABLE INITIALLY DEFERRED;

ALTER TABLE dimension_tech.orden_repuestos_historial
    ADD CONSTRAINT fk_orden_repuestos_historial_actor_integridad_0068
        FOREIGN KEY (actor_usuario_id)
        REFERENCES dimension_tech.usuarios (id)
        ON UPDATE RESTRICT ON DELETE RESTRICT;

-- ---------------------------------------------------------------------------
-- 2. La relación requerimiento-reserva debe conservar exactamente orden,
--    producto, depósito y cantidad de la reserva original.
-- ---------------------------------------------------------------------------
ALTER TABLE dimension_tech.inventario_reservas
    ADD CONSTRAINT uq_inventario_reservas_contexto_requerimiento_integridad_0068
    UNIQUE (id, orden_id, producto_id, deposito_id, cantidad);

ALTER TABLE dimension_tech.orden_repuestos_reservas
    ADD COLUMN orden_id UUID,
    ADD COLUMN producto_id UUID,
    ADD COLUMN deposito_id UUID;

DO $backfill$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM dimension_tech.orden_repuestos_reservas rr
          JOIN dimension_tech.orden_repuestos n ON n.id = rr.orden_repuesto_id
          JOIN dimension_tech.inventario_reservas r ON r.id = rr.reserva_inventario_id
         WHERE n.orden_id IS DISTINCT FROM r.orden_id
            OR n.producto_id IS DISTINCT FROM r.producto_id
            OR n.deposito_id IS DISTINCT FROM r.deposito_id
            OR rr.cantidad IS DISTINCT FROM r.cantidad
    ) THEN
        RAISE EXCEPTION 'Hay vínculos requerimiento-reserva con orden, producto, depósito o cantidad incompatibles; se requiere conciliación antes de migrar';
    END IF;
END
$backfill$;

UPDATE dimension_tech.orden_repuestos_reservas rr
   SET orden_id = n.orden_id,
       producto_id = n.producto_id,
       deposito_id = n.deposito_id
  FROM dimension_tech.orden_repuestos n
 WHERE n.id = rr.orden_repuesto_id;

ALTER TABLE dimension_tech.orden_repuestos_reservas
    ALTER COLUMN orden_id SET NOT NULL,
    ALTER COLUMN producto_id SET NOT NULL,
    ALTER COLUMN deposito_id SET NOT NULL,
    ADD CONSTRAINT fk_orden_repuestos_reservas_requerimiento_contexto_integridad_0068
        FOREIGN KEY (orden_repuesto_id, orden_id, producto_id, deposito_id)
        REFERENCES dimension_tech.orden_repuestos (id, orden_id, producto_id, deposito_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    ADD CONSTRAINT fk_orden_repuestos_reservas_reserva_contexto_integridad_0068
        FOREIGN KEY (reserva_inventario_id, orden_id, producto_id, deposito_id, cantidad)
        REFERENCES dimension_tech.inventario_reservas (id, orden_id, producto_id, deposito_id, cantidad)
        ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_contexto_orden_repuesto_reserva()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_need RECORD;
    v_reservation RECORD;
BEGIN
    SELECT orden_id, producto_id, deposito_id
      INTO v_need
      FROM dimension_tech.orden_repuestos
     WHERE id = NEW.orden_repuesto_id
     FOR KEY SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'El requerimiento de repuesto no existe'
            USING ERRCODE = '23503';
    END IF;

    SELECT orden_id, producto_id, deposito_id, cantidad
      INTO v_reservation
      FROM dimension_tech.inventario_reservas
     WHERE id = NEW.reserva_inventario_id
     FOR KEY SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'La reserva de inventario no existe'
            USING ERRCODE = '23503';
    END IF;

    IF v_need.orden_id IS DISTINCT FROM v_reservation.orden_id
       OR v_need.producto_id IS DISTINCT FROM v_reservation.producto_id
       OR v_need.deposito_id IS DISTINCT FROM v_reservation.deposito_id
       OR NEW.cantidad IS DISTINCT FROM v_reservation.cantidad THEN
        RAISE EXCEPTION 'La reserva no corresponde al mismo requerimiento, orden, producto, depósito y cantidad'
            USING ERRCODE = '23514';
    END IF;

    NEW.orden_id := v_need.orden_id;
    NEW.producto_id := v_need.producto_id;
    NEW.deposito_id := v_need.deposito_id;
    RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_orden_repuestos_reservas_contexto_integridad_0068
BEFORE INSERT OR UPDATE OF orden_repuesto_id, reserva_inventario_id, cantidad,
                           orden_id, producto_id, deposito_id
ON dimension_tech.orden_repuestos_reservas
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_contexto_orden_repuesto_reserva();

-- ---------------------------------------------------------------------------
-- 3. Custodia y movimientos: las claves compuestas impiden mezclar reservas,
--    órdenes, intervenciones, productos y depósitos.
-- ---------------------------------------------------------------------------
ALTER TABLE dimension_tech.inventario_reservas
    ADD CONSTRAINT uq_inventario_reservas_contexto_custodia_integridad_0068
    UNIQUE (id, orden_id, producto_id, deposito_id, ubicacion_id);

ALTER TABLE dimension_tech.inventario_custodias
    ADD CONSTRAINT uq_inventario_custodias_contexto_movimiento_integridad_0068
    UNIQUE (id, orden_id, intervencion_id, producto_id, deposito_id),
    ADD CONSTRAINT fk_inventario_custodia_reserva_contexto_integridad_0068
        FOREIGN KEY (reserva_id, orden_id, producto_id, deposito_id, ubicacion_origen_id)
        REFERENCES dimension_tech.inventario_reservas
            (id, orden_id, producto_id, deposito_id, ubicacion_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech.inventario_movimientos
    ADD CONSTRAINT fk_inventario_movimiento_custodia_contexto_integridad_0068
        FOREIGN KEY (custodia_id, orden_id, intervencion_id, producto_id, deposito_id)
        REFERENCES dimension_tech.inventario_custodias
            (id, orden_id, intervencion_id, producto_id, deposito_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT;

-- ---------------------------------------------------------------------------
-- 4. Proyección global/ubicaciones. El saldo global puede incluir unidades
--    todavía no ubicadas, pero nunca ser menor que la suma de compartimientos.
--    Se valida en ambos sentidos y también al modificar/eliminar el global.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION dimension_tech.fn_assert_inventory_location_projection(
    p_producto_id UUID,
    p_deposito_id UUID
)
RETURNS void
LANGUAGE plpgsql
AS $function$
DECLARE
    v_global RECORD;
    v_has_global BOOLEAN;
    v_location_physical NUMERIC(18,4);
    v_location_reserved NUMERIC(18,4);
    v_location_blocked NUMERIC(18,4);
    v_location_available NUMERIC(18,4);
BEGIN
    SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada, cantidad_disponible
      INTO v_global
      FROM dimension_tech.inventario_existencias
     WHERE producto_id = p_producto_id
       AND deposito_id = p_deposito_id
     FOR UPDATE;

    v_has_global := FOUND;

    SELECT COALESCE(sum(le.cantidad_fisica), 0),
           COALESCE(sum(le.cantidad_reservada), 0),
           COALESCE(sum(le.cantidad_bloqueada), 0),
           COALESCE(sum(le.cantidad_disponible), 0)
      INTO v_location_physical, v_location_reserved,
           v_location_blocked, v_location_available
      FROM dimension_tech.inventario_ubicacion_existencias le
      JOIN dimension_tech.inventario_ubicaciones l ON l.id = le.ubicacion_id
     WHERE l.producto_id = p_producto_id
       AND l.deposito_id = p_deposito_id;

    IF NOT v_has_global THEN
        IF v_location_physical > 0 OR v_location_reserved > 0
           OR v_location_blocked > 0 OR v_location_available > 0 THEN
            RAISE EXCEPTION 'Hay saldo en ubicaciones sin saldo global para producto % y depósito %',
                p_producto_id, p_deposito_id
                USING ERRCODE = '23514';
        END IF;
        RETURN;
    END IF;

    IF v_location_physical > v_global.cantidad_fisica
       OR v_location_reserved > v_global.cantidad_reservada
       OR v_location_blocked > v_global.cantidad_bloqueada
       OR v_location_available > v_global.cantidad_disponible THEN
        RAISE EXCEPTION 'Los saldos por compartimiento superan el saldo global del producto % en depósito %',
            p_producto_id, p_deposito_id
            USING ERRCODE = '23514';
    END IF;
END;
$function$;

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_saldos_ubicacion_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_location_id UUID;
    v_producto_id UUID;
    v_deposito_id UUID;
BEGIN
    v_location_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.ubicacion_id ELSE NEW.ubicacion_id END;

    SELECT producto_id, deposito_id
      INTO v_producto_id, v_deposito_id
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = v_location_id;

    IF FOUND THEN
        PERFORM dimension_tech.fn_assert_inventory_location_projection(v_producto_id, v_deposito_id);
    END IF;

    IF TG_OP = 'UPDATE' AND OLD.ubicacion_id IS DISTINCT FROM NEW.ubicacion_id THEN
        SELECT producto_id, deposito_id
          INTO v_producto_id, v_deposito_id
          FROM dimension_tech.inventario_ubicaciones
         WHERE id = OLD.ubicacion_id;

        IF FOUND THEN
            PERFORM dimension_tech.fn_assert_inventory_location_projection(v_producto_id, v_deposito_id);
        END IF;
    END IF;

    RETURN NULL;
END;
$function$;

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_saldos_globales_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
    IF TG_OP = 'DELETE' THEN
        PERFORM dimension_tech.fn_assert_inventory_location_projection(OLD.producto_id, OLD.deposito_id);
        RETURN NULL;
    END IF;

    IF TG_OP = 'UPDATE'
       AND (OLD.producto_id, OLD.deposito_id)
           IS DISTINCT FROM (NEW.producto_id, NEW.deposito_id) THEN
        PERFORM dimension_tech.fn_assert_inventory_location_projection(OLD.producto_id, OLD.deposito_id);
    END IF;

    PERFORM dimension_tech.fn_assert_inventory_location_projection(NEW.producto_id, NEW.deposito_id);
    RETURN NULL;
END;
$function$;

DROP TRIGGER IF EXISTS ct_inventario_global_ubicacion_saldos_conciliados
    ON dimension_tech.inventario_existencias;

CREATE CONSTRAINT TRIGGER ct_inventario_global_ubicacion_saldos_conciliados
AFTER INSERT OR UPDATE OR DELETE ON dimension_tech.inventario_existencias
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_saldos_globales_inventario();

-- ---------------------------------------------------------------------------
-- 5. Identidad de las ubicaciones. Zona, depósito y QR no se mutan: para cambiar
--    de zona se crea otra ubicación y se registra el movimiento físico.
--    La reasignación de SKU exige saldo cero, ausencia de referencias y
--    un registro previo en el historial.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_identidad_ubicacion_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
    IF NEW.zona IS DISTINCT FROM OLD.zona THEN
        RAISE EXCEPTION 'La zona de una ubicación es inmutable; crear otra ubicación y registrar el movimiento'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.deposito_id IS DISTINCT FROM OLD.deposito_id
       OR NEW.qr_token IS DISTINCT FROM OLD.qr_token THEN
        RAISE EXCEPTION 'El depósito y el QR de una ubicación son identificadores estables'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.producto_id IS DISTINCT FROM OLD.producto_id THEN
        IF EXISTS (
            SELECT 1
              FROM dimension_tech.inventario_ubicacion_existencias
             WHERE ubicacion_id = OLD.id
               AND (cantidad_fisica <> 0 OR cantidad_reservada <> 0
                    OR cantidad_bloqueada <> 0 OR cantidad_disponible <> 0)
        ) OR EXISTS (
            SELECT 1 FROM dimension_tech.inventario_reservas
             WHERE ubicacion_id = OLD.id
        ) OR EXISTS (
            SELECT 1 FROM dimension_tech.inventario_movimientos
             WHERE ubicacion_id = OLD.id
        ) OR EXISTS (
            SELECT 1 FROM dimension_tech.inventario_custodias
             WHERE ubicacion_origen_id = OLD.id
        ) OR EXISTS (
            SELECT 1 FROM dimension_tech.inventario_devoluciones
             WHERE ubicacion_cuarentena_id = OLD.id
        ) THEN
            RAISE EXCEPTION 'No se puede reasignar el SKU de una ubicación con saldo o referencias; registrar una nueva ubicación'
                USING ERRCODE = '23514';
        END IF;

        IF NOT EXISTS (
            SELECT 1
              FROM dimension_tech.inventario_ubicaciones_historial h
             WHERE h.ubicacion_id = OLD.id
               AND h.producto_anterior_id IS NOT DISTINCT FROM OLD.producto_id
               AND h.producto_nuevo_id = NEW.producto_id
        ) THEN
            RAISE EXCEPTION 'La reasignación de SKU requiere un registro previo en inventario_ubicaciones_historial'
                USING ERRCODE = '23514';
        END IF;
    END IF;

    IF NEW.estado = 'INACTIVA' AND OLD.estado IS DISTINCT FROM NEW.estado THEN
        IF EXISTS (
            SELECT 1
              FROM dimension_tech.inventario_ubicacion_existencias
             WHERE ubicacion_id = OLD.id
               AND (cantidad_fisica <> 0 OR cantidad_reservada <> 0
                    OR cantidad_bloqueada <> 0 OR cantidad_disponible <> 0)
        ) OR EXISTS (
            SELECT 1 FROM dimension_tech.inventario_reservas
             WHERE ubicacion_id = OLD.id AND lower(estado) = 'activa'
        ) OR EXISTS (
            SELECT 1 FROM dimension_tech.inventario_custodias
             WHERE ubicacion_origen_id = OLD.id AND cantidad_pendiente > 0
        ) OR EXISTS (
            SELECT 1 FROM dimension_tech.inventario_devoluciones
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

DROP TRIGGER IF EXISTS trg_inventario_ubicacion_identidad_integridad_0068
    ON dimension_tech.inventario_ubicaciones;

CREATE TRIGGER trg_inventario_ubicacion_identidad_integridad_0068
BEFORE UPDATE OF zona, estado, producto_id, deposito_id, qr_token
ON dimension_tech.inventario_ubicaciones
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_identidad_ubicacion_inventario();

-- ---------------------------------------------------------------------------
-- 6. Los historiales de requerimientos y ubicaciones son append-only.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_integridad()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
    RAISE EXCEPTION 'El historial es append-only; registrar un nuevo evento compensatorio'
        USING ERRCODE = '55000';
END;
$function$;

DROP TRIGGER IF EXISTS trg_orden_repuestos_historial_append_only_integridad_0068
    ON dimension_tech.orden_repuestos_historial;
CREATE TRIGGER trg_orden_repuestos_historial_append_only_integridad_0068
BEFORE UPDATE OR DELETE ON dimension_tech.orden_repuestos_historial
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_integridad();

DROP TRIGGER IF EXISTS trg_orden_repuestos_historial_truncate_integridad_0068
    ON dimension_tech.orden_repuestos_historial;
CREATE TRIGGER trg_orden_repuestos_historial_truncate_integridad_0068
BEFORE TRUNCATE ON dimension_tech.orden_repuestos_historial
FOR EACH STATEMENT
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_integridad();

DROP TRIGGER IF EXISTS trg_inventario_ubicaciones_historial_append_only_integridad_0068
    ON dimension_tech.inventario_ubicaciones_historial;
CREATE TRIGGER trg_inventario_ubicaciones_historial_append_only_integridad_0068
BEFORE UPDATE OR DELETE ON dimension_tech.inventario_ubicaciones_historial
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_integridad();

DROP TRIGGER IF EXISTS trg_inventario_ubicaciones_historial_truncate_integridad_0068
    ON dimension_tech.inventario_ubicaciones_historial;
CREATE TRIGGER trg_inventario_ubicaciones_historial_truncate_integridad_0068
BEFORE TRUNCATE ON dimension_tech.inventario_ubicaciones_historial
FOR EACH STATEMENT
EXECUTE FUNCTION dimension_tech.fn_rechazar_mutacion_historial_integridad();

-- ---------------------------------------------------------------------------
-- 7. La identidad de una custodia no puede redirigirse después del retiro.
--    El movimiento debe corresponder a la misma custodia, orden, intervención,
--    producto y depósito; el movimiento de cuarentena debe apuntar a su
--    devolución de taller exacta.
-- ---------------------------------------------------------------------------
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_origen_custodia_taller()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_reservation RECORD;
    v_location RECORD;
BEGIN
    IF TG_OP = 'UPDATE' AND (
        NEW.reserva_id IS DISTINCT FROM OLD.reserva_id
        OR NEW.orden_id IS DISTINCT FROM OLD.orden_id
        OR NEW.intervencion_id IS DISTINCT FROM OLD.intervencion_id
        OR NEW.producto_id IS DISTINCT FROM OLD.producto_id
        OR NEW.deposito_id IS DISTINCT FROM OLD.deposito_id
        OR NEW.ubicacion_origen_id IS DISTINCT FROM OLD.ubicacion_origen_id
        OR NEW.cantidad_retirada IS DISTINCT FROM OLD.cantidad_retirada
    ) THEN
        RAISE EXCEPTION 'La identidad y cantidad original de una custodia son inmutables'
            USING ERRCODE = '23514';
    END IF;

    SELECT producto_id, deposito_id, orden_id, intervencion_id, ubicacion_id
      INTO v_reservation
      FROM dimension_tech.inventario_reservas
     WHERE id = NEW.reserva_id
     FOR KEY SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'La reserva de origen de la custodia no existe'
            USING ERRCODE = '23503';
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
        RAISE EXCEPTION 'La custodia debe corresponder a la reserva, intervención y ubicación de almacenamiento originales'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_inventario_custodia_origen_valido
    ON dimension_tech.inventario_custodias;
CREATE TRIGGER trg_inventario_custodia_origen_valido
BEFORE INSERT OR UPDATE OF reserva_id, orden_id, intervencion_id, producto_id,
                           deposito_id, ubicacion_origen_id, cantidad_retirada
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

    SELECT orden_id, intervencion_id, producto_id, deposito_id,
           ubicacion_origen_id, cantidad_retirada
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
        RAISE EXCEPTION 'El movimiento no corresponde a la misma orden, intervención, producto y depósito de la custodia'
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

    IF NOT FOUND
       OR v_expected_zone IS NULL
       OR v_location.zona IS DISTINCT FROM v_expected_zone
       OR v_location.producto_id IS DISTINCT FROM NEW.producto_id
       OR v_location.deposito_id IS DISTINCT FROM NEW.deposito_id
       OR v_location.estado IS DISTINCT FROM 'ACTIVA' THEN
        RAISE EXCEPTION 'El movimiento de custodia debe apuntar a una ubicación activa de la zona, producto y depósito correctos'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.tipo_movimiento IN ('retiro_taller', 'consumo_custodia', 'devolucion_taller')
       AND NEW.ubicacion_id IS DISTINCT FROM v_custody.ubicacion_origen_id THEN
        RAISE EXCEPTION 'El movimiento debe conservar el compartimiento original de almacenamiento'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.tipo_movimiento = 'retiro_taller'
       AND NEW.cantidad IS DISTINCT FROM v_custody.cantidad_retirada THEN
        RAISE EXCEPTION 'El movimiento de retiro debe coincidir con la cantidad retirada de la custodia'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.tipo_movimiento = 'cuarentena_taller' THEN
        SELECT tipo_devolucion, producto_id, deposito_cuarentena_id,
               ubicacion_cuarentena_id, cantidad
          INTO v_return
          FROM dimension_tech.inventario_devoluciones
         WHERE id = NEW.inventario_devolucion_id
         FOR KEY SHARE;

        IF NOT FOUND
           OR v_return.tipo_devolucion IS DISTINCT FROM 'taller'
           OR v_return.producto_id IS DISTINCT FROM NEW.producto_id
           OR v_return.deposito_cuarentena_id IS DISTINCT FROM NEW.deposito_id
           OR v_return.ubicacion_cuarentena_id IS DISTINCT FROM NEW.ubicacion_id
           OR v_return.cantidad IS DISTINCT FROM NEW.cantidad THEN
            RAISE EXCEPTION 'El movimiento de cuarentena debe corresponder a la devolución de taller, ubicación y cantidad exactas'
                USING ERRCODE = '23514';
        END IF;
    ELSIF NEW.inventario_devolucion_id IS NOT NULL THEN
        RAISE EXCEPTION 'Solo el movimiento de cuarentena de taller puede vincular una devolución de taller'
            USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$function$;

COMMIT;
