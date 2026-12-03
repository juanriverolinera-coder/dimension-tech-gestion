-- DIMENSIÓN TECH — integridad relacional de repuestos, custodia y ubicaciones (0071).
-- Fixtures sintéticos; los intentos inválidos se aíslan en subtransacciones.
-- Las proyecciones globales y por ubicación se fuerzan a IMMEDIATE para probar el COMMIT lógico.
BEGIN;

DO $test$
DECLARE
    v_org UUID := '41000000-0000-4000-8000-000000000001';
    v_branch UUID := '41000000-0000-4000-8000-000000000002';
    v_other_branch UUID := '41000000-0000-4000-8000-000000000003';
    v_person_user UUID := '41000000-0000-4000-8000-000000000004';
    v_user UUID := '41000000-0000-4000-8000-000000000005';
    v_person_client UUID := '41000000-0000-4000-8000-000000000006';
    v_client UUID := '41000000-0000-4000-8000-000000000007';
    v_device_type UUID := '41000000-0000-4000-8000-000000000008';
    v_brand UUID := '41000000-0000-4000-8000-000000000009';
    v_model UUID := '41000000-0000-4000-8000-000000000010';
    v_device UUID := '41000000-0000-4000-8000-000000000011';
    v_order_state UUID := '41000000-0000-4000-8000-000000000012';
    v_order UUID := '41000000-0000-4000-8000-000000000013';
    v_category UUID := '41000000-0000-4000-8000-000000000014';
    v_product UUID := '41000000-0000-4000-8000-000000000015';
    v_depot UUID := '41000000-0000-4000-8000-000000000016';
    v_other_depot UUID := '41000000-0000-4000-8000-000000000017';
    v_stock UUID := '41000000-0000-4000-8000-000000000018';
    v_storage UUID := '41000000-0000-4000-8000-000000000019';
    v_quarantine UUID := '41000000-0000-4000-8000-000000000020';
    v_quarantine_other UUID := '41000000-0000-4000-8000-000000000050';
    v_intervention_a UUID := '41000000-0000-4000-8000-000000000021';
    v_intervention_b UUID := '41000000-0000-4000-8000-000000000022';
    v_reservation_a UUID := '41000000-0000-4000-8000-000000000023';
    v_reservation_b UUID := '41000000-0000-4000-8000-000000000024';
    v_reservation_c UUID := '41000000-0000-4000-8000-000000000025';
    v_need UUID := '41000000-0000-4000-8000-000000000026';
    v_custody UUID := '41000000-0000-4000-8000-000000000027';
    v_movement UUID := '41000000-0000-4000-8000-000000000028';
    v_return UUID := '41000000-0000-4000-8000-000000000039';
    v_return_bad UUID := '41000000-0000-4000-8000-000000000040';
    v_purchase_bad UUID := '41000000-0000-4000-8000-000000000041';
    v_purchase UUID := '41000000-0000-4000-8000-000000000042';
    v_rejected BOOLEAN;
BEGIN
    INSERT INTO dimension_tech.organizaciones
        (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
    VALUES (v_org, 'Organización sintética 0071', 'empresa', 'AR', 'activa', now(), now());

    INSERT INTO dimension_tech.sucursales
        (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria, estado, creada_en, actualizada_en)
    VALUES
        (v_branch, v_org, 'CI-0071-A', 'Sucursal sintética A', 'principal', 'AR',
         'America/Argentina/Buenos_Aires', 'activa', now(), now()),
        (v_other_branch, v_org, 'CI-0071-B', 'Sucursal sintética B', 'principal', 'AR',
         'America/Argentina/Buenos_Aires', 'activa', now(), now());

    INSERT INTO dimension_tech.personas
        (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento,
         estado, creado_en, actualizado_en)
    VALUES
        (v_person_user, 'Usuario', 'Sintético 0071', 'OTRO', 'CI-0071-USER', 'AR',
         'activo', now(), now()),
        (v_person_client, 'Cliente', 'Sintético 0071', 'OTRO', 'CI-0071-CLIENT', 'AR',
         'activo', now(), now());

    INSERT INTO dimension_tech.usuarios
        (id, persona_id, email_login, hash_credencial, estado,
         mfa_obligatorio, credencial_actualizada_en, creado_en)
    VALUES (v_user, v_person_user, 'ci-0071@example.invalid',
            'HASH-SINTETICO-NO-ES-UNA-CREDENCIAL', 'activo', false, now(), now());

    INSERT INTO dimension_tech.clientes
        (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
         moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
         creado_en, actualizado_en)
    VALUES (v_client, v_person_client, 'CI-0071-CLIENT', 'manual', 'particular',
            0, 'ARS', 0, false, 'activo', now(), now());

    INSERT INTO dimension_tech.tipos_equipo (id, codigo, nombre, requiere_imei, estado)
    VALUES (v_device_type, 'CI-0071-CEL', 'Teléfono sintético', false, 'activo');

    INSERT INTO dimension_tech.marcas (id, nombre, estado, creado_en)
    VALUES (v_brand, 'Marca sintética 0071', 'activa', now());

    INSERT INTO dimension_tech.modelos (id, marca_id, nombre, estado, creado_en)
    VALUES (v_model, v_brand, 'Modelo sintético 0071', 'activo', now());

    INSERT INTO dimension_tech.equipos
        (id, tipo_equipo_id, marca_id, modelo_id, creado_en, actualizado_en)
    VALUES (v_device, v_device_type, v_brand, v_model, now(), now());

    INSERT INTO dimension_tech.estados_orden
        (id, codigo, nombre, orden_visual, es_final, activo)
    VALUES (v_order_state, 'CI-0071-RECIBIDA', 'Recibida sintética', 1, false, true);

    INSERT INTO dimension_tech.ordenes
        (id, numero_orden, secuencia_anual, anio, sucursal_id, cliente_id, equipo_id,
         estado_orden_id, prioridad, canal_ingreso, fecha_recepcion, creado_por,
         creado_en, actualizado_en)
    VALUES (v_order, 'CI-0071-0001', 986801, 2099, v_branch, v_client, v_device,
            v_order_state, 'normal', 'mostrador', now(), v_user, now(), now());

    INSERT INTO dimension_tech.categorias_productos
        (id, codigo, nombre, orden_visual, activa, creado_en)
    VALUES (v_category, 'CI-0071-CAT', 'Repuestos sintéticos 0071', 1, true, now());

    INSERT INTO dimension_tech.productos
        (id, sku, nombre, categoria_id, tipo_producto, unidad_medida,
         controla_stock, permite_stock_negativo, requiere_numero_serie,
         stock_minimo, stock_objetivo, estado, creado_en, actualizado_en)
    VALUES (v_product, 'CI-0071-SKU', 'Módulo sintético 0071', v_category,
            'repuesto', 'unidad', true, false, false, 0, 5, 'activo', now(), now());

    INSERT INTO dimension_tech.depositos
        (id, sucursal_id, codigo, nombre, tipo, permite_venta, activo)
    VALUES
        (v_depot, v_branch, 'CI-0071-DEP-A', 'Depósito A', 'principal', true, true),
        (v_other_depot, v_other_branch, 'CI-0071-DEP-B', 'Depósito B', 'principal', true, true);

    INSERT INTO dimension_tech.inventario_existencias
        (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
         cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
    VALUES (v_stock, v_product, v_depot, 5, 2, 0, 3, now(), 1);

    INSERT INTO dimension_tech.inventario_ubicaciones
        (id, deposito_id, codigo, nombre, producto_id, qr_token, estado,
         creada_por, creada_en, actualizada_en, zona)
    VALUES
        (v_storage, v_depot, 'CI-0071-ST', 'Almacenamiento sintético', v_product,
         '41000000-0000-4000-8000-000000000029', 'ACTIVA', v_user, now(), now(), 'ALMACENAMIENTO'),
        (v_quarantine, v_depot, 'CI-0071-Q', 'Cuarentena sintética', v_product,
         '41000000-0000-4000-8000-000000000030', 'ACTIVA', v_user, now(), now(), 'CUARENTENA'),
        (v_quarantine_other, v_depot, 'CI-0071-Q2', 'Cuarentena alternativa', v_product,
         '41000000-0000-4000-8000-000000000051', 'ACTIVA', v_user, now(), now(), 'CUARENTENA');

    INSERT INTO dimension_tech.inventario_ubicacion_existencias
        (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
         cantidad_disponible, actualizado_en)
    VALUES
        (v_storage, 5, 2, 0, 3, now()),
        (v_quarantine, 0, 0, 0, 0, now()),
        (v_quarantine_other, 0, 0, 0, 0, now());

    INSERT INTO dimension_tech.orden_intervenciones
        (id, orden_id, tipo_intervencion, descripcion, estado, prioridad, creado_por, creado_en)
    VALUES
        (v_intervention_a, v_order, 'REPARACION', 'Intervención A sintética', 'EN_CURSO',
         'NORMAL', v_user, now()),
        (v_intervention_b, v_order, 'REPARACION', 'Intervención B sintética', 'EN_CURSO',
         'NORMAL', v_user, now());

    INSERT INTO dimension_tech.inventario_reservas
        (id, producto_id, deposito_id, ubicacion_id, cantidad, orden_id, intervencion_id,
         estado, reservada_por, reservada_en, idempotencia)
    VALUES
        (v_reservation_a, v_product, v_depot, v_storage, 1, v_order, v_intervention_a,
         'activa', v_user, now(), 'ci-0071-reserva-a'),
        (v_reservation_b, v_product, v_depot, v_storage, 0.5, v_order, v_intervention_b,
         'activa', v_user, now(), 'ci-0071-reserva-b'),
        (v_reservation_c, v_product, v_depot, v_storage, 0.5, v_order, v_intervention_a,
         'activa', v_user, now(), 'ci-0071-reserva-c');

    INSERT INTO dimension_tech.orden_repuestos
        (id, orden_id, sucursal_id, producto_id, deposito_id, intervencion_id,
         cantidad_requerida, cantidad_disponible_snapshot, cantidad_reservada,
         cantidad_consumida, cantidad_faltante, cantidad_cancelada,
         cantidad_retirada_pendiente, origen, estado, idempotency_key, creado_por,
         creado_en, actualizado_en)
    VALUES (v_need, v_order, v_branch, v_product, v_depot, v_intervention_a,
            2, 5, 1, 0, 1, 0, 0, 'TALLER', 'COMPRA_PENDIENTE',
            'ci-0071-need-a', v_user, now(), now());

    INSERT INTO dimension_tech.orden_repuestos_reservas
        (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
    VALUES ('41000000-0000-4000-8000-000000000031', v_need, v_reservation_a, 1, now());

    IF NOT EXISTS (
        SELECT 1
          FROM dimension_tech.orden_repuestos_reservas
         WHERE id = '41000000-0000-4000-8000-000000000031'
           AND orden_id = v_order AND producto_id = v_product AND deposito_id = v_depot
    ) THEN
        RAISE EXCEPTION 'La asociación no materializó el alcance del requerimiento';
    END IF;

    -- Una solicitud de compra no puede apuntar a un requerimiento si este no
    -- conserva el vínculo recíproco. Las dos FK son diferibles para permitir
    -- que el servicio inserte la solicitud y actualice el requerimiento en la misma transacción.
    v_rejected := false;
    BEGIN
        INSERT INTO dimension_tech.solicitudes_compra
            (id, numero_solicitud, sucursal_id, solicitante_id, estado, prioridad,
             motivo, fecha_necesidad, orden_repuesto_id, creado_en)
        VALUES
            (v_purchase_bad, 'CI-0071-SC-BAD', v_branch, v_user, 'PENDIENTE',
             'NORMAL', 'Fixture de vínculo no recíproco', CURRENT_DATE, v_need, now());
        SET CONSTRAINTS dimension_tech.fk_solicitud_compra_necesidad_reciproca_integridad,
                        dimension_tech.fk_orden_repuestos_solicitud_misma_necesidad_integridad IMMEDIATE;
    EXCEPTION WHEN foreign_key_violation THEN
        v_rejected := true;
    END;
    SET CONSTRAINTS ALL DEFERRED;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió una solicitud de compra sin vínculo recíproco con el requerimiento';
    END IF;

    INSERT INTO dimension_tech.solicitudes_compra
        (id, numero_solicitud, sucursal_id, solicitante_id, estado, prioridad,
         motivo, fecha_necesidad, orden_repuesto_id, creado_en)
    VALUES
        (v_purchase, 'CI-0071-SC-OK', v_branch, v_user, 'PENDIENTE',
         'NORMAL', 'Fixture de vínculo recíproco válido', CURRENT_DATE, v_need, now());

    UPDATE dimension_tech.orden_repuestos
       SET solicitud_compra_id = v_purchase
     WHERE id = v_need;

    SET CONSTRAINTS dimension_tech.fk_solicitud_compra_necesidad_reciproca_integridad,
                    dimension_tech.fk_orden_repuestos_solicitud_misma_necesidad_integridad IMMEDIATE;
    SET CONSTRAINTS ALL DEFERRED;

    INSERT INTO dimension_tech.inventario_custodias
        (id, reserva_id, orden_id, intervencion_id, producto_id, deposito_id,
         ubicacion_origen_id, cantidad_retirada, cantidad_pendiente,
         cantidad_consumida, cantidad_devuelta, cantidad_cuarentena,
         estado, idempotencia, motivo_retiro, retirado_por, retirado_en, version)
    VALUES (v_custody, v_reservation_a, v_order, v_intervention_a, v_product, v_depot,
            v_storage, 1, 1, 0, 0, 0, 'PENDIENTE', 'ci-0071-custody-a',
            'Fixture sintético', v_user, now(), 0);

    INSERT INTO dimension_tech.inventario_movimientos
        (id, producto_id, deposito_id, ubicacion_id, custodia_id, tipo_movimiento,
         cantidad, sentido, orden_id, intervencion_id, motivo_ajuste, referencia,
         confirmado_por, confirmado_en, idempotencia)
    VALUES (v_movement, v_product, v_depot, v_storage, v_custody, 'retiro_taller',
            1, 'salida', v_order, v_intervention_a, 'Retiro sintético',
            v_custody::text, v_user, now(), 'ci-0071-movement-a');

    INSERT INTO dimension_tech.orden_repuestos_historial
        (id, orden_repuesto_id, actor_usuario_id, accion, estado_nuevo, ocurrido_en)
    VALUES ('41000000-0000-4000-8000-000000000032', v_need, v_user,
            'CREADO', 'COMPRA_PENDIENTE', now());

    INSERT INTO dimension_tech.inventario_ubicaciones_historial
        (ubicacion_id, producto_anterior_id, producto_nuevo_id, actor_usuario_id, motivo, ocurrido_en)
    VALUES (v_storage, NULL, v_product, v_user, 'Creación sintética', now());

    -- Las fixtures iniciales ya deben conciliarse antes de probar rechazos.
    SET CONSTRAINTS ALL IMMEDIATE;
    SET CONSTRAINTS ALL DEFERRED;

    -- Orden y sucursal no pueden divergir.
    v_rejected := false;
    BEGIN
        INSERT INTO dimension_tech.orden_repuestos
            (id, orden_id, sucursal_id, producto_id, deposito_id, cantidad_requerida,
             cantidad_disponible_snapshot, cantidad_reservada, cantidad_consumida,
             cantidad_faltante, cantidad_cancelada, origen, estado, idempotency_key,
             creado_por, creado_en, actualizado_en)
        VALUES ('41000000-0000-4000-8000-000000000033', v_order, v_other_branch,
                v_product, v_depot, 1, 0, 0, 0, 0, 1, 'TALLER', 'CANCELADO',
                'ci-0071-wrong-branch', v_user, now(), now());
    EXCEPTION WHEN foreign_key_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió asociar un requerimiento a una sucursal distinta de su orden';
    END IF;

    -- El depósito también debe pertenecer a la sucursal de la orden.
    v_rejected := false;
    BEGIN
        INSERT INTO dimension_tech.orden_repuestos
            (id, orden_id, sucursal_id, producto_id, deposito_id, cantidad_requerida,
             cantidad_disponible_snapshot, cantidad_reservada, cantidad_consumida,
             cantidad_faltante, cantidad_cancelada, origen, estado, idempotency_key,
             creado_por, creado_en, actualizado_en)
        VALUES ('41000000-0000-4000-8000-000000000034', v_order, v_branch,
                v_product, v_other_depot, 1, 0, 0, 0, 0, 1, 'TALLER', 'CANCELADO',
                'ci-0071-wrong-depot', v_user, now(), now());
    EXCEPTION WHEN foreign_key_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió asociar un requerimiento a un depósito de otra sucursal';
    END IF;

    -- La asociación no puede enlazar una reserva de otra intervención.
    v_rejected := false;
    BEGIN
        INSERT INTO dimension_tech.orden_repuestos_reservas
            (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
        VALUES ('41000000-0000-4000-8000-000000000035', v_need, v_reservation_b, 0.5, now());
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió vincular una reserva de otra intervención';
    END IF;

    -- La cantidad asignada no puede superar la cantidad de la reserva.
    v_rejected := false;
    BEGIN
        INSERT INTO dimension_tech.orden_repuestos_reservas
            (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
        VALUES ('41000000-0000-4000-8000-000000000036', v_need, v_reservation_c, 0.25, now());
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió asociar más unidades que las reservadas';
    END IF;

    -- La identidad de la custodia no se puede reasignar después del retiro.
    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_custodias
           SET reserva_id = v_reservation_b, intervencion_id = v_intervention_b
         WHERE id = v_custody;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió cambiar la reserva/intervención de una custodia existente';
    END IF;

    -- La suma de retiros de una reserva no puede superar su cantidad original.
    v_rejected := false;
    BEGIN
        INSERT INTO dimension_tech.inventario_custodias
            (id, reserva_id, orden_id, intervencion_id, producto_id, deposito_id,
             ubicacion_origen_id, cantidad_retirada, cantidad_pendiente,
             cantidad_consumida, cantidad_devuelta, cantidad_cuarentena,
             estado, idempotencia, motivo_retiro, retirado_por, retirado_en, version)
        VALUES ('41000000-0000-4000-8000-000000000037', v_reservation_a, v_order,
                v_intervention_a, v_product, v_depot, v_storage, 0.25, 0.25,
                0, 0, 0, 'PENDIENTE', 'ci-0071-overdraw-custody',
                'Retiro excedido sintético', v_user, now(), 0);
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió retirar más unidades que la reserva original';
    END IF;

    -- La etapa de cuarentena debe apuntar a una devolución de taller de la misma ubicación.
    INSERT INTO dimension_tech.inventario_devoluciones
        (id, tipo_devolucion, venta_detalle_id, recepcion_compra_detalle_id,
         producto_id, cantidad, motivo, estado, resolucion, deposito_cuarentena_id,
         ubicacion_cuarentena_id, creado_por, creado_en)
    VALUES (v_return, 'taller', NULL, NULL, v_product, 1,
            'Defecto detectado en taller', 'cuarentena', NULL, v_depot,
            v_quarantine, v_user, now());

    -- La ubicación de cuarentena no puede inactivarse mientras haya una
    -- devolución pendiente, aun antes de registrar el movimiento de ingreso.
    -- En este punto la ubicación tiene saldo cero, por lo que se aísla esta regla.
    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones
           SET estado = 'INACTIVA'
         WHERE id = v_quarantine;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió inactivar una ubicación de cuarentena con una devolución pendiente y sin saldo';
    END IF;

    UPDATE dimension_tech.inventario_custodias
       SET cantidad_pendiente = 0, cantidad_cuarentena = 1,
           estado = 'RESUELTA', resuelto_en = now(), version = version + 1
     WHERE id = v_custody;

    INSERT INTO dimension_tech.inventario_movimientos
        (producto_id, deposito_id, ubicacion_id, custodia_id, inventario_devolucion_id,
         tipo_movimiento, cantidad, sentido, orden_id, intervencion_id, motivo_ajuste,
         referencia, confirmado_por, confirmado_en, idempotencia)
    VALUES (v_product, v_depot, v_quarantine, v_custody, v_return,
            'cuarentena_taller', 1, 'entrada', v_order, v_intervention_a,
            'Ingreso a cuarentena sintético', v_custody::text, v_user, now(),
            'ci-0071-quarantine-valid');
    UPDATE dimension_tech.inventario_devoluciones
       SET movimiento_stock_id = (
           SELECT id FROM dimension_tech.inventario_movimientos
            WHERE idempotencia = 'ci-0071-quarantine-valid'
       )
     WHERE id = v_return;

    -- El resumen de custodia no puede divergir del ledger, aunque conserve
    -- la ecuación interna de cantidades y el estado PENDIENTE sea válido.
    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_custodias
           SET cantidad_pendiente = 0.1, cantidad_cuarentena = 0.9,
               estado = 'PENDIENTE', resuelto_en = NULL, version = version + 1
         WHERE id = v_custody;
        SET CONSTRAINTS dimension_tech.ct_inventario_custodia_ledger_conciliado IMMEDIATE;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    SET CONSTRAINTS ALL DEFERRED;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió que el resumen de custodia divergiera del ledger de movimientos';
    END IF;

    UPDATE dimension_tech.inventario_reservas
       SET estado = 'resuelta'
     WHERE id = v_reservation_a;

    INSERT INTO dimension_tech.inventario_devoluciones
        (id, tipo_devolucion, venta_detalle_id, recepcion_compra_detalle_id,
         producto_id, cantidad, motivo, estado, resolucion, deposito_cuarentena_id,
         ubicacion_cuarentena_id, creado_por, creado_en)
    VALUES (v_return_bad, 'taller', NULL, NULL, v_product, 0.1,
            'Vínculo de ubicación incorrecto', 'cuarentena', NULL, v_depot,
            v_quarantine, v_user, now());

    v_rejected := false;
    BEGIN
        INSERT INTO dimension_tech.inventario_movimientos
            (producto_id, deposito_id, ubicacion_id, custodia_id, inventario_devolucion_id,
             tipo_movimiento, cantidad, sentido, orden_id, intervencion_id, motivo_ajuste,
             referencia, confirmado_por, confirmado_en, idempotencia)
        VALUES (v_product, v_depot, v_quarantine_other, v_custody, v_return_bad,
                'cuarentena_taller', 0.1, 'entrada', v_order, v_intervention_a,
                'Vínculo de cuarentena incorrecto', v_custody::text, v_user, now(),
                'ci-0071-quarantine-invalid');
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió una cuarentena vinculada a otra ubicación';
    END IF;

    -- Un movimiento no puede tomar la intervención de otra custodia.
    v_rejected := false;
    BEGIN
        INSERT INTO dimension_tech.inventario_movimientos
            (producto_id, deposito_id, ubicacion_id, custodia_id, tipo_movimiento,
             cantidad, sentido, orden_id, intervencion_id, motivo_ajuste, referencia,
             confirmado_por, confirmado_en, idempotencia)
        VALUES (v_product, v_depot, v_storage, v_custody, 'retiro_taller',
                0.25, 'salida', v_order, v_intervention_b, 'Movimiento cruzado',
                v_custody::text, v_user, now(), 'ci-0071-cross-custody-movement');
    EXCEPTION WHEN check_violation OR foreign_key_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió un movimiento con intervención distinta de su custodia';
    END IF;

    -- Reducir el saldo global por debajo de lo asignado a ubicaciones debe fallar.
    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_existencias
           SET cantidad_fisica = 4, cantidad_disponible = 2, version = version + 1
         WHERE id = v_stock;
        SET CONSTRAINTS dimension_tech.ct_inventario_saldos_globales_conciliados IMMEDIATE;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    SET CONSTRAINTS ALL DEFERRED;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió reducir el saldo global por debajo del saldo asignado a ubicaciones';
    END IF;

    -- Aumentar el saldo de una ubicación por encima del saldo global debe fallar.
    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_ubicacion_existencias
           SET cantidad_fisica = 6, cantidad_disponible = 4, version = version + 1
         WHERE ubicacion_id = v_storage;
        SET CONSTRAINTS dimension_tech.ct_inventario_ubicacion_saldos_conciliados IMMEDIATE;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    SET CONSTRAINTS ALL DEFERRED;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió asignar a una ubicación más stock que el saldo global';
    END IF;

    -- La cuarentena activa ocupa una única ubicación por SKU/zona.
    -- Se desactiva temporalmente su ubicación vacía para aislar la regla de saldo.
    UPDATE dimension_tech.inventario_ubicaciones
       SET estado = 'INACTIVA'
     WHERE id = v_quarantine;
    SET CONSTRAINTS dimension_tech.ct_inventario_ubicacion_metadata_conciliada IMMEDIATE;
    SET CONSTRAINTS ALL DEFERRED;

    -- Una ubicación con saldo no puede cambiar a cuarentena ni inactivarse.
    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones
           SET zona = 'CUARENTENA'
         WHERE id = v_storage;
        SET CONSTRAINTS dimension_tech.ct_inventario_ubicacion_metadata_conciliada IMMEDIATE;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    SET CONSTRAINTS ALL DEFERRED;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió convertir en cuarentena una ubicación con saldo disponible/reservado';
    END IF;

    UPDATE dimension_tech.inventario_ubicaciones
       SET estado = 'ACTIVA'
     WHERE id = v_quarantine;
    SET CONSTRAINTS dimension_tech.ct_inventario_ubicacion_metadata_conciliada IMMEDIATE;
    SET CONSTRAINTS ALL DEFERRED;

    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones
           SET estado = 'INACTIVA'
         WHERE id = v_storage;
        SET CONSTRAINTS dimension_tech.ct_inventario_ubicacion_metadata_conciliada IMMEDIATE;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    SET CONSTRAINTS ALL DEFERRED;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió inactivar una ubicación con existencias';
    END IF;

    -- La identidad QR no puede reasignarse a otro depósito o producto.
    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones
           SET deposito_id = v_other_depot
         WHERE id = v_storage;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió reasignar una ubicación QR a otro depósito';
    END IF;

    -- La proyección puede cambiar cuando el global y la ubicación se actualizan juntos.
    UPDATE dimension_tech.inventario_existencias
       SET cantidad_fisica = 4, cantidad_disponible = 2, version = version + 1
     WHERE id = v_stock;
    UPDATE dimension_tech.inventario_ubicacion_existencias
       SET cantidad_fisica = 4, cantidad_disponible = 2, version = version + 1
     WHERE ubicacion_id = v_storage;
    SET CONSTRAINTS ALL IMMEDIATE;
    SET CONSTRAINTS ALL DEFERRED;

    -- Una cuarentena válida solo contiene stock totalmente bloqueado.
    UPDATE dimension_tech.inventario_existencias
       SET cantidad_fisica = 5, cantidad_bloqueada = 1,
           cantidad_disponible = 2, version = version + 1
     WHERE id = v_stock;
    UPDATE dimension_tech.inventario_ubicacion_existencias
       SET cantidad_fisica = 1, cantidad_bloqueada = 1,
           cantidad_disponible = 0, version = version + 1
     WHERE ubicacion_id = v_quarantine;
    SET CONSTRAINTS ALL IMMEDIATE;
    SET CONSTRAINTS ALL DEFERRED;

    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_ubicacion_existencias
           SET cantidad_bloqueada = 0, cantidad_disponible = 1
         WHERE ubicacion_id = v_quarantine;
        SET CONSTRAINTS dimension_tech.ct_inventario_ubicacion_saldos_conciliados IMMEDIATE;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    SET CONSTRAINTS ALL DEFERRED;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió que la cuarentena tuviera unidades disponibles';
    END IF;

    -- El saldo global no puede desaparecer mientras queden unidades ubicadas.
    v_rejected := false;
    BEGIN
        DELETE FROM dimension_tech.inventario_existencias WHERE id = v_stock;
        SET CONSTRAINTS dimension_tech.ct_inventario_saldos_globales_conciliados IMMEDIATE;
    EXCEPTION WHEN check_violation THEN
        v_rejected := true;
    END;
    SET CONSTRAINTS ALL DEFERRED;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió eliminar el saldo global con existencias ubicadas';
    END IF;

    -- Los historiales y la asignación de reservas son append-only.
    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.orden_repuestos_historial
           SET motivo = 'Alteración no permitida'
         WHERE orden_repuesto_id = v_need;
    EXCEPTION WHEN SQLSTATE '55000' THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió modificar el historial de requerimientos';
    END IF;

    v_rejected := false;
    BEGIN
        DELETE FROM dimension_tech.inventario_ubicaciones_historial
         WHERE ubicacion_id = v_storage;
    EXCEPTION WHEN SQLSTATE '55000' THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió eliminar el historial de ubicaciones';
    END IF;

    v_rejected := false;
    BEGIN
        EXECUTE 'TRUNCATE TABLE dimension_tech.orden_repuestos_historial CASCADE';
    EXCEPTION WHEN SQLSTATE '55000' THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió truncar el historial de requerimientos';
    END IF;

    v_rejected := false;
    BEGIN
        DELETE FROM dimension_tech.orden_repuestos_historial
         WHERE orden_repuesto_id = v_need;
    EXCEPTION WHEN SQLSTATE '55000' THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió eliminar el historial de requerimientos';
    END IF;

    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones_historial
           SET motivo = 'Alteración no permitida'
         WHERE ubicacion_id = v_storage;
    EXCEPTION WHEN SQLSTATE '55000' THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió modificar el historial de ubicaciones';
    END IF;

    v_rejected := false;
    BEGIN
        EXECUTE 'TRUNCATE TABLE dimension_tech.inventario_ubicaciones_historial CASCADE';
    EXCEPTION WHEN SQLSTATE '55000' THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió truncar el historial de ubicaciones';
    END IF;

    v_rejected := false;
    BEGIN
        UPDATE dimension_tech.orden_repuestos_reservas
           SET cantidad = 0.5
         WHERE orden_repuesto_id = v_need;
    EXCEPTION WHEN SQLSTATE '55000' THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió modificar la asociación histórica de reserva';
    END IF;

    v_rejected := false;
    BEGIN
        DELETE FROM dimension_tech.orden_repuestos_reservas
         WHERE id = '41000000-0000-4000-8000-000000000031';
    EXCEPTION WHEN SQLSTATE '55000' THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió eliminar la asociación histórica de reserva';
    END IF;

    v_rejected := false;
    BEGIN
        EXECUTE 'TRUNCATE TABLE dimension_tech.orden_repuestos_reservas CASCADE';
    EXCEPTION WHEN SQLSTATE '55000' THEN
        v_rejected := true;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió truncar las asociaciones históricas de reserva';
    END IF;
END;
$test$;

ROLLBACK;
