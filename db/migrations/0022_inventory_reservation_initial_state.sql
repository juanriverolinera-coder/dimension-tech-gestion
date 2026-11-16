-- Dimensión Tech — las reservas deben iniciar activas y conservar sus estados terminales.
-- Requiere 0001–0021. No define la política comercial de vencimiento.
BEGIN;

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_transicion_reserva_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
  v_cantidad_consumida NUMERIC(18,4);
BEGIN
  IF TG_OP = 'INSERT' THEN
    IF NEW.estado <> 'activa' THEN
      RAISE EXCEPTION 'Una reserva nueva debe comenzar en estado activa'
        USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
  END IF;

  IF OLD.estado IN ('consumida', 'liberada')
     AND NEW.estado IS DISTINCT FROM OLD.estado THEN
    RAISE EXCEPTION 'No se puede reabrir una reserva consumida o liberada'
      USING ERRCODE = '23514';
  END IF;

  IF NEW.estado = 'consumida'
     AND OLD.estado IS DISTINCT FROM NEW.estado THEN
    SELECT COALESCE(sum(cantidad), 0)
      INTO v_cantidad_consumida
      FROM dimension_tech.inventario_movimientos
     WHERE reserva_id = NEW.id
       AND tipo_movimiento IN ('consumo_reparacion', 'venta');

    IF v_cantidad_consumida <> NEW.cantidad THEN
      RAISE EXCEPTION
        'La reserva no puede marcarse consumida: ledger % distinto de cantidad reservada %',
        v_cantidad_consumida, NEW.cantidad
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
