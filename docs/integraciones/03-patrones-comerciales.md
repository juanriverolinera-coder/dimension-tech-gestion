# Referencias de sistemas comerciales — ARCA, pagos y conciliación

Estado: comparación de patrones documentados; no se propone reemplazar el sistema propio por un ERP completo.

## 1. Odoo

La documentación oficial vigente de Odoo 19 identifica los módulos argentinos `l10n_ar`, `l10n_ar_reports` y `l10n_ar_edi`; este último implementa la facturación electrónica mediante servicios web de ARCA. La documentación distingue expresamente WSFEv1 para comprobantes A/B/C/M sin detalle de artículos y documenta sincronización de secuencia con ARCA, consulta del último número y consulta de comprobantes ya emitidos para auditoría.

Fuente: https://www.odoo.com/documentation/19.0/es/applications/finance/fiscal_localizations/argentina.html

Patrón aprovechable:
- Localización fiscal separada del núcleo de ventas.
- Configuración fiscal por compañía, régimen y punto de venta.
- Selección de servicio WSFEv1 según el tipo de comprobante.
- Sincronización de secuencia contra ARCA y herramientas de consulta posterior.
- La factura autorizada conserva CAE y vencimiento, y admite notas de crédito/débito para correcciones.

Límite para Dimensión Tech: la documentación consultada acredita la localización ARCA, pero no prueba por sí sola compatibilidad con la API Point Smart y el hardware N950 concreto. No se debe asumir que un módulo de pagos online equivale a integración física de terminal.

## 2. ERPNext

La documentación oficial de ERPNext separa:
- Payment Entry: registra recepción, pago o transferencia de fondos y permite asociar pagos parciales o múltiples facturas.
- Payment Ledger: registra qué parte del pago cancela qué obligación; no crea un segundo movimiento contable.
- Payment Reconciliation: permite aplicar después un pago no asignado a una o varias facturas sin volver a registrar el movimiento.
- POS Opening/Closing: agrupa la operatoria de caja y, según configuración, consolida asientos y stock al cierre.

Fuentes:
- https://docs.frappe.io/erpnext/payment-entry
- https://docs.frappe.io/erpnext/payment-ledger
- https://docs.frappe.io/erpnext/payment-reconciliation
- https://docs.frappe.io/erpnext/pos-invoice-consolidation

Patrón adoptado para Dimensión Tech:
1. La operación de pago representa el hecho de recibir/entregar fondos.
2. Las aplicaciones de pago distribuyen el importe entre obligaciones abiertas.
3. El movimiento de tesorería se registra una sola vez.
4. Una conciliación posterior solo asigna/ajusta la aplicación; no duplica fondos.
5. La factura fiscal, la venta y el pago tienen estados independientes.

## 3. Modelo de pagos definitivo propuesto

### Entidades y cardinalidades

- `operaciones_pago` 1 — 0..N `pagos_aplicaciones`: una operación puede quedar sin aplicar (anticipo/saldo a favor) o distribuirse entre varias obligaciones.
- `operaciones_pago` 1 — 0..N `tesoreria_movimientos`: un pago puede producir el ingreso principal y movimientos asociados separados (comisión, retención, devolución o contracargo); cada movimiento conserva su tipo y referencia. Para un cobro confirmado normal debe existir un único movimiento bruto de ingreso.
- `documentos_cuenta_corriente` 1 — 0..N `pagos_aplicaciones`: una obligación puede cancelarse con varios pagos.
- `terminal_operaciones` 1 — 0..N `operaciones_pago`: una orden Point puede no producir pago o tener transacciones asociadas.
- `comprobantes_fiscales` se relaciona con la operación comercial, pero no es una aplicación de fondos ni prueba de pago.

### Campos principales

**operaciones_pago**
- `id` UUID PK
- `proveedor_pago` y `cuenta_proveedor_id`
- `tipo_operacion` (cobro_cliente, pago_proveedor, transferencia_interna, devolucion, contracargo, ajuste)
- `estado` (iniciada, pendiente, aprobada, rechazada, cancelada, expirada, reembolsada, contracargo, resultado_desconocido)
- `importe` NUMERIC(18,2), `moneda` CHAR(3)
- `referencia_interna`, `id_externo`, `clave_idempotencia`
- `terminal_operacion_id` FK nullable
- `confirmado_en`, `creado_en`, `actualizado_en`
- `respuesta_proveedor_saneada` JSONB

Restricciones: unicidad del identificador externo por proveedor/cuenta/ambiente; clave de idempotencia única por operación; no marcar recibido si estado no es aprobado/confirmado.

**documentos_cuenta_corriente**
- `id` UUID PK
- `tipo` (deuda_cliente, credito_cliente, deuda_proveedor, credito_proveedor)
- FK tipada al origen comercial correspondiente (venta, orden de reparación o factura de proveedor), con CHECK que exige exactamente un origen válido; no usar un par genérico tipo/id sin FK.
- `tercero_id`, `fecha_emision`, `fecha_vencimiento`
- `importe_original`, `moneda`, `estado`
- Saldo calculado por aplicaciones; no mantener un saldo duplicado como fuente de verdad.

**pagos_aplicaciones**
- `id` UUID PK
- `operacion_pago_id` FK
- `documento_cuenta_corriente_id` FK
- `importe_aplicado` NUMERIC(18,2)
- `moneda` CHAR(3), `tipo_cambio_snapshot` NUMERIC(18,6) nullable
- `aplicado_en`, `aplicado_por`
- Unicidad/validación para evitar aplicar más que el importe disponible del pago o de la deuda.
- Las aplicaciones se revierten con un registro compensatorio; no se borran físicamente.

**tesoreria_movimientos**
- `id` UUID PK
- `cuenta_tesoreria_id` FK (caja física, banco o cuenta virtual MP)
- `operacion_pago_id` FK nullable
- `tipo_movimiento` (ingreso_bruto, egreso, comision, retencion, devolucion, contracargo, transferencia_entrada, transferencia_salida, ajuste)
- `importe`, `moneda`, `fecha_hora`
- `referencia_externa`, `movimiento_reversa_id` nullable, `creado_por`
- Libro append-only; correcciones mediante reversa/compensación.

**terminal_operaciones**
- `id` UUID PK
- `integracion_terminal_id` FK
- `orden_externa_id`, `referencia_externa`, `clave_idempotencia`
- `importe`, `moneda`, `estado`, `detalle_estado`, `expira_en`
- `solicitado_en`, `actualizado_en`, `ultimo_webhook_en`
- `request_saneado` y `response_saneada` JSONB

**webhook_eventos**
- `id` UUID PK
- `proveedor`, `cuenta_proveedor_id`, `id_evento_externo`, `tipo_evento`, `recurso_externo_id`
- `firma_valida`, `recibido_en`, `procesado_en`, `estado_procesamiento`, `intentos`, `error_saneado`
- Restricción única para deduplicación por proveedor/cuenta/tipo/ID.

## 4. Reglas para no duplicar caja ni contabilidad

- Confirmar el pago crea una operación y su movimiento de tesorería una sola vez.
- Aplicar un pago a una factura solo actualiza la relación de cancelación y el saldo calculado.
- Reconciliar una transferencia bancaria con un cobro de MP no crea otro ingreso; crea la relación de conciliación y, si corresponde, el movimiento de transferencia entre la cuenta virtual MP y el banco.
- Comisiones, retenciones, devoluciones y contracargos son movimientos separados vinculados al movimiento original.
- El cierre de caja toma movimientos de la caja física. Los fondos que permanecen en Mercado Pago se muestran como cuenta virtual, no como efectivo en el cajón.
- Los saldos de clientes/proveedores se derivan de documentos y aplicaciones, no de campos manuales editables.
- La factura ARCA es independiente del estado de pago.

## 5. Conclusión

Se adopta la combinación más segura y de menor desarrollo: localización fiscal dedicada para ARCA (con SDK comunitario sometido a evaluación), API oficial Point con adaptador pequeño y el modelo de pagos/conciliación de ERPNext. No se copia ni se incorpora el código fuente completo de Odoo o ERPNext: se reutilizan sus patrones funcionales y se conserva una aplicación modular propia.
