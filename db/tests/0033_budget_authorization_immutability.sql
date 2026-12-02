-- DIMENSION TECH — inmutabilidad de versiones de presupuesto con respuesta registrada.
-- Fixtures sintéticos; las modificaciones permitidas/rechazadas se aíslan con subtransacciones.
-- Todo el escenario termina en ROLLBACK.
BEGIN;

DO $$
DECLARE
  v_prefix TEXT := replace(gen_random_uuid()::text, '-', '');
  v_org UUID := gen_random_uuid();
  v_branch UUID := gen_random_uuid();
  v_person_user UUID := gen_random_uuid();
  v_user UUID := gen_random_uuid();
  v_person_client UUID := gen_random_uuid();
  v_client UUID := gen_random_uuid();
  v_device_type UUID := gen_random_uuid();
  v_brand UUID := gen_random_uuid();
  v_model UUID := gen_random_uuid();
  v_device UUID := gen_random_uuid();
  v_order_state UUID := gen_random_uuid();
  v_order UUID := gen_random_uuid();
  v_tariff UUID := gen_random_uuid();
  v_tariff_version UUID := gen_random_uuid();
  v_tariff_detail UUID := gen_random_uuid();
  v_budget UUID := gen_random_uuid();
  v_version_1 UUID := gen_random_uuid();
  v_detail_1 UUID := gen_random_uuid();
  v_authorization_1 UUID := gen_random_uuid();
  v_version_2 UUID := gen_random_uuid();
  v_detail_2 UUID := gen_random_uuid();
  v_authorization_2 UUID := gen_random_uuid();
  v_rejected BOOLEAN;
  v_count INTEGER;
BEGIN
  SELECT count(*) INTO v_count
    FROM pg_trigger t
    JOIN pg_class c ON c.oid = t.tgrelid
    JOIN pg_namespace n ON n.oid = c.relnamespace
   WHERE n.nspname = 'dimension_tech'
     AND c.relname = 'autorizaciones_presupuesto'
     AND t.tgname = 'trg_autorizacion_presupuesto_bloquear_version'
     AND NOT t.tgisinternal;
  IF v_count <> 1 THEN
    RAISE EXCEPTION 'Falta el bloqueo de fila que serializa la respuesta con la edición de versión';
  END IF;
  INSERT INTO dimension_tech.organizaciones
    (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
  VALUES
    (v_org, 'Organización sintética de presupuestos ' || substr(v_prefix, 1, 8),
     'empresa', 'AR', 'activa', now(), now());

  INSERT INTO dimension_tech.sucursales
    (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
     estado, creada_en, actualizada_en)
  VALUES
    (v_branch, v_org, 'BUD-' || substr(v_prefix, 1, 8),
     'Sucursal sintética de presupuestos', 'principal', 'AR',
     'America/Argentina/Buenos_Aires', 'activa', now(), now());

  INSERT INTO dimension_tech.personas
    (id, nombres, apellidos, tipo_documento, numero_documento,
     pais_documento, estado, creado_en, actualizado_en)
  VALUES
    (v_person_user, 'Usuario', 'Sintético Presupuestos', 'DNI',
     'BU' || substr(v_prefix, 1, 12), 'AR', 'activo', now(), now());

  INSERT INTO dimension_tech.usuarios
    (id, persona_id, email_login, hash_credencial, estado,
     mfa_obligatorio, credencial_actualizada_en, creado_en)
  VALUES
    (v_user, v_person_user, 'budget-' || substr(v_prefix, 1, 20) || '@example.invalid',
     'HASH-SINTETICO-NO-ES-CREDENCIAL', 'activo', FALSE, now(), now());

  INSERT INTO dimension_tech.personas
    (id, nombres, apellidos, tipo_documento, numero_documento,
     pais_documento, estado, creado_en, actualizado_en)
  VALUES
    (v_person_client, 'Cliente', 'Sintético Presupuestos', 'DNI',
     'BC' || substr(v_prefix, 1, 12), 'AR', 'activo', now(), now());

  INSERT INTO dimension_tech.clientes
    (id, persona_id, codigo_cliente, origen_alta, categoria,
     limite_credito, moneda_credito, plazo_credito_dias,
     requiere_aprobacion_credito, estado, creado_en, actualizado_en)
  VALUES
    (v_client, v_person_client, 'BC-' || substr(v_prefix, 1, 12),
     'manual', 'particular', 0, 'ARS', 0, FALSE, 'activo', now(), now());

  INSERT INTO dimension_tech.tipos_equipo (id, codigo, nombre, requiere_imei, estado)
  VALUES (v_device_type, 'BT-' || substr(v_prefix, 1, 10), 'Teléfono fixture', FALSE, 'activo');

  INSERT INTO dimension_tech.marcas (id, nombre, estado, creado_en)
  VALUES (v_brand, 'Marca fixture ' || substr(v_prefix, 1, 8), 'activa', now());

  INSERT INTO dimension_tech.modelos (id, marca_id, nombre, estado, creado_en)
  VALUES (v_model, v_brand, 'Modelo fixture ' || substr(v_prefix, 1, 8), 'activo', now());

  INSERT INTO dimension_tech.equipos
    (id, tipo_equipo_id, marca_id, modelo_id, creado_en, actualizado_en)
  VALUES (v_device, v_device_type, v_brand, v_model, now(), now());

  INSERT INTO dimension_tech.estados_orden
    (id, codigo, nombre, orden_visual, es_final, activo)
  VALUES (v_order_state, 'BUD-' || substr(v_prefix, 1, 10),
          'Recibida fixture', 1, FALSE, TRUE);

  INSERT INTO dimension_tech.ordenes
    (id, numero_orden, secuencia_anual, anio, sucursal_id,
     cliente_id, equipo_id, estado_orden_id, prioridad, canal_ingreso,
     fecha_recepcion, creado_por, creado_en, actualizado_en)
  VALUES
    (v_order, 'BUD-' || substr(v_prefix, 1, 16), 1, 2099, v_branch,
     v_client, v_device, v_order_state, 'normal', 'mostrador',
     now(), v_user, now(), now());

  INSERT INTO dimension_tech.tarifas
    (id, codigo, nombre, descripcion, es_predeterminada, activa, creada_por, creada_en)
  VALUES
    (v_tariff, 'BUD-' || substr(v_prefix, 1, 12),
     'Tarifa fixture de presupuestos', 'Fixture sintético de CI',
     FALSE, TRUE, v_user, now());

  INSERT INTO dimension_tech.tarifas_versiones
    (id, tarifa_id, moneda, formula_tipo, formula_config,
     vigente_desde, vigente_hasta, creada_por, creada_en, motivo)
  VALUES
    (v_tariff_version, v_tariff, 'ARS', 'IMPORTE_DIRECTO', '{}'::jsonb,
     now() - interval '1 day', now() + interval '1 day',
     v_user, now(), 'Fixture de inmutabilidad de presupuesto');

  INSERT INTO dimension_tech.tarifas_detalles
    (id, tarifa_version_id, codigo_trabajo, descripcion, importe, activo)
  VALUES
    (v_tariff_detail, v_tariff_version, 'BUD-' || substr(v_prefix, 1, 12),
     'Mano de obra fixture', 100.00, TRUE);

  INSERT INTO dimension_tech.presupuestos
    (id, orden_id, numero_presupuesto, estado, creado_por, creado_en)
  VALUES
    (v_budget, v_order, 'P-BUD-' || substr(v_prefix, 1, 12),
     'BORRADOR', v_user, now());

  INSERT INTO dimension_tech.presupuesto_versiones
    (id, presupuesto_id, numero_version, tarifa_version_id, moneda,
     subtotal_repuestos, subtotal_mano_obra, descuentos, impuestos, total,
     vigencia_hasta, condiciones, snapshot_costos_precios, creada_por, creada_en)
  VALUES
    (v_version_1, v_budget, 1, v_tariff_version, 'ARS',
     0, 100, 0, 0, 100, now() + interval '1 day',
     'Condiciones fixture v1', '{}'::jsonb, v_user, now());

  INSERT INTO dimension_tech.presupuesto_detalles
    (id, presupuesto_version_id, tipo_detalle, producto_id, tarifa_detalle_id,
     descripcion_snapshot, cantidad, costo_unitario_snapshot, precio_unitario,
     subtotal, garantia_dias, orden_visual)
  VALUES
    (v_detail_1, v_version_1, 'MANO_OBRA', NULL, v_tariff_detail,
     'Trabajo fixture v1', 1, NULL, 100, 100, NULL, 1);

  UPDATE dimension_tech.presupuestos
     SET version_actual_id = v_version_1, estado = 'PENDIENTE'
   WHERE id = v_budget;

  -- Antes de la respuesta, la versión todavía puede corregirse.
  UPDATE dimension_tech.presupuesto_versiones
     SET condiciones = 'Condiciones corregidas antes de responder'
   WHERE id = v_version_1;
  UPDATE dimension_tech.presupuesto_detalles
     SET descripcion_snapshot = 'Trabajo corregido antes de responder'
   WHERE id = v_detail_1;

  INSERT INTO dimension_tech.autorizaciones_presupuesto
    (id, presupuesto_version_id, cliente_id, resultado, canal, respondido_en, registrado_por)
  VALUES
    (v_authorization_1, v_version_1, v_client, 'AUTORIZADO', 'PRESENCIAL', now(), v_user);

  v_rejected := FALSE;
  BEGIN
    UPDATE dimension_tech.presupuesto_versiones SET total = 120 WHERE id = v_version_1;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se modificó una versión de presupuesto autorizada'; END IF;

  v_rejected := FALSE;
  BEGIN
    DELETE FROM dimension_tech.presupuesto_versiones WHERE id = v_version_1;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se eliminó una versión de presupuesto autorizada'; END IF;

  v_rejected := FALSE;
  BEGIN
    UPDATE dimension_tech.presupuesto_detalles
       SET descripcion_snapshot = 'Edición no permitida'
     WHERE id = v_detail_1;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se modificó un renglón de presupuesto autorizado'; END IF;

  v_rejected := FALSE;
  BEGIN
    DELETE FROM dimension_tech.presupuesto_detalles WHERE id = v_detail_1;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se eliminó un renglón de presupuesto autorizado'; END IF;

  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.presupuesto_detalles
      (id, presupuesto_version_id, tipo_detalle, producto_id, tarifa_detalle_id,
       descripcion_snapshot, cantidad, costo_unitario_snapshot, precio_unitario,
       subtotal, garantia_dias, orden_visual)
    VALUES
      (gen_random_uuid(), v_version_1, 'MANO_OBRA', NULL, v_tariff_detail,
       'Renglón agregado después de autorizar', 1, NULL, 100, 100, NULL, 2);
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se agregó un renglón a una versión autorizada'; END IF;

  v_rejected := FALSE;
  BEGIN
    UPDATE dimension_tech.autorizaciones_presupuesto
       SET resultado = 'RECHAZADO'
     WHERE id = v_authorization_1;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se modificó una respuesta de autorización'; END IF;

  v_rejected := FALSE;
  BEGIN
    DELETE FROM dimension_tech.autorizaciones_presupuesto WHERE id = v_authorization_1;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se eliminó una respuesta de autorización'; END IF;

  v_rejected := FALSE;
  BEGIN
    TRUNCATE TABLE dimension_tech.autorizaciones_presupuesto;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se truncó el historial de autorizaciones'; END IF;

  v_rejected := FALSE;
  BEGIN
    TRUNCATE TABLE dimension_tech.presupuesto_detalles;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se truncaron los renglones de presupuesto'; END IF;

  v_rejected := FALSE;
  BEGIN
    TRUNCATE TABLE dimension_tech.presupuesto_versiones CASCADE;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se truncó el historial de versiones de presupuesto'; END IF;

  SELECT count(*) INTO v_count
    FROM dimension_tech.autorizaciones_presupuesto
   WHERE id = v_authorization_1;
  IF v_count <> 1 THEN RAISE EXCEPTION 'La respuesta original no se conservó tras los rechazos'; END IF;

  -- Crear una versión nueva sigue permitido; su contenido es editable hasta recibir respuesta.
  INSERT INTO dimension_tech.presupuesto_versiones
    (id, presupuesto_id, numero_version, tarifa_version_id, moneda,
     subtotal_repuestos, subtotal_mano_obra, descuentos, impuestos, total,
     vigencia_hasta, condiciones, snapshot_costos_precios, creada_por, creada_en)
  VALUES
    (v_version_2, v_budget, 2, v_tariff_version, 'ARS',
     0, 100, 0, 0, 100, now() + interval '1 day',
     'Condiciones fixture v2', '{}'::jsonb, v_user, now());

  UPDATE dimension_tech.presupuestos
     SET version_actual_id = v_version_2, estado = 'PENDIENTE'
   WHERE id = v_budget;

  INSERT INTO dimension_tech.presupuesto_detalles
    (id, presupuesto_version_id, tipo_detalle, producto_id, tarifa_detalle_id,
     descripcion_snapshot, cantidad, costo_unitario_snapshot, precio_unitario,
     subtotal, garantia_dias, orden_visual)
  VALUES
    (v_detail_2, v_version_2, 'MANO_OBRA', NULL, v_tariff_detail,
     'Trabajo fixture v2', 1, NULL, 100, 100, NULL, 1);

  UPDATE dimension_tech.presupuesto_versiones
     SET condiciones = 'Condiciones v2 corregidas antes de responder'
   WHERE id = v_version_2;
  UPDATE dimension_tech.presupuesto_detalles
     SET descripcion_snapshot = 'Trabajo v2 corregido antes de responder'
   WHERE id = v_detail_2;

  INSERT INTO dimension_tech.autorizaciones_presupuesto
    (id, presupuesto_version_id, cliente_id, resultado, canal, respondido_en, registrado_por)
  VALUES
    (v_authorization_2, v_version_2, v_client, 'RECHAZADO', 'PRESENCIAL', now(), v_user);

  v_rejected := FALSE;
  BEGIN
    UPDATE dimension_tech.presupuesto_versiones
       SET condiciones = 'No permitido después del rechazo'
     WHERE id = v_version_2;
  EXCEPTION WHEN object_not_in_prerequisite_state THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN RAISE EXCEPTION 'Se modificó una versión de presupuesto rechazada'; END IF;
END $$;

ROLLBACK;
