-- DIMENSION TECH — integridad de referencias tipadas (secuencia consolidada).
-- Fixtures sintéticos; todo el escenario termina en ROLLBACK.
BEGIN;

DO $typed_reference_integrity$
DECLARE
  v_org UUID := '40000000-0000-4000-8000-000000000001';
  v_branch UUID := '40000000-0000-4000-8000-000000000002';
  v_person UUID := '40000000-0000-4000-8000-000000000003';
  v_user UUID := '40000000-0000-4000-8000-000000000004';
  v_device UUID := '40000000-0000-4000-8000-000000000005';
  v_client UUID := '40000000-0000-4000-8000-000000000006';
  v_category UUID := '40000000-0000-4000-8000-000000000007';
  v_product UUID := '40000000-0000-4000-8000-000000000008';
  v_task UUID := '40000000-0000-4000-8000-000000000009';
  v_event UUID := '40000000-0000-4000-8000-000000000010';
  v_fk_count INTEGER;
  v_definition TEXT;
  v_column TEXT;
  v_reference_columns TEXT[] := ARRAY[
    'orden_id', 'venta_id', 'tarea_id', 'agenda_evento_id',
    'cliente_id', 'producto_id', 'comprobante_fiscal_id', 'empleado_id'
  ];
  v_rejected BOOLEAN;
BEGIN
  -- Verifica nombre, columna de origen, destino exacto y estado VALIDATED
  -- de las ocho FK de alertas, ocho de notificaciones y tres del outbox.
  WITH expected(source_table, constraint_name, source_column, target_table, target_column) AS (
    VALUES
      ('alertas', 'fk_alertas_orden_id_334', 'orden_id', 'ordenes', 'id'),
      ('alertas', 'fk_alertas_venta_id_335', 'venta_id', 'ventas', 'id'),
      ('alertas', 'fk_alertas_tarea_id_336', 'tarea_id', 'tareas', 'id'),
      ('alertas', 'fk_alertas_agenda_evento_id_337', 'agenda_evento_id', 'agenda_eventos', 'id'),
      ('alertas', 'fk_alertas_cliente_id_338', 'cliente_id', 'clientes', 'id'),
      ('alertas', 'fk_alertas_producto_id_339', 'producto_id', 'productos', 'id'),
      ('alertas', 'fk_alertas_comprobante_fiscal_id_340', 'comprobante_fiscal_id', 'comprobantes_fiscales', 'id'),
      ('alertas', 'fk_alertas_empleado_id_341', 'empleado_id', 'empleados', 'id'),
      ('notificaciones', 'fk_notificaciones_orden_id_344', 'orden_id', 'ordenes', 'id'),
      ('notificaciones', 'fk_notificaciones_venta_id_345', 'venta_id', 'ventas', 'id'),
      ('notificaciones', 'fk_notificaciones_tarea_id_346', 'tarea_id', 'tareas', 'id'),
      ('notificaciones', 'fk_notificaciones_agenda_evento_id_347', 'agenda_evento_id', 'agenda_eventos', 'id'),
      ('notificaciones', 'fk_notificaciones_cliente_id_348', 'cliente_id', 'clientes', 'id'),
      ('notificaciones', 'fk_notificaciones_producto_id_349', 'producto_id', 'productos', 'id'),
      ('notificaciones', 'fk_notificaciones_comprobante_fiscal_id_350', 'comprobante_fiscal_id', 'comprobantes_fiscales', 'id'),
      ('notificaciones', 'fk_notificaciones_empleado_id_351', 'empleado_id', 'empleados', 'id'),
      ('outbox_eventos', 'fk_outbox_eventos_orden_id_410', 'orden_id', 'ordenes', 'id'),
      ('outbox_eventos', 'fk_outbox_eventos_tarea_id_411', 'tarea_id', 'tareas', 'id'),
      ('outbox_eventos', 'fk_outbox_eventos_agenda_evento_id_412', 'agenda_evento_id', 'agenda_eventos', 'id')
  )
  SELECT count(*)
    INTO v_fk_count
    FROM expected e
    JOIN pg_namespace src_ns
      ON src_ns.nspname = 'dimension_tech'
    JOIN pg_class src
      ON src.relnamespace = src_ns.oid
     AND src.relname::text = e.source_table
    JOIN pg_constraint c
      ON c.conrelid = src.oid
     AND c.conname::text = e.constraint_name
     AND c.contype = 'f'
     AND c.convalidated
    JOIN pg_attribute src_col
      ON src_col.attrelid = src.oid
     AND src_col.attnum = c.conkey[1]
     AND src_col.attname::text = e.source_column
    JOIN pg_class dst
      ON dst.oid = c.confrelid
     AND dst.relname::text = e.target_table
    JOIN pg_namespace dst_ns
      ON dst_ns.oid = dst.relnamespace
     AND dst_ns.nspname = 'dimension_tech'
    JOIN pg_attribute dst_col
      ON dst_col.attrelid = dst.oid
     AND dst_col.attnum = c.confkey[1]
     AND dst_col.attname::text = e.target_column
   WHERE array_length(c.conkey, 1) = 1
     AND array_length(c.confkey, 1) = 1;

  IF v_fk_count <> 19 THEN
    RAISE EXCEPTION
      'Las 19 FK tipadas deben apuntar a su tabla/columna de negocio exacta y estar validadas; verificadas: %',
      v_fk_count;
  END IF;

  SELECT pg_get_constraintdef(oid) INTO v_definition
    FROM pg_constraint
   WHERE conrelid = 'dimension_tech.alertas'::regclass
     AND conname = 'ck_alerta_max_un_referente';
  IF v_definition IS NULL OR position('num_nonnulls' IN lower(v_definition)) = 0 THEN
    RAISE EXCEPTION 'Falta el CHECK de referencias tipadas de alertas';
  END IF;
  FOREACH v_column IN ARRAY v_reference_columns LOOP
    IF position(v_column IN lower(v_definition)) = 0 THEN
      RAISE EXCEPTION 'El CHECK de alertas no contempla %', v_column;
    END IF;
  END LOOP;

  SELECT pg_get_constraintdef(oid) INTO v_definition
    FROM pg_constraint
   WHERE conrelid = 'dimension_tech.notificaciones'::regclass
     AND conname = 'ck_notificacion_max_un_referente';
  IF v_definition IS NULL OR position('num_nonnulls' IN lower(v_definition)) = 0 THEN
    RAISE EXCEPTION 'Falta el CHECK de referencias tipadas de notificaciones';
  END IF;
  FOREACH v_column IN ARRAY v_reference_columns LOOP
    IF position(v_column IN lower(v_definition)) = 0 THEN
      RAISE EXCEPTION 'El CHECK de notificaciones no contempla %', v_column;
    END IF;
  END LOOP;

  SELECT pg_get_constraintdef(oid) INTO v_definition
    FROM pg_constraint
   WHERE conrelid = 'dimension_tech.outbox_eventos'::regclass
     AND conname = 'ck_outbox_un_origen';
  IF v_definition IS NULL
     OR position('orden_id' IN lower(v_definition)) = 0
     OR position('tarea_id' IN lower(v_definition)) = 0
     OR position('agenda_evento_id' IN lower(v_definition)) = 0
     OR position('= 1' IN lower(v_definition)) = 0 THEN
    RAISE EXCEPTION 'El CHECK de outbox no exige exactamente una referencia tipada';
  END IF;

  SELECT count(*) INTO v_fk_count
    FROM pg_constraint
   WHERE conrelid = 'dimension_tech.outbox_eventos'::regclass
     AND contype = 'f'
     AND conname IN (
       'fk_outbox_eventos_orden_id_410',
       'fk_outbox_eventos_tarea_id_411',
       'fk_outbox_eventos_agenda_evento_id_412'
     );
  IF v_fk_count <> 3 THEN
    RAISE EXCEPTION 'outbox_eventos debe conservar sus tres FK tipadas; encontradas: %', v_fk_count;
  END IF;

  INSERT INTO dimension_tech.organizaciones
    (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
  VALUES
    (v_org, 'Organización sintética de integridad', 'empresa', 'AR', 'activa', now(), now());

  INSERT INTO dimension_tech.sucursales
    (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria, estado, creada_en, actualizada_en)
  VALUES
    (v_branch, v_org, 'CI-REF', 'Sucursal sintética', 'principal', 'AR',
     'America/Argentina/Buenos_Aires', 'activa', now(), now());

  INSERT INTO dimension_tech.personas
    (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento,
     estado, creado_en, actualizado_en)
  VALUES
    (v_person, 'Usuario', 'Sintético', 'DNI', 'CI-REF-001', 'AR',
     'activo', now(), now());

  INSERT INTO dimension_tech.usuarios
    (id, persona_id, email_login, hash_credencial, estado, mfa_obligatorio,
     credencial_actualizada_en, creado_en)
  VALUES
    (v_user, v_person, 'ci-referencias@example.invalid',
     'HASH-SINTETICO-NO-ES-UNA-CREDENCIAL', 'activo', FALSE, now(), now());

  INSERT INTO dimension_tech.dispositivos_acceso
    (id, usuario_id, identificador_hash, plataforma, confianza, registrado_en)
  VALUES
    (v_device, v_user, decode('00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff', 'hex'),
     'web', 'confiable', now());

  INSERT INTO dimension_tech.clientes
    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito,
     moneda_credito, plazo_credito_dias, requiere_aprobacion_credito, estado,
     creado_en, actualizado_en)
  VALUES
    (v_client, v_person, 'CI-REF-CLI', 'manual', 'particular', 0,
     'ARS', 0, FALSE, 'activo', now(), now());

  INSERT INTO dimension_tech.categorias_productos
    (id, codigo, nombre, orden_visual, activa, creado_en)
  VALUES
    (v_category, 'CI-REF-CAT', 'Categoría sintética', 1, TRUE, now());

  INSERT INTO dimension_tech.productos
    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida,
     controla_stock, permite_stock_negativo, requiere_numero_serie,
     stock_minimo, estado, creado_en, actualizado_en)
  VALUES
    (v_product, 'CI-REF-PROD', 'Producto sintético', v_category, 'repuesto', 'unidad',
     TRUE, FALSE, FALSE, 0, 'activo', now(), now());

  INSERT INTO dimension_tech.tareas
    (id, sucursal_id, titulo, estado, prioridad, creada_por, creado_en)
  VALUES
    (v_task, v_branch, 'Tarea sintética', 'pendiente', 'normal', v_user, now());

  INSERT INTO dimension_tech.agenda_eventos
    (id, sucursal_id, tipo_evento, titulo, inicio_en, fin_en, estado, creado_por, creado_en)
  VALUES
    (v_event, v_branch, 'recordatorio', 'Evento sintético', now(), now() + interval '1 hour',
     'programado', v_user, now());

  INSERT INTO dimension_tech.alertas
    (modulo, tipo, severidad, titulo, estado, creada_en)
  VALUES
    ('ci', 'sistema', 'info', 'Alerta sintética sin entidad', 'pendiente', now());

  INSERT INTO dimension_tech.alertas
    (modulo, tipo, severidad, titulo, producto_id, estado, creada_en)
  VALUES
    ('ci', 'inventario', 'info', 'Alerta sintética con producto', v_product, 'pendiente', now());

  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.alertas
      (modulo, tipo, severidad, titulo, producto_id, estado, creada_en)
    VALUES
      ('ci', 'inventario', 'info', 'Alerta con producto inexistente',
       '40000000-0000-4000-8000-000000000099', 'pendiente', now());
  EXCEPTION WHEN foreign_key_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó una alerta con producto inexistente';
  END IF;

  INSERT INTO dimension_tech.notificaciones
    (usuario_id, tipo, titulo, creada_en)
  VALUES
    (v_user, 'sistema', 'Notificación sintética sin entidad', now());

  INSERT INTO dimension_tech.notificaciones
    (usuario_id, tipo, titulo, cliente_id, creada_en)
  VALUES
    (v_user, 'cliente', 'Notificación sintética con cliente', v_client, now());

  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.notificaciones
      (usuario_id, tipo, titulo, cliente_id, creada_en)
    VALUES
      (v_user, 'cliente', 'Notificación con cliente inexistente',
       '40000000-0000-4000-8000-000000000099', now());
  EXCEPTION WHEN foreign_key_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó una notificación con cliente inexistente';
  END IF;

  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.alertas
      (modulo, tipo, severidad, titulo, cliente_id, producto_id, estado, creada_en)
    VALUES
      ('ci', 'prueba', 'info', 'Alerta con dos entidades', v_client, v_product, 'pendiente', now());
  EXCEPTION WHEN check_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó una alerta con más de una referencia tipada';
  END IF;

  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.notificaciones
      (usuario_id, tipo, titulo, cliente_id, producto_id, creada_en)
    VALUES
      (v_user, 'prueba', 'Notificación con dos entidades', v_client, v_product, now());
  EXCEPTION WHEN check_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó una notificación con más de una referencia tipada';
  END IF;

  INSERT INTO dimension_tech.outbox_eventos
    (dispositivo_id, usuario_id, evento_tipo, tarea_id, clave_idempotencia,
     payload_saneado, creado_en, estado)
  VALUES
    (v_device, v_user, 'borrador_tarea', v_task, 'ci-outbox-valid-001',
     jsonb_build_object('fixture', TRUE), now(), 'pendiente');

  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.outbox_eventos
      (dispositivo_id, usuario_id, evento_tipo, tarea_id, clave_idempotencia,
       payload_saneado, creado_en, estado)
    VALUES
      (v_device, v_user, 'borrador_tarea', '40000000-0000-4000-8000-000000000099',
       'ci-outbox-missing-task-001', jsonb_build_object('fixture', TRUE), now(), 'pendiente');
  EXCEPTION WHEN foreign_key_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó un evento offline con tarea inexistente';
  END IF;

  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.outbox_eventos
      (dispositivo_id, usuario_id, evento_tipo, clave_idempotencia,
       payload_saneado, creado_en, estado)
    VALUES
      (v_device, v_user, 'evento_sin_origen', 'ci-outbox-none-001',
       jsonb_build_object('fixture', TRUE), now(), 'pendiente');
  EXCEPTION WHEN check_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó un evento offline sin referencia tipada';
  END IF;

  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.outbox_eventos
      (dispositivo_id, usuario_id, evento_tipo, tarea_id, agenda_evento_id,
       clave_idempotencia, payload_saneado, creado_en, estado)
    VALUES
      (v_device, v_user, 'evento_con_dos_origenes', v_task, v_event,
       'ci-outbox-multiple-001', jsonb_build_object('fixture', TRUE), now(), 'pendiente');
  EXCEPTION WHEN check_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó un evento offline con más de una referencia tipada';
  END IF;
END $typed_reference_integrity$;

ROLLBACK;

-- Verifica que el ROLLBACK haya eliminado todos los fixtures sintéticos.
DO $rollback_check$
BEGIN
  IF EXISTS (SELECT 1 FROM dimension_tech.organizaciones
              WHERE id = '40000000-0000-4000-8000-000000000001') THEN
    RAISE EXCEPTION 'El fixture de organización sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.sucursales
              WHERE id = '40000000-0000-4000-8000-000000000002') THEN
    RAISE EXCEPTION 'El fixture de sucursal sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.personas
              WHERE id = '40000000-0000-4000-8000-000000000003') THEN
    RAISE EXCEPTION 'El fixture de persona sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.usuarios
              WHERE id = '40000000-0000-4000-8000-000000000004') THEN
    RAISE EXCEPTION 'El fixture de usuario sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.dispositivos_acceso
              WHERE id = '40000000-0000-4000-8000-000000000005') THEN
    RAISE EXCEPTION 'El fixture de dispositivo sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.clientes
              WHERE id = '40000000-0000-4000-8000-000000000006') THEN
    RAISE EXCEPTION 'El fixture de cliente sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.categorias_productos
              WHERE id = '40000000-0000-4000-8000-000000000007') THEN
    RAISE EXCEPTION 'El fixture de categoría sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.productos
              WHERE id = '40000000-0000-4000-8000-000000000008') THEN
    RAISE EXCEPTION 'El fixture de producto sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.tareas
              WHERE id = '40000000-0000-4000-8000-000000000009') THEN
    RAISE EXCEPTION 'El fixture de tarea sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.agenda_eventos
              WHERE id = '40000000-0000-4000-8000-000000000010') THEN
    RAISE EXCEPTION 'El fixture de agenda sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.alertas
              WHERE titulo IN ('Alerta sintética sin entidad', 'Alerta sintética con producto')) THEN
    RAISE EXCEPTION 'Una alerta sintética sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.notificaciones
              WHERE titulo IN ('Notificación sintética sin entidad', 'Notificación sintética con cliente')) THEN
    RAISE EXCEPTION 'Una notificación sintética sobrevivió al ROLLBACK';
  END IF;
  IF EXISTS (SELECT 1 FROM dimension_tech.outbox_eventos
              WHERE clave_idempotencia IN (
                'ci-outbox-valid-001', 'ci-outbox-none-001',
                'ci-outbox-multiple-001', 'ci-outbox-missing-task-001'
              )) THEN
    RAISE EXCEPTION 'Un evento offline sintético sobrevivió al ROLLBACK';
  END IF;
END $rollback_check$;
