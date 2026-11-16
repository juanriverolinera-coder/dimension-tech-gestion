-- Dimensión Tech — cierre de integridad de estados de reserva.
-- Requiere 0001–0017. No define la política comercial de vencimiento.
BEGIN;

-- Todo consumo de reparación debe identificar la reserva que lo respalda.
ALTER TABLE dimension_tech.inventario_movimientos
  ADD CONSTRAINT ck_consumo_reparacion_requiere_reserva
  CHECK (
    tipo_movimiento <> 'consumo_reparacion'
    OR reserva_id IS NOT NULL
  );

-- Una reserva solo puede marcarse consumida cuando el ledger registra
-- exactamente la cantidad originalmente reservada. Los estados consumida
-- y liberada son terminales; no se permite reabrirlos.
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_transicion_reserva_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
  v_cantidad_consumida NUMERIC(18,4);
BEGIN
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

CREATE TRIGGER trg_inventario_reservas_validar_transicion
BEFORE UPDATE OF estado ON dimension_tech.inventario_reservas
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_transicion_reserva_inventario();

COMMIT;
