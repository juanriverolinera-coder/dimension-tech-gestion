-- DIMENSION TECH — integridad del ciclo de reservas y movimientos de inventario
-- PostgreSQL 16. No contiene datos reales. Requiere 0001–0019; se ejecuta como migración 0020.
BEGIN;

-- Permite asociar el consumo parcial con la reserva concreta que lo originó.
ALTER TABLE dimension_tech.inventario_movimientos
  ADD COLUMN reserva_id UUID;

ALTER TABLE dimension_tech.inventario_movimientos
  ADD CONSTRAINT fk_inventario_movimientos_reserva_id
  FOREIGN KEY (reserva_id)
  REFERENCES dimension_tech.inventario_reservas (id)
  ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech.inventario_movimientos
  ADD CONSTRAINT ck_movimiento_inventario_reserva_tipo
  CHECK (
    reserva_id IS NULL
    OR tipo_movimiento IN ('consumo_reparacion', 'venta')
  );

-- Alinea tipo, sentido y origen con el diccionario. Los ajustes manuales
-- conservan motivo; transferencias y compensaciones conservan el movimiento relacionado.
ALTER TABLE dimension_tech.inventario_movimientos
  ADD CONSTRAINT ck_movimiento_inventario_tipo_sentido_origen
  CHECK (
    (
      tipo_movimiento = 'recepcion_compra'
      AND sentido = 'entrada'
      AND compra_recepcion_detalle_id IS NOT NULL
      AND num_nonnulls(orden_id, venta_detalle_id, inventario_devolucion_id) = 0
    )
    OR (
      tipo_movimiento = 'venta'
      AND sentido = 'salida'
      AND venta_detalle_id IS NOT NULL
      AND num_nonnulls(orden_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
    )
    OR (
      tipo_movimiento = 'consumo_reparacion'
      AND sentido = 'salida'
      AND orden_id IS NOT NULL
      AND num_nonnulls(venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
    )
    OR (
      tipo_movimiento = 'devolucion_cliente'
      AND sentido = 'entrada'
      AND inventario_devolucion_id IS NOT NULL
      AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id) = 0
    )
    OR (
      tipo_movimiento = 'devolucion_proveedor'
      AND sentido = 'salida'
      AND inventario_devolucion_id IS NOT NULL
      AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id) = 0
    )
    OR (
      tipo_movimiento = 'transferencia_entrada'
      AND sentido = 'entrada'
      AND movimiento_relacionado_id IS NOT NULL
      AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
    )
    OR (
      tipo_movimiento = 'transferencia_salida'
      AND sentido = 'salida'
      AND movimiento_relacionado_id IS NOT NULL
      AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
    )
    OR (
      tipo_movimiento = 'apertura'
      AND sentido = 'entrada'
      AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
      AND NULLIF(btrim(motivo_ajuste), '') IS NOT NULL
    )
    OR (
      tipo_movimiento = 'ajuste'
      AND sentido IN ('entrada', 'salida')
      AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
      AND NULLIF(btrim(motivo_ajuste), '') IS NOT NULL
    )
    OR (
      tipo_movimiento = 'baja'
      AND sentido = 'salida'
      AND num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) = 0
      AND NULLIF(btrim(motivo_ajuste), '') IS NOT NULL
    )
  );

ALTER TABLE dimension_tech.inventario_reservas
  ADD CONSTRAINT ck_reserva_inventario_estado
  CHECK (estado IN ('activa', 'consumida', 'liberada', 'vencida'));

ALTER TABLE dimension_tech.inventario_reservas
  ADD CONSTRAINT ck_reserva_inventario_liberacion
  CHECK (
    (
      estado = 'liberada'
      AND liberada_en IS NOT NULL
      AND NULLIF(btrim(motivo_liberacion), '') IS NOT NULL
    )
    OR (
      estado <> 'liberada'
      AND liberada_en IS NULL
      AND motivo_liberacion IS NULL
    )
  );

ALTER TABLE dimension_tech.inventario_devoluciones
  ADD CONSTRAINT ck_inventario_devoluciones_tipo_origen
  CHECK (
    (
      tipo_devolucion = 'cliente'
      AND venta_detalle_id IS NOT NULL
      AND recepcion_compra_detalle_id IS NULL
    )
    OR (
      tipo_devolucion = 'proveedor'
      AND venta_detalle_id IS NULL
      AND recepcion_compra_detalle_id IS NOT NULL
    )
  );

ALTER TABLE dimension_tech.inventario_devoluciones
  ADD CONSTRAINT ck_inventario_devoluciones_cantidad
  CHECK (cantidad > 0);

ALTER TABLE dimension_tech.inventario_devoluciones
  ADD CONSTRAINT ck_inventario_devoluciones_estado
  CHECK (estado IN ('recibida', 'cuarentena', 'evaluacion', 'aprobada', 'rechazada', 'resuelta'));

ALTER TABLE dimension_tech.inventario_devoluciones
  ADD CONSTRAINT ck_inventario_devoluciones_resolucion
  CHECK (resolucion IS NULL OR resolucion IN ('reemplazo', 'credito', 'reintegro', 'reparacion', 'rechazo'));

ALTER TABLE dimension_tech.productos
  ADD CONSTRAINT ck_productos_stock_minimo_objetivo
  CHECK (
    stock_minimo >= 0
    AND (stock_objetivo IS NULL OR stock_objetivo >= stock_minimo)
  );

ALTER TABLE dimension_tech.productos
  ADD CONSTRAINT ck_productos_importes_no_negativos
  CHECK (
    (costo_referencia_actual IS NULL OR costo_referencia_actual >= 0)
    AND (precio_venta_actual IS NULL OR precio_venta_actual >= 0)
  );

ALTER TABLE dimension_tech.productos_compatibilidades
  ADD CONSTRAINT ck_productos_compatibilidad_validacion
  CHECK (
    NOT validado
    OR (validado_por IS NOT NULL AND validado_en IS NOT NULL)
  );

-- Un movimiento confirmado es inmutable. Toda corrección se registra con
-- un nuevo movimiento compensatorio, nunca editando o borrando el original.
CREATE OR REPLACE FUNCTION dimension_tech.fn_rechazar_cambio_movimiento_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
  RAISE EXCEPTION
    'inventario_movimientos es append-only; registre un movimiento compensatorio'
    USING ERRCODE = '55000';
  RETURN NULL;
END;
$function$;

CREATE TRIGGER trg_inventario_movimientos_append_only
BEFORE UPDATE OR DELETE ON dimension_tech.inventario_movimientos
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_rechazar_cambio_movimiento_inventario();

CREATE TRIGGER trg_inventario_movimientos_no_truncate
BEFORE TRUNCATE ON dimension_tech.inventario_movimientos
FOR EACH STATEMENT
EXECUTE FUNCTION dimension_tech.fn_rechazar_cambio_movimiento_inventario();

-- El vínculo de consumo bloquea la reserva y serializa consumos concurrentes.
-- Una reserva puede consumirse parcialmente; la cantidad original permanece
-- y el remanente se calcula restando sus movimientos de consumo vinculados.
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_movimiento_reserva()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
  v_reserva RECORD;
  v_venta_detalle_id UUID;
  v_cantidad_consumida NUMERIC(18,4);
BEGIN
  IF NEW.reserva_id IS NULL THEN
    RETURN NEW;
  END IF;

  SELECT id, producto_id, deposito_id, cantidad, orden_id, venta_id, estado
    INTO v_reserva
    FROM dimension_tech.inventario_reservas
   WHERE id = NEW.reserva_id
   FOR UPDATE;

  IF NOT FOUND THEN
    RAISE EXCEPTION 'La reserva % no existe', NEW.reserva_id
      USING ERRCODE = '23503';
  END IF;

  -- Deja que el índice UNIQUE produzca la respuesta idempotente incluso
  -- cuando el primer intento ya consumió todo el saldo de la reserva.
  IF NEW.idempotencia IS NOT NULL AND EXISTS (
    SELECT 1
      FROM dimension_tech.inventario_movimientos
     WHERE idempotencia = NEW.idempotencia
  ) THEN
    RETURN NEW;
  END IF;

  IF v_reserva.estado <> 'activa' THEN
    RAISE EXCEPTION 'No se puede consumir una reserva que no está activa'
      USING ERRCODE = '23514';
  END IF;

  IF v_reserva.producto_id <> NEW.producto_id
     OR v_reserva.deposito_id <> NEW.deposito_id THEN
    RAISE EXCEPTION 'El producto o depósito no coincide con la reserva'
      USING ERRCODE = '23514';
  END IF;

  IF NEW.tipo_movimiento = 'consumo_reparacion' THEN
    IF v_reserva.orden_id IS DISTINCT FROM NEW.orden_id
       OR v_reserva.venta_id IS NOT NULL THEN
      RAISE EXCEPTION 'La orden no coincide con la reserva'
        USING ERRCODE = '23514';
    END IF;
  ELSIF NEW.tipo_movimiento = 'venta' THEN
    SELECT venta_id
      INTO v_venta_detalle_id
      FROM dimension_tech.ventas_detalles
     WHERE id = NEW.venta_detalle_id;

    IF v_reserva.venta_id IS DISTINCT FROM v_venta_detalle_id
       OR v_reserva.orden_id IS NOT NULL THEN
      RAISE EXCEPTION 'La venta no coincide con la reserva'
        USING ERRCODE = '23514';
    END IF;
  ELSE
    RAISE EXCEPTION 'Tipo de movimiento incompatible con una reserva'
      USING ERRCODE = '23514';
  END IF;

  SELECT COALESCE(sum(cantidad), 0)
    INTO v_cantidad_consumida
    FROM dimension_tech.inventario_movimientos
   WHERE reserva_id = NEW.reserva_id
     AND tipo_movimiento IN ('consumo_reparacion', 'venta');

  IF v_cantidad_consumida + NEW.cantidad > v_reserva.cantidad THEN
    RAISE EXCEPTION
      'El consumo acumulado supera la cantidad reservada (% + % > %)',
      v_cantidad_consumida, NEW.cantidad, v_reserva.cantidad
      USING ERRCODE = '23514';
  END IF;

  RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_inventario_movimientos_validar_reserva
BEFORE INSERT ON dimension_tech.inventario_movimientos
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_movimiento_reserva();

COMMIT;
