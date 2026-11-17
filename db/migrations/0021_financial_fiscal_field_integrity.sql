-- Integridad de cantidades e importes según reglas explícitas del diccionario.
-- No fija impuestos, redondeos, tipos de cambio comerciales ni límites entre documentos.
BEGIN;

ALTER TABLE dimension_tech.solicitudes_compra_detalles
  ADD CONSTRAINT ck_solicitudes_compra_detalles_cantidades
  CHECK (cantidad_solicitada > 0 AND (cantidad_aprobada IS NULL OR cantidad_aprobada >= 0));

ALTER TABLE dimension_tech.ordenes_compra
  ADD CONSTRAINT ck_ordenes_compra_importes_no_negativos
  CHECK (subtotal >= 0 AND impuestos >= 0 AND envio >= 0 AND total >= 0);

ALTER TABLE dimension_tech.ordenes_compra_detalles
  ADD CONSTRAINT ck_ordenes_compra_detalles_importes_cantidades
  CHECK (
    cantidad_pedida > 0
    AND cantidad_cancelada >= 0
    AND costo_unitario >= 0
    AND descuento_unitario >= 0
    AND impuesto_unitario >= 0
    AND subtotal >= 0
  );

ALTER TABLE dimension_tech.compras_recepciones_detalles
  ADD CONSTRAINT ck_compras_recepciones_detalles_cantidades_costos
  CHECK (
    cantidad_esperada > 0
    AND cantidad_recibida >= 0
    AND cantidad_aceptada >= 0
    AND cantidad_rechazada >= 0
    AND costo_unitario_snapshot >= 0
  );

ALTER TABLE dimension_tech.proveedor_facturas
  ADD CONSTRAINT ck_proveedor_facturas_importes_no_negativos
  CHECK (neto >= 0 AND impuestos >= 0 AND total >= 0);

ALTER TABLE dimension_tech.ventas
  ADD CONSTRAINT ck_ventas_importes_no_negativos
  CHECK (subtotal >= 0 AND descuentos >= 0 AND impuestos >= 0 AND total >= 0);

ALTER TABLE dimension_tech.ventas_detalles
  ADD CONSTRAINT ck_ventas_detalles_importes_cantidades
  CHECK (
    cantidad > 0
    AND costo_unitario_snapshot >= 0
    AND precio_unitario >= 0
    AND descuento_unitario >= 0
    AND impuesto_unitario >= 0
    AND subtotal >= 0
  );

ALTER TABLE dimension_tech.promociones
  ADD CONSTRAINT ck_promociones_valor_usos_moneda
  CHECK (
    valor >= 0
    AND (usos_maximos IS NULL OR usos_maximos >= 1)
    AND (tipo <> 'importe_fijo' OR NULLIF(btrim(moneda), '') IS NOT NULL)
  );

ALTER TABLE dimension_tech.ventas_devoluciones_detalles
  ADD CONSTRAINT ck_ventas_devoluciones_detalles_cantidad_importe
  CHECK (cantidad > 0 AND importe_reintegrado >= 0);

ALTER TABLE dimension_tech.caja_sesiones
  ADD CONSTRAINT ck_caja_sesiones_fondo_inicial_no_negativo
  CHECK (fondo_inicial >= 0);

ALTER TABLE dimension_tech.caja_cierres
  ADD CONSTRAINT ck_caja_cierres_diferencia_requiere_motivo
  CHECK (diferencia = 0 OR NULLIF(btrim(motivo_diferencia), '') IS NOT NULL);

ALTER TABLE dimension_tech.gastos
  ADD CONSTRAINT ck_gastos_importe_positivo
  CHECK (importe > 0);

ALTER TABLE dimension_tech.tipos_cambio
  ADD CONSTRAINT ck_tipos_cambio_tasa_override
  CHECK (tasa > 0 AND (NOT es_override OR NULLIF(btrim(motivo_override), '') IS NOT NULL));

ALTER TABLE dimension_tech.puntos_venta_fiscales
  ADD CONSTRAINT ck_puntos_venta_fiscales_numero_positivo
  CHECK (numero_punto_venta > 0);

ALTER TABLE dimension_tech.comprobantes_fiscales
  ADD CONSTRAINT ck_comprobantes_fiscales_importes_tipo_cambio
  CHECK (
    neto >= 0
    AND exento >= 0
    AND no_gravado >= 0
    AND impuestos >= 0
    AND total >= 0
    AND (tipo_cambio IS NULL OR tipo_cambio > 0)
  );

ALTER TABLE dimension_tech.comprobantes_fiscales_detalles
  ADD CONSTRAINT ck_comprobantes_fiscales_detalles_cantidad_importes
  CHECK (
    cantidad > 0
    AND precio_unitario >= 0
    AND bonificacion >= 0
    AND importe_iva >= 0
  );

ALTER TABLE dimension_tech.solicitudes_fiscales
  ADD CONSTRAINT ck_solicitudes_fiscales_numero_intento_positivo
  CHECK (numero_intento >= 1);

ALTER TABLE dimension_tech.archivos
  ADD CONSTRAINT ck_archivos_tamano_no_negativo
  CHECK (tamano_bytes >= 0);

ALTER TABLE dimension_tech.copias_seguridad
  ADD CONSTRAINT ck_copias_seguridad_tamano_no_negativo
  CHECK (tamano_bytes >= 0);

ALTER TABLE dimension_tech.pruebas_restauracion
  ADD CONSTRAINT ck_pruebas_restauracion_tiempos_no_negativos
  CHECK (
    (rto_minutos IS NULL OR rto_minutos >= 0)
    AND (rpo_minutos IS NULL OR rpo_minutos >= 0)
  );

ALTER TABLE dimension_tech.ventas_descuentos
  ADD CONSTRAINT ck_ventas_descuentos_importe_motivo
  CHECK (importe >= 0 AND (tipo <> 'manual' OR NULLIF(btrim(motivo), '') IS NOT NULL));

COMMIT;
