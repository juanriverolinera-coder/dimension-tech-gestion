-- Integridad relacional del ciclo de repuestos, ubicaciones y custodia.
-- Fixtures sintéticos aislados; todos los cambios se revierten al finalizar.
BEGIN;

DO $test$
DECLARE
    v_org UUID := '10000000-0000-4000-8000-000000000041';
    v_branch_a UUID := '10000000-0000-4000-8000-000000000042';
    v_branch_b UUID := '10000000-0000-4000-8000-000000000043';
    v_person UUID := '10000000-0000-4000-8000-000000000044';
    v_user UUID := '10000000-0000-4000-8000-000000000045';
    v_customer_person UUID := '10000000-0000-4000-8000-000000000046';
    v_customer UUID := '10000000-0000-4000-8000-000000000047';
    v_device_type UUID := '10000000-0000-4000-8000-000000000048';
    v_brand UUID := '10000000-0000-4000-8000-000000000049';
    v_model UUID := '10000000-0000-4000-8000-000000000050';
    v_equipment UUID := '10000000-0000-4000-8000-000000000051';
    v_order_state UUID := '10000000-0000-4000-8000-000000000052';
    v_order_a UUID := '10000000-0000-4000-8000-000000000053';
    v_order_b UUID := '10000000-0000-4000-8000-000000000054';
    v_intervention_a UUID := '10000000-0000-4000-8000-000000000055';
    v_intervention_a_other UUID := '10000000-0000-4000-8000-000000000056';
    v_intervention_b UUID := '10000000-0000-4000-8000-000000000057';
    v_category UUID := '10000000-0000-4000-8000-000000000058';
    v_product UUID := '10000000-0000-4000-8000-000000000059';
    v_product_other UUID := '10000000-0000-4000-8000-000000000060';
    v_depot_a UUID := '10000000-0000-4000-8000-000000000061';
    v_depot_b UUID := '10000000-0000-4000-8000-000000000062';
    v_location_a UUID := '10000000-0000-4000-8000-000000000063';
    v_location_b UUID := '10000000-0000-4000-8000-000000000064';
    v_location_reusable UUID := '10000000-0000-4000-8000-000000000065';
    v_reservation_a UUID := '10000000-0000-4000-8000-000000000066';
    v_reservation_b UUID := '10000000-0000-4000-8000-000000000067';
    v_need_a UUID := '10000000-0000-4000-8000-000000000068';
    v_need_b UUID := '10000000-0000-4000-8000-000000000069';
    v_need_bad UUID := '10000000-0000-4000-8000-000000000070';
    v_mapping_a UUID := '10000000-0000-4000-8000-000000000071';
    v_mapping_b UUID := '10000000-0000-4000-8000-000000000072';
    v_custody UUID := '10000000-0000-4000-8000-000000000073';
    v_purchase_a UUID := '10000000-0000-4000-8000-000000000074';
    v_purchase_b UUID := '10000000-0000-4000-8000-000000000075';
    v_location_history UUID := '10000000-0000-4000-8000-000000000076';
    v_need_history UUID := '10000000-0000-4000-8000-000000000077';
    v_rejected BOOLEAN;
BEGIN
    INSERT INTO dimension_tech.organizaciones
        (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
    VALUES (v_org, 'Organización sintética integridad 0041', 'empresa', 'AR',
            'activa', now(), now());

    INSERT INTO dimension_tech.sucursales
        (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
         estado, creada_en, actualizada_en)
    VALUES
        (v_branch_a, v_org, 'CI-41-A', 'Sucursal A CI 0041', 'principal',
         'AR', 'America/Argentina/Buenos_Aires', 'activa', now(), now()),
        (v_branch_b, v_org, 'CI-41-B', 'Sucursal B CI 0041', 'secundaria',
         'AR', 'America/Argentina/Buenos_Aires', 'activa', now(), now());

    INSERT INTO dimension_tech.personas
        (id, nombres, apellidos, tipo_documento, numero_documento,
         pais_documento, estado, creado_en, actualizado_en)
    VALUES
        (v_person, 'Usuario', 'Integridad 0041', 'OTRO', 'CI-41-U', 'AR',
         'activo', now(), now()),
        (v_customer_person, 'Cliente', 'Integridad 0041', 'OTRO', 'CI-41-C', 'AR',
         'activo', now(), now());

    INSERT INTO dimension_tech.usuarios
        (id, persona_id, email_login, hash_credencial, estado,
         mfa_obligatorio, credencial_actualizada_en, creado_en)
    VALUES (v_user, v_person, 'integridad-0041@example.invalid',
            'HASH-SINTETICO-NO-ES-UNA-CREDENCIAL', 'activo', false, now(), now());

    INSERT INTO dimension_tech.clientes
        (id, persona_id, codigo_cliente, origen_alta, categoria,
         limite_credito, moneda_credito, plazo_credito_dias,
         requiere_aprobacion_credito, estado, creado_en, actualizado_en)
    VALUES (v_customer, v_customer_person, 'CI-41-CLI', 'manual', 'particular',
            0, 'ARS', 0, false, 'activo', now(), now());

    INSERT INTO dimension_tech.tipos_equipo
        (id, codigo, nombre, requiere_imei, estado)
    VALUES (v_device_type, 'CI-41-CEL', 'Teléfono sintético 0041', false, 'activo');

    INSERT INTO dimension_tech.marcas (id, nombre, estado, creado_en)
    VALUES (v_brand, 'Marca sintética 0041', 'activa', now());

    INSERT INTO dimension_tech.modelos (id, marca_id, nombre, estado, creado_en)
    VALUES (v_model, v_brand, 'Modelo sintético 0041', 'activo', now());

    INSERT INTO dimension_tech.equipos
        (id, tipo_equipo_id, marca_id, modelo_id, creado_en, actualizado_en)
    VALUES (v_equipment, v_device_type, v_brand, v_model, now(), now());

    INSERT INTO dimension_tech.estados_orden
        (id, codigo, nombre, orden_visual, es_final, activo)
    VALUES (v_order_state, 'CI-41-RECIBIDA', 'Recibida CI 0041', 1, false, true);

    INSERT INTO dimension_tech.ordenes
        (id, numero_orden, secuencia_anual, anio, sucursal_id, cliente_id,
         equipo_id, estado_orden_id, prioridad, canal_ingreso, fecha_recepcion,
         creado_por, creado_en, actualizado_en)
    VALUES
        (v_order_a, 'CI-41-A-0001', 1, 2099, v_branch_a, v_customer,
         v_equipment, v_order_state, 'normal', 'mostrador', now(),
         v_user, now(), now()),
        (v_order_b, 'CI-41-B-0001', 1, 2099, v_branch_b, v_customer,
         v_equipment, v_order_state, 'normal', 'mostrador', now(),
         v_user, now(), now());

    INSERT INTO dimension_tech.orden_intervenciones
        (id, orden_id, tipo_intervencion, descripcion, estado, prioridad,
         creado_por, creado_en)
    VALUES
        (v_intervention_a, v_order_a, 'DIAGNOSTICO', 'Intervención A', 'PENDIENTE',
         'NORMAL', v_user, now()),
        (v_intervention_a_other, v_order_a, 'REPARACION', 'Intervención A alternativa', 'PENDIENTE',
         'NORMAL', v_user, now()),
        (v_intervention_b, v_order_b, 'DIAGNOSTICO', 'Intervención B', 'PENDIENTE',
         'NORMAL', v_user, now());

    INSERT INTO dimension_tech.categorias_productos
        (id, codigo, nombre, orden_visual, activa, creado_en)
    VALUES (v_category, 'CI-41-CAT', 'Categoría sintética 0041', 1, true, now());

    INSERT INTO dimension_tech.productos
        (id, sku, nombre, categoria_id, tipo_producto, unidad_medida,
         controla_stock, permite_stock_negativo, requiere_numero_serie,
         costo_referencia_actual, moneda_costo_referencia, stock_minimo,
         stock_objetivo, estado, creado_en, actualizado_en)
    VALUES
        (v_product, 'CI-41-SKU-A', 'Repuesto sintético A', v_category, 'repuesto',
         'unidad', true, false, false, 1000, 'ARS', 0, 5, 'activo', now(), now()),
        (v_product_other, 'CI-41-SKU-B', 'Repuesto sintético B', v_category, 'repuesto',
         'unidad', true, false, false, 1000, 'ARS', 0, 5, 'activo', now(), now());

    INSERT INTO dimension_tech.depositos
        (id, sucursal_id, codigo, nombre, tipo, permite_venta, activo)
    VALUES
        (v_depot_a, v_branch_a, 'CI-41-DEP-A', 'Depósito A CI 0041', 'principal', true, true),
        (v_depot_b, v_branch_b, 'CI-41-DEP-B', 'Depósito B CI 0041', 'principal', true, true);

    INSERT INTO dimension_tech.inventario_existencias
        (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
         cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
    VALUES
        ('10000000-0000-4000-8000-000000000078', v_product, v_depot_a, 5, 1, 0, 4, now(), 1),
        ('10000000-0000-4000-8000-000000000079', v_product, v_depot_b, 5, 1, 0, 4, now(), 1);

    INSERT INTO dimension_tech.inventario_ubicaciones
        (id, deposito_id, codigo, nombre, producto_id, qr_token, estado,
         creada_por, creada_en, actualizada_en, zona)
    VALUES
        (v_location_a, v_depot_a, 'CI-41-LOC-A', 'Ubicación A CI 0041',
         v_product, '10000000-0000-4000-8000-000000000080', 'ACTIVA',
         v_user, now(), now(), 'ALMACENAMIENTO'),
        (v_location_b, v_depot_b, 'CI-41-LOC-B', 'Ubicación B CI 0041',
         v_product, '10000000-0000-4000-8000-000000000081', 'ACTIVA',
         v_user, now(), now(), 'ALMACENAMIENTO'),
        (v_location_reusable, v_depot_a, 'CI-41-LOC-REUSABLE', 'Ubicación reutilizable CI 0041',
         v_product_other, '10000000-0000-4000-8000-000000000082', 'INACTIVA',
         v_user, now(), now(), 'ALMACENAMIENTO');

    INSERT INTO dimension_tech.inventario_ubicacion_existencias
        (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
         cantidad_disponible, actualizado_en)
    VALUES
        (v_location_a, 5, 1, 0, 4, now()),
        (v_location_b, 5, 1, 0, 4, now());

    INSERT INTO dimension_tech.inventario_reservas
        (id, producto_id, deposito_id, ubicacion_id, cantidad, orden_id,
         intervencion_id, estado, reservada_por, reservada_en, vence_en, idempotencia)
    VALUES
        (v_reservation_a, v_product, v_depot_a, v_location_a, 1, v_order_a,
         v_intervention_a, 'activa', v_user, now(), NULL, 'ci-0041-reservation-a'),
        (v_reservation_b, v_product, v_depot_b, v_location_b, 1, v_order_b,
         v_intervention_b, 'activa', v_user, now(), NULL, 'ci-0041-reservation-b');

    INSERT INTO dimension_tech.orden_repuestos
        (id, orden_id, sucursal_id, producto_id, deposito_id, intervencion_id,
         cantidad_requerida, cantidad_disponible_snapshot, cantidad_reservada,
         cantidad_retirada_pendiente, cantidad_consumida, cantidad_faltante,
         cantidad_cancelada, origen, estado, solicitud_compra_id, idempotency_key,
         creado_por, creado_en, actualizado_en)
    VALUES
        (v_need_a, v_order_a, v_branch_a, v_product, v_depot_a, v_intervention_a,
         2, 4, 1, 0, 0, 1, 0, 'TALLER', 'COMPRA_PENDIENTE', NULL,
         'ci-0041-need-a', v_user, now(), now()),
        (v_need_b, v_order_b, v_branch_b, v_product, v_depot_b, v_intervention_b,
         2, 4, 1, 0, 0, 1, 0, 'TALLER', 'COMPRA_PENDIENTE', NULL,
         'ci-0041-need-b', v_user, now(), now());

    INSERT INTO dimension_tech.orden_repuestos_reservas
        (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
    VALUES
        (v_mapping_a, v_need_a, v_reservation_a, 1, now()),
        (v_mapping_b, v_need_b, v_reservation_b, 1, now());

    -- El contexto de sucursal no puede contradecir al orden o depósito.
    v_rejected := FALSE;
    BEGIN
        INSERT INTO dimension_tech.orden_repuestos
            (id, orden_id, sucursal_id, producto_id, deposito_id, intervencion_id,
             cantidad_requerida, cantidad_disponible_snapshot, cantidad_reservada,
             cantidad_retirada_pendiente, cantidad_consumida, cantidad_faltante,
             cantidad_cancelada, origen, estado, idempotency_key,
             creado_por, creado_en, actualizado_en)
        VALUES
            (v_need_bad, v_order_a, v_branch_a, v_product_other, v_depot_b,
             v_intervention_a, 1, 0, 0, 0, 0, 1, 0, 'TALLER',
             'COMPRA_PENDIENTE', 'ci-0041-need-bad', v_user, now(), now());
    EXCEPTION WHEN foreign_key_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió un requerimiento con depósito de otra sucursal';
    END IF;

    -- Una reserva de otra orden/producto/depósito no puede asociarse al requerimiento.
    v_rejected := FALSE;
    BEGIN
        INSERT INTO dimension_tech.orden_repuestos_reservas
            (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
        VALUES
            ('10000000-0000-4000-8000-000000000083', v_need_a, v_reservation_b, 1, now());
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió vincular una reserva de otra orden o depósito';
    END IF;

    -- La cantidad del vínculo debe ser exactamente la cantidad reservada.
    v_rejected := FALSE;
    BEGIN
        INSERT INTO dimension_tech.orden_repuestos_reservas
            (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
        VALUES
            ('10000000-0000-4000-8000-000000000084', v_need_a, v_reservation_a, 0.5, now());
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió asociar una cantidad distinta de la reserva original';
    END IF;

    -- La solicitud de compra debe apuntar recíprocamente al mismo requerimiento.
    v_rejected := FALSE;
    BEGIN
        INSERT INTO dimension_tech.solicitudes_compra
            (id, numero_solicitud, sucursal_id, solicitante_id, estado, prioridad,
             motivo, fecha_necesidad, orden_repuesto_id, creado_en)
        VALUES
            (v_purchase_b, 'CI-41-SC-B', v_branch_b, v_user, 'PENDIENTE',
             'NORMAL', 'Fixture de vínculo no recíproco', CURRENT_DATE, v_need_b, now());
        SET CONSTRAINTS fk_solicitudes_compra_requerimiento_reciproco_integridad_0068,
                        fk_orden_repuestos_solicitud_reciproca_integridad_0068 IMMEDIATE;
    EXCEPTION WHEN foreign_key_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió una solicitud de compra sin vínculo recíproco con el requerimiento';
    END IF;

    INSERT INTO dimension_tech.solicitudes_compra
        (id, numero_solicitud, sucursal_id, solicitante_id, estado, prioridad,
         motivo, fecha_necesidad, orden_repuesto_id, creado_en)
    VALUES
        (v_purchase_a, 'CI-41-SC-A', v_branch_a, v_user, 'PENDIENTE',
         'NORMAL', 'Fixture de vínculo recíproco válido', CURRENT_DATE, v_need_a, now());

    UPDATE dimension_tech.orden_repuestos
       SET solicitud_compra_id = v_purchase_a
     WHERE id = v_need_a;

    SET CONSTRAINTS fk_solicitudes_compra_requerimiento_reciproco_integridad_0068,
                    fk_orden_repuestos_solicitud_reciproca_integridad_0068 IMMEDIATE;

    -- La proyección global no puede reducirse ni eliminarse por debajo de
    -- los saldos asignados a ubicaciones.
    v_rejected := FALSE;
    BEGIN
        UPDATE dimension_tech.inventario_existencias
           SET cantidad_fisica = 4, cantidad_disponible = 3,
               actualizado_en = now(), version = version + 1
         WHERE producto_id = v_product AND deposito_id = v_depot_a;
        SET CONSTRAINTS ct_inventario_global_ubicacion_saldos_conciliados IMMEDIATE;
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió reducir el saldo global por debajo del saldo ubicado';
    END IF;

    v_rejected := FALSE;
    BEGIN
        DELETE FROM dimension_tech.inventario_existencias
         WHERE producto_id = v_product AND deposito_id = v_depot_a;
        SET CONSTRAINTS ct_inventario_global_ubicacion_saldos_conciliados IMMEDIATE;
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió eliminar el saldo global con existencias ubicadas';
    END IF;

    -- Una ubicación con stock no puede cambiar de zona, SKU, depósito, QR ni
    -- inactivarse para ocultar unidades disponibles.
    v_rejected := FALSE;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones
           SET zona = 'CUARENTENA'
         WHERE id = v_location_a;
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió convertir una ubicación de almacenamiento en cuarentena por UPDATE';
    END IF;

    v_rejected := FALSE;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones
           SET producto_id = v_product_other
         WHERE id = v_location_a;
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió reasignar el SKU de una ubicación con saldo';
    END IF;

    v_rejected := FALSE;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones
           SET deposito_id = v_depot_b
         WHERE id = v_location_a;
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió mover una ubicación a otro depósito sin transferencia';
    END IF;

    v_rejected := FALSE;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones
           SET qr_token = '10000000-0000-4000-8000-000000000085'
         WHERE id = v_location_a;
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió reemplazar el QR estable de una ubicación';
    END IF;

    v_rejected := FALSE;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones
           SET estado = 'INACTIVA'
         WHERE id = v_location_a;
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió inactivar una ubicación con stock';
    END IF;

    -- Reasignar una ubicación vacía es posible únicamente con su historial.
    INSERT INTO dimension_tech.inventario_ubicaciones_historial
        (id, ubicacion_id, producto_anterior_id, producto_nuevo_id,
         actor_usuario_id, motivo, ocurrido_en)
    VALUES
        (v_location_history, v_location_reusable, v_product_other, v_product,
         v_user, 'Reasignación sintética controlada', now());

    UPDATE dimension_tech.inventario_ubicaciones
       SET producto_id = v_product
     WHERE id = v_location_reusable;

    -- La identidad de la custodia no puede redirigirse tras el retiro.
    INSERT INTO dimension_tech.inventario_custodias
        (id, reserva_id, orden_id, intervencion_id, producto_id, deposito_id,
         ubicacion_origen_id, cantidad_retirada, cantidad_pendiente,
         cantidad_consumida, cantidad_devuelta, cantidad_cuarentena,
         estado, idempotencia, motivo_retiro, retirado_por, retirado_en, version)
    VALUES
        (v_custody, v_reservation_a, v_order_a, v_intervention_a, v_product,
         v_depot_a, v_location_a, 1, 1, 0, 0, 0, 'PENDIENTE',
         'ci-0041-custody', 'Retiro sintético', v_user, now(), 0);

    v_rejected := FALSE;
    BEGIN
        UPDATE dimension_tech.inventario_custodias
           SET ubicacion_origen_id = v_location_b
         WHERE id = v_custody;
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió cambiar el origen físico de una custodia existente';
    END IF;

    -- La intervención de un movimiento de custodia debe ser la de la custodia,
    -- aunque otra intervención pertenezca a la misma orden.
    v_rejected := FALSE;
    BEGIN
        INSERT INTO dimension_tech.inventario_movimientos
            (id, producto_id, deposito_id, ubicacion_id, custodia_id,
             tipo_movimiento, cantidad, sentido, orden_id, intervencion_id,
             motivo_ajuste, referencia, confirmado_por, confirmado_en, idempotencia)
        VALUES
            ('10000000-0000-4000-8000-000000000086', v_product, v_depot_a,
             v_location_a, v_custody, 'retiro_taller', 1, 'salida',
             v_order_a, v_intervention_a_other, 'Prueba de referencia cruzada',
             'CI-0041', v_user, now(), 'ci-0041-movement-wrong-intervention');
    EXCEPTION WHEN check_violation THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió un movimiento de custodia con otra intervención de la misma orden';
    END IF;

    -- Ambos historiales son append-only, incluso frente a TRUNCATE.
    INSERT INTO dimension_tech.orden_repuestos_historial
        (id, orden_repuesto_id, actor_usuario_id, accion, estado_anterior,
         estado_nuevo, cantidad, motivo, ocurrido_en)
    VALUES
        (v_need_history, v_need_a, v_user, 'CI_TEST', NULL,
         'COMPRA_PENDIENTE', 1, 'Historial sintético', now());

    v_rejected := FALSE;
    BEGIN
        UPDATE dimension_tech.orden_repuestos_historial
           SET motivo = 'No debe modificarse'
         WHERE id = v_need_history;
    EXCEPTION WHEN object_not_in_prerequisite_state THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió modificar el historial de requerimientos';
    END IF;

    v_rejected := FALSE;
    BEGIN
        DELETE FROM dimension_tech.orden_repuestos_historial
         WHERE id = v_need_history;
    EXCEPTION WHEN object_not_in_prerequisite_state THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió eliminar el historial de requerimientos';
    END IF;

    v_rejected := FALSE;
    BEGIN
        EXECUTE 'TRUNCATE dimension_tech.orden_repuestos_historial';
    EXCEPTION WHEN object_not_in_prerequisite_state THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió truncar el historial de requerimientos';
    END IF;

    v_rejected := FALSE;
    BEGIN
        UPDATE dimension_tech.inventario_ubicaciones_historial
           SET motivo = 'No debe modificarse'
         WHERE id = v_location_history;
    EXCEPTION WHEN object_not_in_prerequisite_state THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió modificar el historial de ubicaciones';
    END IF;

    v_rejected := FALSE;
    BEGIN
        DELETE FROM dimension_tech.inventario_ubicaciones_historial
         WHERE id = v_location_history;
    EXCEPTION WHEN object_not_in_prerequisite_state THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió eliminar el historial de ubicaciones';
    END IF;

    v_rejected := FALSE;
    BEGIN
        EXECUTE 'TRUNCATE dimension_tech.inventario_ubicaciones_historial';
    EXCEPTION WHEN object_not_in_prerequisite_state THEN
        v_rejected := TRUE;
    END;
    IF NOT v_rejected THEN
        RAISE EXCEPTION 'Se permitió truncar el historial de ubicaciones';
    END IF;
END
$test$;

ROLLBACK;
