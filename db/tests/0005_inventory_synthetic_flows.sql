-- DIMENSION TECH — pruebas de integridad de inventario con datos sintéticos
-- Ejecutar solo en la base desechable de CI. Todo se revierte al finalizar.
-- Estas pruebas verifican constraints/índices y consistencia de saldos;
-- NO sustituyen pruebas de los servicios transaccionales del backend.

BEGIN;

DO $$
DECLARE
  v_org UUID := '10000000-0000-4000-8000-000000000001';
  v_branch UUID := '10000000-0000-4000-8000-000000000002';
  v_category UUID := '10000000-0000-4000-8000-000000000003';
  v_product UUID := '10000000-0000-4000-8000-000000000004';
  v_depot UUID := '10000000-0000-4000-8000-000000000005';
  v_stock UUID := '10000000-0000-4000-8000-000000000006';
  v_movement UUID := '10000000-0000-4000-8000-000000000007';
  v_duplicate_rejected BOOLEAN := FALSE;
  v_negative_rejected BOOLEAN := FALSE;
  v_stock_row RECORD;
BEGIN
  -- Fixtures mínimos con referencias reales, totalmente sintéticos.
  INSERT INTO dimension_tech.organizaciones (
    id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en
  ) VALUES (
    v_org, 'Organización CI Dimensión Tech', 'empresa', 'AR', 'activa', now(), now()
  );

  INSERT INTO dimension_tech.sucursales (
    id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
    estado, creada_en, actualizada_en
  ) VALUES (
    v_branch, v_org, 'CI-01', 'Sucursal de prueba CI', 'principal',
    'AR', 'America/Argentina/Buenos_Aires', 'activa', now(), now()
  );

  INSERT INTO dimension_tech.categorias_productos (
    id, codigo, nombre, orden_visual, activa, creado_en
  ) VALUES (
    v_category, 'CI-REP', 'Repuestos sintéticos CI', 1, TRUE, now()
  );

  INSERT INTO dimension_tech.productos (
    id, sku, nombre, categoria_id, tipo_producto, unidad_medida,
    controla_stock, permite_stock_negativo, requiere_numero_serie,
    stock_minimo, estado, creado_en, actualizado_en
  ) VALUES (
    v_product, 'CI-MOD-001', 'Módulo sintético de prueba', v_category,
    'repuesto', 'unidad', TRUE, FALSE, FALSE, 0, 'activo', now(), now()
  );

  INSERT INTO dimension_tech.depositos (
    id, sucursal_id, codigo, nombre, tipo, permite_venta, activo
  ) VALUES (
    v_depot, v_branch, 'CI-DEP', 'Depósito de prueba CI', 'principal', TRUE, TRUE
  );

  INSERT INTO dimension_tech.inventario_existencias (
    id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
    cantidad_bloqueada, cantidad_disponible, actualizado_en, version
  ) VALUES (
    v_stock, v_product, v_depot, 5, 2, 0, 3, now(), 1
  );

  -- El ledger acepta un movimiento confirmado con clave idempotente.
  INSERT INTO dimension_tech.inventario_movimientos (
    id, producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
    motivo_ajuste, referencia, confirmado_en, idempotencia
  ) VALUES (
    v_movement, v_product, v_depot, 'ajuste', 5, 'entrada',
    'Apertura sintética CI', 'Fixture sintético CI', now(), 'ci-inventario-idempotencia-001'
  );

  -- La misma clave no puede confirmar un segundo movimiento.
  BEGIN
    INSERT INTO dimension_tech.inventario_movimientos (
      producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
      motivo_ajuste, referencia, confirmado_en, idempotencia
    ) VALUES (
      v_product, v_depot, 'ajuste', 1, 'entrada',
      'Apertura duplicada CI', 'Reintento duplicado CI', now(), 'ci-inventario-idempotencia-001'
    );
  EXCEPTION WHEN unique_violation THEN
    v_duplicate_rejected := TRUE;
  END;

  IF NOT v_duplicate_rejected THEN
    RAISE EXCEPTION 'La clave idempotente duplicada fue aceptada';
  END IF;

  -- Dos movimientos sin clave idempotente son válidos (índice parcial).
  INSERT INTO dimension_tech.inventario_movimientos (
    producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
    motivo_ajuste, referencia, confirmado_en, idempotencia
  ) VALUES
    (v_product, v_depot, 'ajuste', 1, 'entrada', 'Ajuste sin clave CI A', 'Sin clave CI A', now(), NULL),
    (v_product, v_depot, 'ajuste', 1, 'entrada', 'Ajuste sin clave CI B', 'Sin clave CI B', now(), NULL);

  -- La restricción rechaza existencias negativas o saldos incoherentes.
  BEGIN
    INSERT INTO dimension_tech.inventario_existencias (
      producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
      cantidad_bloqueada, cantidad_disponible, actualizado_en, version
    ) VALUES (
      v_product, v_depot, -1, 0, 0, -1, now(), 1
    );
  EXCEPTION WHEN check_violation THEN
    v_negative_rejected := TRUE;
  END;

  IF NOT v_negative_rejected THEN
    RAISE EXCEPTION 'Se aceptó una existencia negativa';
  END IF;

  -- Verifica la aritmética de reservar, consumir parcialmente y liberar.
  -- Son actualizaciones directas para probar el CHECK; el backend deberá
  -- implementar estas operaciones como transacciones atómicas con bloqueo.
  UPDATE dimension_tech.inventario_existencias
     SET cantidad_fisica = 4,
         cantidad_reservada = 1,
         cantidad_disponible = 3,
         actualizado_en = now(),
         version = version + 1
   WHERE id = v_stock;

  SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada, cantidad_disponible
    INTO v_stock_row
    FROM dimension_tech.inventario_existencias
   WHERE id = v_stock;

  IF v_stock_row.cantidad_fisica <> 4 OR v_stock_row.cantidad_reservada <> 1
     OR v_stock_row.cantidad_disponible <> 3 THEN
    RAISE EXCEPTION 'Saldo incorrecto luego del consumo parcial de reserva';
  END IF;

  UPDATE dimension_tech.inventario_existencias
     SET cantidad_reservada = 0,
         cantidad_disponible = 4,
         actualizado_en = now(),
         version = version + 1
   WHERE id = '10000000-0000-4000-8000-000000000006';

  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.inventario_existencias
     WHERE id = '10000000-0000-4000-8000-000000000006'
       AND cantidad_fisica = 4
       AND cantidad_reservada = 0
       AND cantidad_disponible = 4
  ) THEN
    RAISE EXCEPTION 'Saldo incorrecto luego de liberar la reserva restante';
  END IF;

  -- La clave duplicada no generó una segunda fila.
  IF (
    SELECT count(*) FROM dimension_tech.inventario_movimientos
     WHERE idempotencia = 'ci-inventario-idempotencia-001'
  ) <> 1 THEN
    RAISE EXCEPTION 'El reintento duplicado dejó más de un movimiento';
  END IF;
END $$;

ROLLBACK;
