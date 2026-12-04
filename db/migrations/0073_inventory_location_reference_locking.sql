-- Serializa la inactivación de ubicaciones con toda operación que las referencia.
-- La fila de ubicación se bloquea antes de validar o modificar el vínculo físico.
BEGIN;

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
     WHERE id = NEW.ubicacion_id
     FOR UPDATE;

    IF NOT FOUND OR v_product_id <> NEW.producto_id
       OR v_warehouse_id <> NEW.deposito_id
       OR v_zone <> 'ALMACENAMIENTO' OR v_state <> 'ACTIVA' THEN
        RAISE EXCEPTION 'Una reserva solo puede vincularse a una ubicación activa de almacenamiento del mismo producto y depósito'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$function$;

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
     FOR UPDATE;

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

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_zona_movimiento_custodia()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_zone VARCHAR(20);
    v_product_id UUID;
    v_warehouse_id UUID;
    v_state VARCHAR(16);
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

    SELECT zona, producto_id, deposito_id, estado
      INTO v_zone, v_product_id, v_warehouse_id, v_state
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = NEW.ubicacion_id
     FOR UPDATE;

    IF v_expected_zone IS NULL
       OR v_zone IS DISTINCT FROM v_expected_zone
       OR v_product_id IS DISTINCT FROM NEW.producto_id
       OR v_warehouse_id IS DISTINCT FROM NEW.deposito_id
       OR v_state IS DISTINCT FROM 'ACTIVA' THEN
        RAISE EXCEPTION 'El movimiento de custodia debe apuntar a la zona, producto y depósito correctos'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$function$;

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_ubicacion_devolucion_cuarentena()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_location RECORD;
BEGIN
    IF NEW.ubicacion_cuarentena_id IS NULL THEN
        RETURN NEW;
    END IF;

    SELECT producto_id, deposito_id, zona, estado
      INTO v_location
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = NEW.ubicacion_cuarentena_id
     FOR UPDATE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'La ubicación de cuarentena de la devolución no existe'
            USING ERRCODE = '23503';
    END IF;

    IF v_location.producto_id IS DISTINCT FROM NEW.producto_id
       OR v_location.deposito_id IS DISTINCT FROM NEW.deposito_cuarentena_id
       OR v_location.zona IS DISTINCT FROM 'CUARENTENA'
       OR v_location.estado IS DISTINCT FROM 'ACTIVA' THEN
        RAISE EXCEPTION 'La devolución debe conservar una ubicación activa de cuarentena del mismo producto y depósito'
            USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_inventario_devolucion_ubicacion_cuarentena_valida
    ON dimension_tech.inventario_devoluciones;
CREATE TRIGGER trg_inventario_devolucion_ubicacion_cuarentena_valida
BEFORE INSERT OR UPDATE OF ubicacion_cuarentena_id, deposito_cuarentena_id, producto_id
ON dimension_tech.inventario_devoluciones
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_ubicacion_devolucion_cuarentena();

COMMIT;
