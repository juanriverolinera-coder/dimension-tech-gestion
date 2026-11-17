-- DIMENSION TECH — checks de cantidades/importes de compras, ventas, caja y fiscalidad.
-- Verifica constraints instalados y casos de borde; todo termina en ROLLBACK.
BEGIN;

DO $$
DECLARE
  v_expected RECORD;
  v_definition TEXT;
  v_column TEXT;
  v_rejected BOOLEAN;
BEGIN
  FOR v_expected IN
    SELECT * FROM (VALUES
      ('dimension_tech.solicitudes_compra_detalles'::regclass, 'ck_solicitudes_compra_detalles_cantidades', ARRAY['cantidad_solicitada','cantidad_aprobada']::text[]),
      ('dimension_tech.ordenes_compra'::regclass, 'ck_ordenes_compra_importes_no_negativos', ARRAY['subtotal','impuestos','envio','total']::text[]),
      ('dimension_tech.ordenes_compra_detalles'::regclass, 'ck_ordenes_compra_detalles_importes_cantidades', ARRAY['cantidad_pedida','cantidad_cancelada','costo_unitario','descuento_unitario','impuesto_unitario','subtotal']::text[]),
      ('dimension_tech.compras_recepciones_detalles'::regclass, 'ck_compras_recepciones_detalles_cantidades_costos', ARRAY['cantidad_esperada','cantidad_recibida','cantidad_aceptada','cantidad_rechazada','costo_unitario_snapshot']::text[]),
      ('dimension_tech.proveedor_facturas'::regclass, 'ck_proveedor_facturas_importes_no_negativos', ARRAY['neto','impuestos','total']::text[]),
      ('dimension_tech.ventas'::regclass, 'ck_ventas_importes_no_negativos', ARRAY['subtotal','descuentos','impuestos','total']::text[]),
      ('dimension_tech.ventas_detalles'::regclass, 'ck_ventas_detalles_importes_cantidades', ARRAY['cantidad','costo_unitario_snapshot','precio_unitario','descuento_unitario','impuesto_unitario','subtotal']::text[]),
      ('dimension_tech.promociones'::regclass, 'ck_promociones_valor_usos_moneda', ARRAY['valor','usos_maximos','importe_fijo','moneda']::text[]),
      ('dimension_tech.ventas_descuentos'::regclass, 'ck_ventas_descuentos_importe_motivo', ARRAY['importe','manual','motivo']::text[]),
      ('dimension_tech.ventas_devoluciones_detalles'::regclass, 'ck_ventas_devoluciones_detalles_cantidad_importe', ARRAY['cantidad','importe_reintegrado']::text[]),
      ('dimension_tech.caja_sesiones'::regclass, 'ck_caja_sesiones_fondo_inicial_no_negativo', ARRAY['fondo_inicial']::text[]),
      ('dimension_tech.caja_cierres'::regclass, 'ck_caja_cierres_diferencia_requiere_motivo', ARRAY['diferencia','motivo_diferencia']::text[]),
      ('dimension_tech.gastos'::regclass, 'ck_gastos_importe_positivo', ARRAY['importe']::text[]),
      ('dimension_tech.tipos_cambio'::regclass, 'ck_tipos_cambio_tasa_override', ARRAY['tasa','es_override','motivo_override']::text[]),
      ('dimension_tech.puntos_venta_fiscales'::regclass, 'ck_puntos_venta_fiscales_numero_positivo', ARRAY['numero_punto_venta']::text[]),
      ('dimension_tech.comprobantes_fiscales'::regclass, 'ck_comprobantes_fiscales_importes_tipo_cambio', ARRAY['neto','exento','no_gravado','impuestos','total','tipo_cambio']::text[]),
      ('dimension_tech.comprobantes_fiscales_detalles'::regclass, 'ck_comprobantes_fiscales_detalles_cantidad_importes', ARRAY['cantidad','precio_unitario','bonificacion','importe_iva']::text[]),
      ('dimension_tech.solicitudes_fiscales'::regclass, 'ck_solicitudes_fiscales_numero_intento_positivo', ARRAY['numero_intento']::text[]),
      ('dimension_tech.archivos'::regclass, 'ck_archivos_tamano_no_negativo', ARRAY['tamano_bytes']::text[]),
      ('dimension_tech.copias_seguridad'::regclass, 'ck_copias_seguridad_tamano_no_negativo', ARRAY['tamano_bytes']::text[]),
      ('dimension_tech.pruebas_restauracion'::regclass, 'ck_pruebas_restauracion_tiempos_no_negativos', ARRAY['rto_minutos','rpo_minutos']::text[])
    ) AS expected(table_oid, constraint_name, required_columns)
  LOOP
    SELECT pg_get_constraintdef(oid) INTO v_definition
      FROM pg_constraint
     WHERE conrelid = v_expected.table_oid
       AND contype = 'c'
       AND conname = v_expected.constraint_name;
    IF v_definition IS NULL THEN
      RAISE EXCEPTION 'Falta el CHECK % en %', v_expected.constraint_name, v_expected.table_oid;
    END IF;
    FOREACH v_column IN ARRAY v_expected.required_columns LOOP
      IF position(v_column IN lower(v_definition)) = 0 THEN
        RAISE EXCEPTION 'El CHECK % no contempla %', v_expected.constraint_name, v_column;
      END IF;
    END LOOP;
  END LOOP;

  -- Tipos de cambio: la tasa debe ser positiva.
  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.tipos_cambio
      (moneda_origen, moneda_destino, tasa, fuente, fecha_vigencia,
       consultado_en, es_override)
    VALUES ('ARS', 'USD', 0, 'ci_sintetica', current_date, now(), FALSE);
  EXCEPTION WHEN check_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó una tasa de cambio no positiva';
  END IF;

  -- Una tasa manual exige motivo no vacío.
  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.tipos_cambio
      (moneda_origen, moneda_destino, tasa, fuente, fecha_vigencia,
       consultado_en, es_override, motivo_override)
    VALUES ('ARS', 'BRL', 1, 'ci_sintetica', current_date, now(), TRUE, '   ');
  EXCEPTION WHEN check_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó un override de tipo de cambio sin motivo';
  END IF;

  -- Los tamaños cero son válidos; los negativos no.
  v_rejected := FALSE;
  BEGIN
    INSERT INTO dimension_tech.copias_seguridad
      (tipo, ubicacion_referencia, checksum_sha256, cifrada, tamano_bytes,
       iniciada_en, estado)
    VALUES ('manual', 'ci://fixture-negativo', repeat('a', 64), TRUE, -1, now(), 'iniciada');
  EXCEPTION WHEN check_violation THEN
    v_rejected := TRUE;
  END;
  IF NOT v_rejected THEN
    RAISE EXCEPTION 'Se aceptó un tamaño negativo de copia de seguridad';
  END IF;

  INSERT INTO dimension_tech.copias_seguridad
    (tipo, ubicacion_referencia, checksum_sha256, cifrada, tamano_bytes,
     iniciada_en, estado)
  VALUES ('manual', 'ci://fixture-cero', repeat('b', 64), TRUE, 0, now(), 'iniciada');
END $$;

ROLLBACK;
