-- DIMENSION TECH — ciclo SQL de reservas e inventario (migración 0020)
-- Fixtures sintéticos. Todo el escenario se ejecuta dentro de BEGIN/ROLLBACK.
-- Simula el efecto de las operaciones sobre la proyección; no sustituye
-- pruebas de concurrencia del servicio backend.

BEGIN;

DO $inventory_lifecycle$
DECLARE
  v_org UUID := '20000000-0000-4000-8000-000000000001';
  v_branch UUID := '20000000-0000-4000-8000-000000000002';
  v_person_user UUID := '20000000-0000-4000-8000-000000000003';
  v_user UUID := '20000000-0000-4000-8000-000000000004';
  v_person_client UUID := '20000000-0000-4000-8000-000000000005';
  v_client UUID := '20000000-0000-4000-8000-000000000006';
  v_device_type UUID := '20000000-0000-4000-8000-000000000007';
  v_brand UUID := '20000000-0000-4000-8000-000000000008';
  v_model UUID := '20000000-0000-4000-8000-000000000009';
  v_device UUID := '20000000-0000-4000-8000-000000000010';
  v_order_state UUID := '20000000-0000-4000-8000-000000000011';
  v_order UUID := '20000000-0000-4000-8000-000000000012';
  v_category UUID := '20000000-0000-4000-8000-000000000013';
  v_product UUID := '20000000-0000-4000-8000-000000000014';
  v_depot UUID := '20000000-0000-4000-8000-000000000015';
  v_stock UUID := '20000000-0000-4000-8000-000000000016';
  v_reservation UUID := '20000000-0000-4000-8000-000000000017';
  v_movement UUID := '20000000-0000-4000-8000-000000000018';
  v_duplicate_reservation_rejected BOOLEAN := FALSE;
  v_duplicate_movement_rejected BOOLEAN := FALSE;
  v_overreserve_rejected BOOLEAN := FALSE;
  v_overconsume_rejected BOOLEAN := FALSE;
  v_negative_stock_rejected BOOLEAN := FALSE;
  v_negative_physical_rejected BOOLEAN := FALSE;
  v_projection_mismatch_rejected BOOLEAN := FALSE;
  v_negative_reserved_rejected BOOLEAN := FALSE;
  v_negative_blocked_rejected BOOLEAN := FALSE;
  v_release_consumption_rejected BOOLEAN := FALSE;
  v_wrong_sense_rejected BOOLEAN := FALSE;
  v_bad_reservation_state_rejected BOOLEAN := FALSE;
  v_bad_release_rejected BOOLEAN := FALSE;
  v_bad_return_origin_rejected BOOLEAN := FALSE;
  v_return_client_fk_rejected BOOLEAN := FALSE;
  v_return_supplier_fk_rejected BOOLEAN := FALSE;
  v_return_fk_count INTEGER;
  v_bad_product_stock_rejected BOOLEAN := FALSE;
  v_bad_product_price_rejected BOOLEAN := FALSE;
  v_bad_compatibility_rejected BOOLEAN := FALSE;
  v_update_rejected BOOLEAN := FALSE;
  v_delete_rejected BOOLEAN := FALSE;
  v_availability_mismatch_rejected BOOLEAN := FALSE;
  v_truncate_rejected BOOLEAN := FALSE;
  v_ledger_count INTEGER;
  v_terminal_duplicate_movement_rejected BOOLEAN := FALSE;
  v_missing_reservation_rejected BOOLEAN := FALSE;
  v_premature_consumed_rejected BOOLEAN := FALSE;
  v_released_reservation_reopen_rejected BOOLEAN := FALSE;
  v_consumed_reservation_reopen_rejected BOOLEAN := FALSE;
  v_insert_consumed_rejected BOOLEAN := FALSE;
  v_insert_released_rejected BOOLEAN := FALSE;
  v_insert_expired_rejected BOOLEAN := FALSE;
  v_full_reservation UUID := '20000000-0000-4000-8000-000000000020';
  v_full_movement UUID := '20000000-0000-4000-8000-000000000021';
  v_remaining NUMERIC(18,4);
  v_stock_row RECORD;
BEGIN
  -- Organización, sucursal y usuario técnico de prueba.
  INSERT INTO dimension_tech.organizaciones (
    id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en
  ) VALUES (
    v_org, 'Organización sintética CI', 'empresa', 'AR', 'activa', now(), now()
  );

  INSERT INTO dimension_tech.sucursales (
    id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
    estado, creada_en, actualizada_en
  ) VALUES (
    v_branch, v_org, 'CI-INV', 'Sucursal sintética CI', 'principal',
    'AR', 'America/Argentina/Buenos_Aires', 'activa', now(), now()
  );

  INSERT INTO dimension_tech.personas (
    id, nombres, apellidos, tipo_documento, numero_documento,
    pais_documento, estado, creado_en, actualizado_en
  ) VALUES (
    v_person_user, 'Usuario', 'Sintético CI', 'DNI', 'CI-USER-001',
    'AR', 'activo', now(), now()
  );

  INSERT INTO dimension_tech.usuarios (
    id, persona_id, email_login, hash_credencial, estado,
    mfa_obligatorio, credencial_actualizada_en, creado_en
  ) VALUES (
    v_user, v_person_user, 'ci-inventario-user@example.invalid',
    'HASH-SINTETICO-NO-ES-UNA-CREDENCIAL', 'activo',
    FALSE, now(), now()
  );

  INSERT INTO dimension_tech.personas (
    id, nombres, apellidos, tipo_documento, numero_documento,
    pais_documento, estado, creado_en, actualizado_en
  ) VALUES (
    v_person_client, 'Cliente', 'Sintético CI', 'DNI', 'CI-CLIENT-001',
    'AR', 'activo', now(), now()
  );

  INSERT INTO dimension_tech.clientes (
    id, persona_id, codigo_cliente, origen_alta, categoria,
    limite_credito, moneda_credito, plazo_credito_dias,
    requiere_aprobacion_credito, estado, creado_en, actualizado_en
  ) VALUES (
    v_client, v_person_client, 'CI-CLIENT-001', 'manual', 'particular',
    0, 'ARS', 0, FALSE, 'activo', now(), now()
  );

  INSERT INTO dimension_tech.tipos_equipo (
    id, codigo, nombre, requiere_imei, estado
  ) VALUES (
    v_device_type, 'CI-CEL', 'Teléfono sintético', FALSE, 'activo'
  );

  INSERT INTO dimension_tech.marcas (
    id, nombre, estado, creado_en
  ) VALUES (
    v_brand, 'Marca sintética CI', 'activa', now()
  );

  INSERT INTO dimension_tech.modelos (
    id, marca_id, nombre, estado, creado_en
  ) VALUES (
    v_model, v_brand, 'Modelo sintético CI', 'activo', now()
  );

  INSERT INTO dimension_tech.equipos (
    id, tipo_equipo_id, marca_id, modelo_id, creado_en, actualizado_en
  ) VALUES (
    v_device, v_device_type, v_brand, v_model, now(), now()
  );

  INSERT INTO dimension_tech.estados_orden (
    id, codigo, nombre, orden_visual, es_final, activo
  ) VALUES (
    v_order_state, 'CI-RECIBIDA', 'Recibida CI', 1, FALSE, TRUE
  );

  INSERT INTO dimension_tech.ordenes (
    id, numero_orden, secuencia_anual, anio, sucursal_id,
    cliente_id, equipo_id, estado_orden_id, prioridad, canal_ingreso,
    fecha_recepcion, creado_por, creado_en, actualizado_en
  ) VALUES (
    v_order, 'CI-2099-0001', 990001, 2099, v_branch,
    v_client, v_device, v_order_state, 'normal', 'mostrador',
    now(), v_user, now(), now()
  );

  INSERT INTO dimension_tech.categorias_productos (
    id, codigo, nombre, orden_visual, activa, creado_en
  ) VALUES (
    v_category, 'CI-INV', 'Repuestos sintéticos CI', 1, TRUE, now()
  );

  INSERT INTO dimension_tech.productos (
    id, sku, nombre, categoria_id, tipo_producto, unidad_medida,
    controla_stock, permite_stock_negativo, requiere_numero_serie,
    stock_minimo, stock_objetivo, estado, creado_en, actualizado_en
  ) VALUES (
    v_product, 'CI-MOD-001', 'Módulo sintético CI', v_category,
    'repuesto', 'unidad', TRUE, FALSE, FALSE, 1, 5, 'activo', now(), now()
  );

  INSERT INTO dimension_tech.depositos (
    id, sucursal_id, codigo, nombre, tipo, permite_venta, activo
  ) VALUES (
    v_depot, v_branch, 'CI-DEP', 'Depósito sintético CI', 'principal', TRUE, TRUE
  );

  INSERT INTO dimension_tech.inventario_existencias (
    id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
    cantidad_bloqueada, cantidad_disponible, actualizado_en, version
  ) VALUES (
    v_stock, v_product, v_depot, 5, 0, 0, 5, now(), 1
  );

  -- 1) Reservar tres unidades. La reserva no reduce la cantidad física.
  INSERT INTO dimension_tech.inventario_reservas (
    id, producto_id, deposito_id, cantidad, orden_id, estado,
    reservada_por, reservada_en, idempotencia
  ) VALUES (
    v_reservation, v_product, v_depot, 3, v_order, 'activa',
    v_user, now(), 'ci-reserva-001'
  );

  BEGIN
    INSERT INTO dimension_tech.inventario_reservas (
      producto_id, deposito_id, cantidad, orden_id, estado,
      reservada_por, reservada_en
    ) VALUES (
      v_product, v_depot, 1, v_order, 'consumida', v_user, now()
    );
  EXCEPTION WHEN check_violation THEN
    v_insert_consumed_rejected := TRUE;
  END;

  IF NOT v_insert_consumed_rejected THEN
    RAISE EXCEPTION 'Se permitió insertar una reserva directamente como consumida';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.inventario_reservas (
      producto_id, deposito_id, cantidad, orden_id, estado,
      reservada_por, reservada_en, liberada_en, motivo_liberacion
    ) VALUES (
      v_product, v_depot, 1, v_order, 'liberada', v_user, now(), now(),
      'No debe nacer liberada en CI'
    );
  EXCEPTION WHEN check_violation THEN
    v_insert_released_rejected := TRUE;
  END;

  IF NOT v_insert_released_rejected THEN
    RAISE EXCEPTION 'Se permitió insertar una reserva directamente como liberada';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.inventario_reservas (
      producto_id, deposito_id, cantidad, orden_id, estado,
      reservada_por, reservada_en
    ) VALUES (
      v_product, v_depot, 1, v_order, 'vencida', v_user, now()
    );
  EXCEPTION WHEN check_violation THEN
    v_insert_expired_rejected := TRUE;
  END;

  IF NOT v_insert_expired_rejected THEN
    RAISE EXCEPTION 'Se permitió insertar una reserva directamente como vencida';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.inventario_reservas (
      id, producto_id, deposito_id, cantidad, orden_id, estado,
      reservada_por, reservada_en, idempotencia
    ) VALUES (
      '20000000-0000-4000-8000-000000000019',
      v_product, v_depot, 3, v_order, 'activa',
      v_user, now(), 'ci-reserva-001'
    );
  EXCEPTION WHEN unique_violation THEN
    v_duplicate_reservation_rejected := TRUE;
  END;

  IF NOT v_duplicate_reservation_rejected THEN
    RAISE EXCEPTION 'La tabla real aceptó una clave de reserva duplicada';
  END IF;

  IF (
    SELECT count(*)
      FROM dimension_tech.inventario_reservas
     WHERE idempotencia = 'ci-reserva-001'
  ) <> 1
     OR NOT EXISTS (
       SELECT 1
         FROM dimension_tech.inventario_reservas
        WHERE id = v_reservation
          AND producto_id = v_product
          AND deposito_id = v_depot
          AND cantidad = 3
          AND estado = 'activa'
     ) THEN
    RAISE EXCEPTION 'El replay de reserva alteró o duplicó la reserva original';
  END IF;

  -- El consumo de reparación no puede quedar huérfano de su reserva concreta.
  BEGIN
    INSERT INTO dimension_tech.inventario_movimientos (
      producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
      orden_id, referencia, confirmado_por, confirmado_en, idempotencia
    ) VALUES (
      v_product, v_depot, 'consumo_reparacion', 1, 'salida',
      v_order, 'Consumo sin reserva CI', v_user, now(), 'ci-consumo-sin-reserva-001'
    );
  EXCEPTION WHEN check_violation THEN
    v_missing_reservation_rejected := TRUE;
  END;

  IF NOT v_missing_reservation_rejected THEN
    RAISE EXCEPTION 'Se aceptó un consumo de reparación sin reserva_id';
  END IF;

  UPDATE dimension_tech.inventario_existencias
     SET cantidad_reservada = 3,
         cantidad_disponible = 2,
         actualizado_en = now(),
         version = version + 1
   WHERE id = v_stock;

  SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada, cantidad_disponible
    INTO v_stock_row
    FROM dimension_tech.inventario_existencias
   WHERE id = v_stock;

  IF v_stock_row.cantidad_fisica <> 5
     OR v_stock_row.cantidad_reservada <> 3
     OR v_stock_row.cantidad_disponible <> 2
     OR v_stock_row.cantidad_disponible <>
        v_stock_row.cantidad_fisica - v_stock_row.cantidad_reservada - v_stock_row.cantidad_bloqueada THEN
    RAISE EXCEPTION 'La reserva alteró el físico o calculó mal la disponibilidad';
  END IF;

  -- La proyección impide reservar más de lo físicamente disponible.
  BEGIN
    UPDATE dimension_tech.inventario_existencias
       SET cantidad_reservada = 6,
           cantidad_disponible = -1
     WHERE id = v_stock;
  EXCEPTION WHEN check_violation THEN
    v_overreserve_rejected := TRUE;
  END;

  IF NOT v_overreserve_rejected THEN
    RAISE EXCEPTION 'Se permitió reservar más unidades que el stock físico';
  END IF;

  -- 2) Consumir parcialmente una unidad y conservar dos reservadas.
  INSERT INTO dimension_tech.inventario_movimientos (
    id, producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
    orden_id, reserva_id, referencia, confirmado_por, confirmado_en, idempotencia
  ) VALUES (
    v_movement, v_product, v_depot, 'consumo_reparacion', 1, 'salida',
    v_order, v_reservation, 'Consumo parcial sintético CI',
    v_user, now(), 'ci-consumo-001'
  );

  BEGIN
    INSERT INTO dimension_tech.inventario_movimientos (
      producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
      orden_id, reserva_id, referencia, confirmado_por, confirmado_en, idempotencia
    ) VALUES (
      v_product, v_depot, 'consumo_reparacion', 1, 'salida',
      v_order, v_reservation, 'Reintento de consumo CI',
      v_user, now(), 'ci-consumo-001'
    );
  EXCEPTION WHEN unique_violation THEN
    v_duplicate_movement_rejected := TRUE;
  END;

  IF NOT v_duplicate_movement_rejected THEN
    RAISE EXCEPTION 'La tabla real aceptó un movimiento idempotente duplicado';
  END IF;

  IF (
    SELECT count(*)
      FROM dimension_tech.inventario_movimientos
     WHERE idempotencia = 'ci-consumo-001'
  ) <> 1
     OR NOT EXISTS (
       SELECT 1
         FROM dimension_tech.inventario_movimientos
        WHERE id = v_movement
          AND reserva_id = v_reservation
          AND cantidad = 1
          AND referencia = 'Consumo parcial sintético CI'
     ) THEN
    RAISE EXCEPTION 'El replay de consumo alteró o duplicó el movimiento original';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.inventario_movimientos (
      producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
      orden_id, reserva_id, referencia, confirmado_por, confirmado_en, idempotencia
    ) VALUES (
      v_product, v_depot, 'consumo_reparacion', 3, 'salida',
      v_order, v_reservation, 'Consumo excedido CI',
      v_user, now(), 'ci-consumo-excedido-001'
    );
  EXCEPTION WHEN check_violation THEN
    v_overconsume_rejected := TRUE;
  END;

  IF NOT v_overconsume_rejected THEN
    RAISE EXCEPTION 'Se permitió consumir más que la cantidad reservada';
  END IF;

  UPDATE dimension_tech.inventario_existencias
     SET cantidad_fisica = 4,
         cantidad_reservada = 2,
         cantidad_disponible = 2,
         actualizado_en = now(),
         version = version + 1
   WHERE id = v_stock;

  SELECT r.cantidad - COALESCE(sum(m.cantidad), 0)
    INTO v_remaining
    FROM dimension_tech.inventario_reservas r
    LEFT JOIN dimension_tech.inventario_movimientos m
      ON m.reserva_id = r.id
     AND m.tipo_movimiento IN ('consumo_reparacion', 'venta')
   WHERE r.id = v_reservation
   GROUP BY r.cantidad;

  IF v_remaining <> 2 THEN
    RAISE EXCEPTION 'El remanente reservado luego del consumo parcial debería ser 2 y fue %', v_remaining;
  END IF;

  BEGIN
    UPDATE dimension_tech.inventario_reservas
       SET estado = 'consumida'
     WHERE id = v_reservation;
  EXCEPTION WHEN check_violation THEN
    v_premature_consumed_rejected := TRUE;
  END;

  IF NOT v_premature_consumed_rejected THEN
    RAISE EXCEPTION 'Se permitió marcar consumida una reserva con remanente pendiente';
  END IF;

  SELECT cantidad_fisica, cantidad_reservada, cantidad_disponible
    INTO v_stock_row
    FROM dimension_tech.inventario_existencias
   WHERE id = v_stock;

  IF v_stock_row.cantidad_fisica <> 4
     OR v_stock_row.cantidad_reservada <> 2
     OR v_stock_row.cantidad_disponible <> 2 THEN
    RAISE EXCEPTION 'Saldo incorrecto luego del consumo parcial';
  END IF;

  -- 3) Liberar el remanente. La liberación no modifica el físico.
  UPDATE dimension_tech.inventario_reservas
     SET estado = 'liberada',
         liberada_en = now(),
         motivo_liberacion = 'Pieza ya no requerida en prueba CI'
   WHERE id = v_reservation;

  UPDATE dimension_tech.inventario_existencias
     SET cantidad_reservada = 0,
         cantidad_disponible = 4,
         actualizado_en = now(),
         version = version + 1
   WHERE id = v_stock;

  IF NOT EXISTS (
    SELECT 1
      FROM dimension_tech.inventario_existencias
     WHERE id = v_stock
       AND cantidad_fisica = 4
       AND cantidad_reservada = 0
       AND cantidad_disponible = 4
  ) THEN
    RAISE EXCEPTION 'La liberación no restituyó la disponibilidad correctamente';
  END IF;

  BEGIN
    UPDATE dimension_tech.inventario_reservas
       SET estado = 'activa', liberada_en = NULL, motivo_liberacion = NULL
     WHERE id = v_reservation;
  EXCEPTION WHEN check_violation THEN
    v_released_reservation_reopen_rejected := TRUE;
  END;

  IF NOT v_released_reservation_reopen_rejected THEN
    RAISE EXCEPTION 'Se permitió reactivar una reserva liberada';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.inventario_movimientos (
      producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
      orden_id, reserva_id, referencia, confirmado_por, confirmado_en, idempotencia
    ) VALUES (
      v_product, v_depot, 'consumo_reparacion', 1, 'salida',
      v_order, v_reservation, 'Intento posterior a liberar CI',
      v_user, now(), 'ci-consumo-despues-liberar-001'
    );
  EXCEPTION WHEN check_violation THEN
    v_release_consumption_rejected := TRUE;
  END;

  IF NOT v_release_consumption_rejected THEN
    RAISE EXCEPTION 'Se permitió consumir una reserva ya liberada';
  END IF;

  -- Una reserva nueva puede pasar a consumida únicamente al consumir el total.
  INSERT INTO dimension_tech.inventario_reservas (
    id, producto_id, deposito_id, cantidad, orden_id, estado,
    reservada_por, reservada_en, idempotencia
  ) VALUES (
    v_full_reservation, v_product, v_depot, 1, v_order, 'activa',
    v_user, now(), 'ci-reserva-consumo-total-001'
  );

  UPDATE dimension_tech.inventario_existencias
     SET cantidad_reservada = 1, cantidad_disponible = 3,
         actualizado_en = now(), version = version + 1
   WHERE id = v_stock;

  INSERT INTO dimension_tech.inventario_movimientos (
    id, producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
    orden_id, reserva_id, referencia, confirmado_por, confirmado_en, idempotencia
  ) VALUES (
    v_full_movement, v_product, v_depot, 'consumo_reparacion', 1, 'salida',
    v_order, v_full_reservation, 'Consumo total sintético CI',
    v_user, now(), 'ci-consumo-total-001'
  );

  UPDATE dimension_tech.inventario_existencias
     SET cantidad_fisica = 3, cantidad_reservada = 0, cantidad_disponible = 3,
         actualizado_en = now(), version = version + 1
   WHERE id = v_stock;

  UPDATE dimension_tech.inventario_reservas
     SET estado = 'consumida'
   WHERE id = v_full_reservation;

  IF NOT EXISTS (
    SELECT 1 FROM dimension_tech.inventario_reservas
     WHERE id = v_full_reservation AND estado = 'consumida'
  ) THEN
    RAISE EXCEPTION 'No se pudo cerrar como consumida una reserva totalmente consumida';
  END IF;

  SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada, cantidad_disponible
    INTO v_stock_row
    FROM dimension_tech.inventario_existencias
   WHERE id = v_stock;

  IF v_stock_row.cantidad_fisica <> 3
     OR v_stock_row.cantidad_reservada <> 0
     OR v_stock_row.cantidad_bloqueada <> 0
     OR v_stock_row.cantidad_disponible <> 3
     OR v_stock_row.cantidad_disponible <>
        v_stock_row.cantidad_fisica - v_stock_row.cantidad_reservada - v_stock_row.cantidad_bloqueada THEN
    RAISE EXCEPTION 'Saldo o disponibilidad incorrectos después del consumo total';
  END IF;

  BEGIN
    UPDATE dimension_tech.inventario_reservas
       SET estado = 'activa'
     WHERE id = v_full_reservation;
  EXCEPTION WHEN check_violation THEN
    v_consumed_reservation_reopen_rejected := TRUE;
  END;

  IF NOT v_consumed_reservation_reopen_rejected THEN
    RAISE EXCEPTION 'Se permitió reactivar una reserva consumida';
  END IF;

  -- Reintentar el mismo movimiento después de consumir y cerrar la reserva
  -- debe conservar la respuesta idempotente del ledger (unique_violation),
  -- no convertirse en un falso error de estado de reserva.
  BEGIN
    INSERT INTO dimension_tech.inventario_movimientos (
      producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
      orden_id, reserva_id, referencia, confirmado_por, confirmado_en, idempotencia
    ) VALUES (
      v_product, v_depot, 'consumo_reparacion', 1, 'salida',
      v_order, v_full_reservation, 'Reintento terminal sintético CI',
      v_user, now(), 'ci-consumo-total-001'
    );
  EXCEPTION WHEN unique_violation THEN
    v_terminal_duplicate_movement_rejected := TRUE;
  END;

  IF NOT v_terminal_duplicate_movement_rejected THEN
    RAISE EXCEPTION 'El reintento idempotente posterior al consumo total no fue rechazado por unicidad';
  END IF;

  -- 4) La existencia disponible nunca puede ser negativa.
  BEGIN
    UPDATE dimension_tech.inventario_existencias
       SET cantidad_reservada = 5,
           cantidad_disponible = -1
     WHERE id = v_stock;
  EXCEPTION WHEN check_violation THEN
    v_negative_stock_rejected := TRUE;
  END;

  IF NOT v_negative_stock_rejected THEN
    RAISE EXCEPTION 'Se permitió una disponibilidad negativa';
  END IF;

  -- La definición del CHECK debe cubrir explícitamente los cuatro componentes.
  -- Esto evita que el rechazo de disponibilidad negativa oculte la ausencia
  -- de la condición independiente sobre cantidad_fisica.
  IF NOT EXISTS (
    SELECT 1
      FROM pg_constraint c
      JOIN pg_class t ON t.oid = c.conrelid
      JOIN pg_namespace n ON n.oid = t.relnamespace
     WHERE n.nspname = 'dimension_tech'
       AND t.relname = 'inventario_existencias'
       AND c.conname = 'ck_existencias_no_negativas'
       AND pg_get_constraintdef(c.oid) ILIKE '%cantidad_fisica >= 0%'
       AND pg_get_constraintdef(c.oid) ILIKE '%cantidad_reservada >= 0%'
       AND pg_get_constraintdef(c.oid) ILIKE '%cantidad_bloqueada >= 0%'
       AND pg_get_constraintdef(c.oid) ILIKE '%cantidad_disponible >= 0%'
  ) THEN
    RAISE EXCEPTION 'La restricción ck_existencias_no_negativas no cubre todos los componentes y la proyección';
  END IF;

  -- Intento de existencia física negativa. La consulta anterior verifica
  -- que la causa incluya explícitamente el componente físico, no solo el
  -- efecto secundario de una disponibilidad negativa.
  BEGIN
    UPDATE dimension_tech.inventario_existencias
       SET cantidad_fisica = -1,
           cantidad_disponible = -1
     WHERE id = v_stock;
  EXCEPTION WHEN check_violation THEN
    v_negative_physical_rejected := TRUE;
  END;

  IF NOT v_negative_physical_rejected THEN
    RAISE EXCEPTION 'Se permitió una cantidad física negativa';
  END IF;

  -- La disponibilidad debe coincidir con físico - reservado - bloqueado.
  -- El intento mantiene todos los valores no negativos y solo altera la proyección.
  BEGIN
    UPDATE dimension_tech.inventario_existencias
       SET cantidad_disponible = cantidad_disponible + 1
     WHERE id = v_stock;
  EXCEPTION WHEN check_violation THEN
    v_projection_mismatch_rejected := TRUE;
  END;

  IF NOT v_projection_mismatch_rejected THEN
    RAISE EXCEPTION 'Se permitió una disponibilidad positiva inconsistente con los componentes del saldo';
  END IF;

  -- Cada componente reservado/bloqueado debe ser no negativo por separado.
  -- La disponibilidad se mantiene aritméticamente consistente para aislar el CHECK.
  BEGIN
    UPDATE dimension_tech.inventario_existencias
       SET cantidad_reservada = -1,
           cantidad_disponible = cantidad_fisica + 1
     WHERE id = v_stock;
  EXCEPTION WHEN check_violation THEN
    v_negative_reserved_rejected := TRUE;
  END;

  IF NOT v_negative_reserved_rejected THEN
    RAISE EXCEPTION 'Se permitió una cantidad reservada negativa con disponibilidad aritméticamente consistente';
  END IF;

  BEGIN
    UPDATE dimension_tech.inventario_existencias
       SET cantidad_bloqueada = -1,
           cantidad_disponible = cantidad_fisica + 1
     WHERE id = v_stock;
  EXCEPTION WHEN check_violation THEN
    v_negative_blocked_rejected := TRUE;
  END;

  IF NOT v_negative_blocked_rejected THEN
    RAISE EXCEPTION 'Se permitió una cantidad bloqueada negativa con disponibilidad aritméticamente consistente';
  END IF;

  -- 5) Tipo/sentido/origen deben ser coherentes.
  BEGIN
    INSERT INTO dimension_tech.inventario_movimientos (
      producto_id, deposito_id, tipo_movimiento, cantidad, sentido,
      orden_id, referencia, confirmado_por, confirmado_en
    ) VALUES (
      v_product, v_depot, 'consumo_reparacion', 1, 'entrada',
      v_order, 'Sentido incorrecto CI', v_user, now()
    );
  EXCEPTION WHEN check_violation THEN
    v_wrong_sense_rejected := TRUE;
  END;

  IF NOT v_wrong_sense_rejected THEN
    RAISE EXCEPTION 'Se aceptó un consumo de reparación con sentido de entrada';
  END IF;

  -- 6) Estado de reserva y liberación requieren valores válidos.
  BEGIN
    INSERT INTO dimension_tech.inventario_reservas (
      producto_id, deposito_id, cantidad, orden_id, estado,
      reservada_por, reservada_en
    ) VALUES (
      v_product, v_depot, 1, v_order, 'cancelada', v_user, now()
    );
  EXCEPTION WHEN check_violation THEN
    v_bad_reservation_state_rejected := TRUE;
  END;

  IF NOT v_bad_reservation_state_rejected THEN
    RAISE EXCEPTION 'Se aceptó un estado de reserva no documentado';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.inventario_reservas (
      producto_id, deposito_id, cantidad, orden_id, estado,
      reservada_por, reservada_en
    ) VALUES (
      v_product, v_depot, 1, v_order, 'liberada', v_user, now()
    );
  EXCEPTION WHEN check_violation THEN
    v_bad_release_rejected := TRUE;
  END;

  IF NOT v_bad_release_rejected THEN
    RAISE EXCEPTION 'Se aceptó una liberación sin fecha y motivo';
  END IF;

  -- 7) Las devoluciones deben tener un origen tipado acorde al tipo.
  BEGIN
    INSERT INTO dimension_tech.inventario_devoluciones (
      tipo_devolucion, producto_id, cantidad, motivo, estado,
      creado_por, creado_en
    ) VALUES (
      'cliente', v_product, 1, 'Devolución sin origen CI', 'recibida',
      v_user, now()
    );
  EXCEPTION WHEN check_violation THEN
    v_bad_return_origin_rejected := TRUE;
  END;

  IF NOT v_bad_return_origin_rejected THEN
    RAISE EXCEPTION 'Se aceptó una devolución sin origen tipado';
  END IF;

  -- Las dos referencias tipadas deben existir como FK reales y apuntar a sus tablas canónicas.
  SELECT count(*) INTO v_return_fk_count
    FROM pg_constraint
   WHERE conrelid = 'dimension_tech.inventario_devoluciones'::regclass
     AND contype = 'f'
     AND (
       (conname = 'fk_inventario_devolucione_venta_detalle_id_142'
        AND confrelid = 'dimension_tech.ventas_detalles'::regclass)
       OR
       (conname = 'fk_inventario_devolucione_recepcion_compra_detal_143'
        AND confrelid = 'dimension_tech.compras_recepciones_detalles'::regclass)
     );

  IF v_return_fk_count <> 2 THEN
    RAISE EXCEPTION 'Las devoluciones de inventario deben conservar las dos FK tipadas; encontradas: %', v_return_fk_count;
  END IF;

  -- Una devolución de cliente no puede apuntar a un renglón de venta inexistente.
  BEGIN
    INSERT INTO dimension_tech.inventario_devoluciones (
      tipo_devolucion, venta_detalle_id, producto_id, cantidad, motivo,
      estado, creado_por, creado_en
    ) VALUES (
      'cliente', gen_random_uuid(), v_product, 1,
      'Origen de venta inexistente — fixture CI', 'recibida', v_user, now()
    );
  EXCEPTION WHEN foreign_key_violation THEN
    v_return_client_fk_rejected := TRUE;
  END;

  IF NOT v_return_client_fk_rejected THEN
    RAISE EXCEPTION 'Se aceptó una devolución de cliente con venta_detalle_id inexistente';
  END IF;

  -- Una devolución a proveedor no puede apuntar a un renglón de recepción inexistente.
  BEGIN
    INSERT INTO dimension_tech.inventario_devoluciones (
      tipo_devolucion, recepcion_compra_detalle_id, producto_id, cantidad, motivo,
      estado, creado_por, creado_en
    ) VALUES (
      'proveedor', gen_random_uuid(), v_product, 1,
      'Origen de recepción inexistente — fixture CI', 'recibida', v_user, now()
    );
  EXCEPTION WHEN foreign_key_violation THEN
    v_return_supplier_fk_rejected := TRUE;
  END;

  IF NOT v_return_supplier_fk_rejected THEN
    RAISE EXCEPTION 'Se aceptó una devolución a proveedor con recepcion_compra_detalle_id inexistente';
  END IF;

  -- 8) Stock mínimo, objetivo y precio no aceptan valores negativos/incoherentes.
  BEGIN
    INSERT INTO dimension_tech.productos (
      sku, nombre, categoria_id, tipo_producto, unidad_medida,
      controla_stock, permite_stock_negativo, requiere_numero_serie,
      stock_minimo, stock_objetivo, estado, creado_en, actualizado_en
    ) VALUES (
      'CI-PROD-STOCK-INVALIDO', 'Producto inválido CI', v_category,
      'repuesto', 'unidad', TRUE, FALSE, FALSE, -1, 0,
      'activo', now(), now()
    );
  EXCEPTION WHEN check_violation THEN
    v_bad_product_stock_rejected := TRUE;
  END;

  IF NOT v_bad_product_stock_rejected THEN
    RAISE EXCEPTION 'Se aceptó stock mínimo negativo';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.productos (
      sku, nombre, categoria_id, tipo_producto, unidad_medida,
      controla_stock, permite_stock_negativo, requiere_numero_serie,
      stock_minimo, precio_venta_actual, moneda_precio_venta,
      estado, creado_en, actualizado_en
    ) VALUES (
      'CI-PROD-PRECIO-INVALIDO', 'Producto precio inválido CI', v_category,
      'repuesto', 'unidad', TRUE, FALSE, FALSE, 0, -1, 'ARS',
      'activo', now(), now()
    );
  EXCEPTION WHEN check_violation THEN
    v_bad_product_price_rejected := TRUE;
  END;

  IF NOT v_bad_product_price_rejected THEN
    RAISE EXCEPTION 'Se aceptó un precio de venta negativo';
  END IF;

  BEGIN
    INSERT INTO dimension_tech.productos_compatibilidades (
      producto_id, modelo_id, tipo_compatibilidad, validado
    ) VALUES (
      v_product, v_model, 'compatible', TRUE
    );
  EXCEPTION WHEN check_violation THEN
    v_bad_compatibility_rejected := TRUE;
  END;

  IF NOT v_bad_compatibility_rejected THEN
    RAISE EXCEPTION 'Se aceptó compatibilidad validada sin actor ni fecha';
  END IF;

  -- 9) El ledger no permite modificar ni borrar movimientos confirmados.
  BEGIN
    UPDATE dimension_tech.inventario_movimientos
       SET referencia = 'Modificación no permitida'
     WHERE id = v_movement;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_update_rejected := TRUE;
  END;

  IF NOT v_update_rejected THEN
    RAISE EXCEPTION 'Se permitió modificar un movimiento confirmado';
  END IF;

  BEGIN
    DELETE FROM dimension_tech.inventario_movimientos
     WHERE id = v_movement;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_delete_rejected := TRUE;
  END;

  IF NOT v_delete_rejected THEN
    RAISE EXCEPTION 'Se permitió borrar un movimiento confirmado';
  END IF;

  -- 10) La disponibilidad debe coincidir exactamente con físico - reservado - bloqueado,
  -- incluso cuando el valor incorrecto sigue siendo positivo.
  BEGIN
    UPDATE dimension_tech.inventario_existencias
       SET cantidad_disponible = cantidad_disponible + 1
     WHERE id = v_stock;
  EXCEPTION WHEN check_violation THEN
    v_availability_mismatch_rejected := TRUE;
  END;

  IF NOT v_availability_mismatch_rejected THEN
    RAISE EXCEPTION 'Se aceptó una disponibilidad positiva que no coincide con el saldo físico';
  END IF;

  -- 11) El ledger append-only también debe impedir TRUNCATE, incluso con CASCADE.
  BEGIN
    TRUNCATE TABLE dimension_tech.inventario_movimientos CASCADE;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_truncate_rejected := TRUE;
  END;

  IF NOT v_truncate_rejected THEN
    RAISE EXCEPTION 'Se permitió truncar el ledger de inventario';
  END IF;

  SELECT count(*) INTO v_ledger_count
    FROM dimension_tech.inventario_movimientos
   WHERE id IN (v_movement, v_full_movement);

  IF v_ledger_count <> 2 THEN
    RAISE EXCEPTION 'El intento de TRUNCATE alteró el ledger: quedaron % de 2 movimientos', v_ledger_count;
  END IF;
END $inventory_lifecycle$;

ROLLBACK;

-- Verifica que el ROLLBACK haya eliminado todos los fixtures del escenario.
DO $rollback_check$
BEGIN
  IF EXISTS (SELECT 1 FROM dimension_tech.organizaciones
              WHERE id = '20000000-0000-4000-8000-000000000001') THEN
    RAISE EXCEPTION 'El fixture de organización sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.sucursales
              WHERE id = '20000000-0000-4000-8000-000000000002') THEN
    RAISE EXCEPTION 'El fixture de sucursal sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.usuarios
              WHERE id = '20000000-0000-4000-8000-000000000004') THEN
    RAISE EXCEPTION 'El fixture de usuario sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.clientes
              WHERE id = '20000000-0000-4000-8000-000000000006') THEN
    RAISE EXCEPTION 'El fixture de cliente sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.equipos
              WHERE id = '20000000-0000-4000-8000-000000000010') THEN
    RAISE EXCEPTION 'El fixture de equipo sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.ordenes
              WHERE id = '20000000-0000-4000-8000-000000000012') THEN
    RAISE EXCEPTION 'El fixture de orden sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.categorias_productos
              WHERE id = '20000000-0000-4000-8000-000000000013') THEN
    RAISE EXCEPTION 'El fixture de categoría sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.productos
              WHERE id = '20000000-0000-4000-8000-000000000014') THEN
    RAISE EXCEPTION 'El fixture de producto sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.depositos
              WHERE id = '20000000-0000-4000-8000-000000000015') THEN
    RAISE EXCEPTION 'El fixture de depósito sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.inventario_existencias
              WHERE id = '20000000-0000-4000-8000-000000000016') THEN
    RAISE EXCEPTION 'El fixture de existencia sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.inventario_reservas
              WHERE id IN (
                '20000000-0000-4000-8000-000000000017',
                '20000000-0000-4000-8000-000000000020'
              )) THEN
    RAISE EXCEPTION 'Un fixture de reserva sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.inventario_movimientos
              WHERE id IN (
                '20000000-0000-4000-8000-000000000018',
                '20000000-0000-4000-8000-000000000021'
              )) THEN
    RAISE EXCEPTION 'Un fixture de movimiento sobrevivió al ROLLBACK';
  END IF;
END $rollback_check$;
