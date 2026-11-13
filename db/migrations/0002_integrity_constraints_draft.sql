-- DIMENSION TECH — constraints estructurales iniciales
-- BORRADOR: revisar con responsable técnico y validar con datos sintéticos antes de producción.
-- Complementa 0001_initial_schema_draft.sql. Debe ejecutarse después de 0001.

BEGIN;
ALTER TABLE dimension_tech.clientes ADD CONSTRAINT ck_clientes_persona_o_organizacion CHECK (num_nonnulls(persona_id, organizacion_id) = 1);
ALTER TABLE dimension_tech.clientes ADD CONSTRAINT ck_clientes_credito_no_negativo CHECK (limite_credito >= 0 AND plazo_credito_dias >= 0);
ALTER TABLE dimension_tech.proveedores ADD CONSTRAINT ck_proveedores_persona_o_organizacion CHECK (num_nonnulls(persona_id, organizacion_id) = 1);
ALTER TABLE dimension_tech.proveedores ADD CONSTRAINT ck_proveedores_plazo_pago CHECK (plazo_pago_dias IS NULL OR plazo_pago_dias >= 0);
ALTER TABLE dimension_tech.proveedor_contactos ADD CONSTRAINT ck_proveedor_contacto_identificado CHECK (persona_id IS NOT NULL OR NULLIF(btrim(nombre_contacto), '') IS NOT NULL);
ALTER TABLE dimension_tech.personas_vinculadas ADD CONSTRAINT ck_persona_vinculada_titular_xor CHECK (num_nonnulls(persona_titular_id, organizacion_titular_id) = 1);
ALTER TABLE dimension_tech.autorizaciones ADD CONSTRAINT ck_autorizacion_titular_xor CHECK (num_nonnulls(persona_titular_id, organizacion_titular_id) = 1);
ALTER TABLE dimension_tech.autorizaciones ADD CONSTRAINT ck_autorizacion_vigencia CHECK (valido_hasta IS NULL OR valido_hasta >= valido_desde);
ALTER TABLE dimension_tech.equipos ADD CONSTRAINT ck_equipo_modelo_o_texto CHECK (modelo_id IS NOT NULL OR NULLIF(btrim(fabricante_modelo_texto), '') IS NOT NULL);
ALTER TABLE dimension_tech.ordenes ADD CONSTRAINT ck_orden_secuencia_positiva CHECK (secuencia_anual > 0 AND anio BETWEEN 2000 AND 9999);
ALTER TABLE dimension_tech.orden_secuencias ADD CONSTRAINT ck_orden_secuencia_no_negativa CHECK (ultimo_numero >= 0);
ALTER TABLE dimension_tech.presupuesto_versiones ADD CONSTRAINT ck_presupuesto_version_positiva CHECK (numero_version >= 1 AND total >= 0);
ALTER TABLE dimension_tech.inventario_existencias ADD CONSTRAINT ck_existencias_no_negativas CHECK (cantidad_fisica >= 0 AND cantidad_reservada >= 0 AND cantidad_bloqueada >= 0 AND cantidad_disponible >= 0 AND cantidad_disponible = cantidad_fisica - cantidad_reservada - cantidad_bloqueada);
ALTER TABLE dimension_tech.inventario_movimientos ADD CONSTRAINT ck_movimiento_inventario_cantidad_sentido CHECK (cantidad > 0 AND sentido IN ('entrada','salida'));
ALTER TABLE dimension_tech.inventario_movimientos ADD CONSTRAINT ck_movimiento_inventario_un_origen CHECK (num_nonnulls(orden_id, venta_detalle_id, compra_recepcion_detalle_id, inventario_devolucion_id) <= 1);
ALTER TABLE dimension_tech.inventario_reservas ADD CONSTRAINT ck_reserva_inventario_origen_xor CHECK (num_nonnulls(orden_id, venta_id) = 1 AND cantidad > 0);
ALTER TABLE dimension_tech.tareas ADD CONSTRAINT ck_tarea_un_origen CHECK (num_nonnulls(orden_id, venta_id, orden_compra_id) <= 1);
ALTER TABLE dimension_tech.alertas ADD CONSTRAINT ck_alerta_max_un_referente CHECK (num_nonnulls(orden_id, venta_id, tarea_id, agenda_evento_id, cliente_id, producto_id, comprobante_fiscal_id, empleado_id) <= 1);
ALTER TABLE dimension_tech.notificaciones ADD CONSTRAINT ck_notificacion_max_un_referente CHECK (num_nonnulls(orden_id, venta_id, tarea_id, agenda_evento_id, cliente_id, producto_id, comprobante_fiscal_id, empleado_id) <= 1);
ALTER TABLE dimension_tech.outbox_eventos ADD CONSTRAINT ck_outbox_un_origen CHECK (num_nonnulls(orden_id, tarea_id, agenda_evento_id) = 1);
ALTER TABLE dimension_tech.documentos_cuenta_corriente ADD CONSTRAINT ck_documento_cc_tercero_y_origen CHECK (((tipo IN ('deuda_cliente','credito_cliente') AND cliente_id IS NOT NULL AND proveedor_id IS NULL AND proveedor_factura_id IS NULL AND num_nonnulls(venta_id, orden_id, documento_relacionado_id) = 1) OR (tipo IN ('deuda_proveedor','credito_proveedor') AND proveedor_id IS NOT NULL AND cliente_id IS NULL AND venta_id IS NULL AND orden_id IS NULL AND num_nonnulls(proveedor_factura_id, documento_relacionado_id) = 1)) AND importe_original > 0);
ALTER TABLE dimension_tech.pagos_aplicaciones ADD CONSTRAINT ck_aplicacion_pago_importes CHECK (importe_aplicado_pago > 0 AND importe_aplicado_documento > 0 AND ((moneda_pago = moneda_documento AND importe_aplicado_pago = importe_aplicado_documento AND COALESCE(tipo_cambio_snapshot, 1) = 1) OR (moneda_pago <> moneda_documento AND tipo_cambio_snapshot > 0)));
ALTER TABLE dimension_tech.operaciones_pago ADD CONSTRAINT ck_operacion_pago_importe_ambiente CHECK (importe > 0 AND ambiente IN ('prueba','produccion'));
ALTER TABLE dimension_tech.tesoreria_movimientos ADD CONSTRAINT ck_tesoreria_movimiento_importe_sentido CHECK (importe > 0 AND sentido IN ('ingreso','egreso'));
ALTER TABLE dimension_tech.terminal_operaciones ADD CONSTRAINT ck_terminal_operacion_importe_ambiente CHECK (importe > 0 AND ambiente IN ('prueba','produccion'));
ALTER TABLE dimension_tech.transferencias_tesoreria ADD CONSTRAINT ck_transferencia_importes_cuentas CHECK (cuenta_origen_id <> cuenta_destino_id AND importe_origen > 0 AND importe_destino > 0 AND ((moneda_origen = moneda_destino AND importe_origen = importe_destino) OR (moneda_origen <> moneda_destino AND tipo_cambio_id IS NOT NULL)));
ALTER TABLE dimension_tech.webhook_eventos ADD CONSTRAINT ck_webhook_intentos_no_negativos CHECK (intentos >= 0);
ALTER TABLE dimension_tech.tarifas_detalles ADD CONSTRAINT ck_tarifa_detalle_limites CHECK ((importe IS NULL OR importe >= 0) AND (porcentaje IS NULL OR porcentaje >= 0) AND (minimo IS NULL OR minimo >= 0) AND (maximo IS NULL OR maximo >= 0) AND (minimo IS NULL OR maximo IS NULL OR maximo >= minimo));

-- Consistencia entre el modelo seleccionado y la marca del equipo.
ALTER TABLE dimension_tech.modelos ADD CONSTRAINT uq_modelos_id_marca UNIQUE (id, marca_id);
ALTER TABLE dimension_tech.equipos ADD CONSTRAINT fk_equipo_modelo_marca FOREIGN KEY (modelo_id, marca_id) REFERENCES dimension_tech.modelos (id, marca_id) ON UPDATE RESTRICT ON DELETE RESTRICT;

COMMIT;
