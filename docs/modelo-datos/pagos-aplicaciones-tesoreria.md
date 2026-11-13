# Modelo de datos — Pagos, aplicaciones y tesorería

Estado: especificación funcional acompañada por migración draft 0004 de índices de idempotencia/unicidad y test estructural SQL. La ejecución en PostgreSQL CI debe confirmarse; las reglas de saldo concurrente siguen requiriendo backend transaccional.

## 1. Objetivo y límites

Separar cuatro hechos que no deben confundirse:

1. **Intento/orden de cobro:** solicitud enviada a un proveedor o terminal.
2. **Operación de pago:** resultado financiero individual (efectivo recibido, transferencia confirmada, transacción de tarjeta/QR aprobada, pago a proveedor, devolución).
3. **Aplicación:** asignación total o parcial de una operación de pago a una o más obligaciones.
4. **Movimiento de tesorería:** entrada/salida real en una caja física, banco o cuenta virtual (por ejemplo, Mercado Pago).

La venta, la factura fiscal, el pago y el movimiento de fondos tienen estados independientes. Una orden Point creada no es un pago cobrado; una factura autorizada no prueba que se haya cobrado.

## 2. Cardinalidades

- `terminal_operaciones` 1 — 0..N `operaciones_pago`: una orden Point puede no generar pago, generar una transacción o tener varias transacciones asociadas.
- `operaciones_pago` 1 — 0..N `pagos_aplicaciones`: una operación puede quedar sin aplicar (anticipo/saldo a favor) o distribuirse entre obligaciones.
- `documentos_cuenta_corriente` 1 — 0..N `pagos_aplicaciones`: una obligación puede cancelarse con varios pagos.
- `operaciones_pago` 1 — 0..N `tesoreria_movimientos`: una operación confirmada puede generar el ingreso/egreso principal y movimientos separados por comisión, retención, devolución o contracargo. Un cobro ordinario confirmado debe tener un único movimiento principal bruto por cuenta de fondos.
- `tesoreria_movimientos` 1 — 0..1 `caja_movimientos`: solo los movimientos que afectan una caja física se reflejan en su libro operativo. El movimiento de tesorería es la fuente financiera y no se suma dos veces.
- Una transferencia propia genera dos movimientos de tesorería relacionados: egreso en origen e ingreso en destino, con igual moneda e importe, dentro de una misma operación de transferencia.

## 3. Tablas y campos

### 3.1 `operaciones_pago`

Una fila por cada operación financiera individual, no por carrito ni por orden completa.

| Campo | Tipo PostgreSQL | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tipo_operacion | VARCHAR(32) | No | cobro_cliente, pago_proveedor, devolucion_cliente, devolucion_proveedor, contracargo, transferencia_interna, ajuste |
| estado | VARCHAR(24) | No | iniciada, pendiente, aprobada, rechazada, cancelada, expirada, reembolsada, contracargo, resultado_desconocido |
| medio_pago_id | UUID | Sí | FK medios_pago; nullable solo para movimientos que no representan un medio de pago |
| cuenta_tesoreria_id | UUID | Sí | FK tesoreria_cuentas; cuenta que recibe/entrega fondos, nullable mientras no se determine |
| terminal_operacion_id | UUID | Sí | FK terminal_operaciones; nullable si no interviene terminal |
| proveedor | VARCHAR(32) | No | mercado_pago, efectivo, transferencia_bancaria, otro |
| ambiente | VARCHAR(12) | No | prueba, produccion; obligatorio para integraciones externas, prueba por defecto en datos de homologación |
| cuenta_proveedor_ref | VARCHAR(128) | Sí | identificador no secreto de la cuenta del proveedor |
| id_externo | VARCHAR(128) | Sí | ID de transacción externa; nullable antes de recibirlo |
| referencia_interna | VARCHAR(64) | No | identificador interno único de correlación |
| clave_idempotencia | VARCHAR(128) | Sí | obligatoria para solicitudes externas; única por proveedor/ambiente |
| importe | NUMERIC(18,2) | No | mayor que cero |
| moneda | CHAR(3) | No | código ISO 4217 |
| iniciado_en | TIMESTAMPTZ | No | UTC |
| confirmado_en | TIMESTAMPTZ | Sí | UTC; solo cuando el resultado queda confirmado |
| creado_por | UUID | Sí | FK usuarios; nullable para webhook/proceso de sistema según auditoría |
| creado_en | TIMESTAMPTZ | No | UTC |
| actualizado_en | TIMESTAMPTZ | No | UTC |

Restricciones:
- `importe > 0`.
- `id_externo` único por proveedor + cuenta + ambiente cuando no sea nulo.
- `clave_idempotencia` única por proveedor + cuenta + ambiente cuando no sea nula.
- No registrar como aprobada una operación por el mero HTTP 200 de creación de una order.
- No crear movimiento de tesorería para estados pendiente, rechazada, cancelada, expirada o resultado_desconocido.
- Una operación aprobada no se edita para convertirla en otra operación; correcciones mediante devolución/reversa relacionada.

### 3.2 `documentos_cuenta_corriente`

Representa una obligación o crédito comercial abierto. No es un pago ni un movimiento de tesorería.

| Campo | Tipo PostgreSQL | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| tipo | VARCHAR(24) | No | deuda_cliente, credito_cliente, deuda_proveedor, credito_proveedor |
| cliente_id | UUID | Sí | FK clientes; según tipo |
| proveedor_id | UUID | Sí | FK proveedores; según tipo |
| venta_id | UUID | Sí | FK ventas; origen posible |
| orden_id | UUID | Sí | FK ordenes; origen posible |
| proveedor_factura_id | UUID | Sí | FK proveedor_facturas; origen posible |
| numero_documento | VARCHAR(32) | No | identificador único del documento dentro de su ámbito de numeración |
| creado_por | UUID | Sí | FK usuarios; nullable para proceso de sistema auditado |
| documento_relacionado_id | UUID | Sí | FK documentos_cuenta_corriente; autorreferencia para notas/ajustes relacionados |
| fecha_emision | DATE | No | fecha civil |
| fecha_vencimiento | DATE | Sí | nullable |
| importe_original | NUMERIC(18,2) | No | mayor que cero |
| moneda | CHAR(3) | No | ISO 4217 |
| estado | VARCHAR(20) | No | abierto, parcialmente_cancelado, cancelado, vencido, anulado |
| creado_en | TIMESTAMPTZ | No | UTC |

Reglas:
- Para cada fila debe existir exactamente un tercero válido y al menos un origen comercial tipado válido, conforme al tipo del documento. Implementar CHECKs y FKs específicos; no usar un par genérico `tipo_origen + origen_id` como relación crítica.
- El saldo pendiente se calcula: importe original menos aplicaciones vigentes, más/minus ajustes documentales válidos. No mantener un saldo editable como fuente de verdad.
- La factura fiscal se vincula al documento comercial/fiscal que corresponda, pero no se usa como sustituto de la obligación ni del pago. El nombre canónico de la FK a proveedor es proveedor_factura_id.

### 3.3 `pagos_aplicaciones`

Distribuye una operación de pago entre documentos de cuenta corriente. Permite pagos parciales y pagos que cubren varias obligaciones.

| Campo | Tipo PostgreSQL | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| operacion_pago_id | UUID | No | FK operaciones_pago |
| documento_cuenta_corriente_id | UUID | No | FK documentos_cuenta_corriente |
| importe_aplicado_pago | NUMERIC(18,2) | No | importe consumido de la operación |
| moneda_pago | CHAR(3) | No | ISO 4217 |
| importe_aplicado_documento | NUMERIC(18,2) | No | importe cancelado en moneda del documento |
| moneda_documento | CHAR(3) | No | ISO 4217 |
| tipo_cambio_snapshot | NUMERIC(18,6) | Sí | obligatorio si las monedas difieren |
| aplicado_en | TIMESTAMPTZ | No | UTC |
| aplicado_por | UUID | No | FK usuarios |
| reversa_de_id | UUID | Sí | FK pagos_aplicaciones; nullable |

Reglas:
- Si las monedas coinciden, ambos importes deben coincidir y el tipo de cambio debe ser 1.
- Si difieren, conservar ambos importes y la cotización aplicada, sin recalcularla históricamente.
- En una transacción, impedir que la suma de aplicaciones vigentes supere el importe disponible de la operación ni el saldo del documento.
- Las aplicaciones no se borran: se revierten con un registro compensatorio que referencia la aplicación original.
- No aplicar automáticamente un anticipo a una deuda distinta sin regla explícita y trazabilidad.

### 3.4 `tesoreria_movimientos`

Libro financiero append-only de fondos por cuenta. Es la fuente de verdad para caja física, bancos y cuentas virtuales.

| Campo | Tipo PostgreSQL | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| cuenta_tesoreria_id | UUID | No | FK tesoreria_cuentas |
| operacion_pago_id | UUID | Sí | FK operaciones_pago; nullable para ajustes/transferencias internas según diseño |
| transferencia_id | UUID | Sí | FK transferencias_tesoreria; nullable |
| tipo_movimiento | VARCHAR(32) | No | ingreso_bruto, egreso, comision, retencion, devolucion, contracargo, transferencia_entrada, transferencia_salida, ajuste |
| sentido | VARCHAR(8) | No | ingreso o egreso |
| importe | NUMERIC(18,2) | No | mayor que cero |
| moneda | CHAR(3) | No | ISO 4217 |
| fecha_hora | TIMESTAMPTZ | No | UTC |
| referencia_externa | VARCHAR(128) | Sí | nullable |
| movimiento_reversa_id | UUID | Sí | FK tesoreria_movimientos; nullable |
| creado_por | UUID | No | FK usuarios o actor de sistema auditado |
| creado_en | TIMESTAMPTZ | No | UTC |

Reglas:
- No editar ni borrar movimientos confirmados; correcciones mediante reversa/compensación.
- Un cobro confirmado genera un único ingreso bruto principal en la cuenta que recibió los fondos. Comisión y retenciones son movimientos distintos, no descuentos silenciosos del bruto.
- El efectivo recibido se refleja en la cuenta de tesorería de tipo caja y en el cierre de esa caja. Mercado Pago se refleja en una cuenta virtual MP, no como efectivo físico.
- La transferencia de saldo MP a banco no es una nueva venta ni un nuevo cobro: genera salida de la cuenta virtual MP y entrada del banco, vinculadas por `transferencia_id`.
- La suma por moneda y cuenta se calcula desde este libro; no duplicar saldos manuales.

### 3.5 `terminal_operaciones`

Representa la orden enviada a la terminal Point, incluso si no termina en cobro.

| Campo | Tipo PostgreSQL | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| integracion_terminal_id | UUID | No | FK integraciones_terminales |
| proveedor | VARCHAR(32) | No | mercado_pago |
| ambiente | VARCHAR(12) | No | prueba o produccion |
| orden_externa_id | VARCHAR(128) | Sí | ID de order de Mercado Pago |
| terminal_id_externo | VARCHAR(128) | Sí | ID devuelto por terminals API |
| referencia_externa | VARCHAR(64) | No | única por orden; sin datos personales |
| clave_idempotencia | VARCHAR(128) | No | única por integración/ambiente |
| importe | NUMERIC(18,2) | No | mayor que cero |
| moneda | CHAR(3) | No | ISO 4217 |
| estado | VARCHAR(24) | No | creada, en_terminal, procesada, cancelacion_pendiente, cancelada, fallida, expirada, reembolsada, desconocida |
| expira_en | TIMESTAMPTZ | Sí | UTC |
| solicitado_en | TIMESTAMPTZ | No | UTC |
| actualizado_en | TIMESTAMPTZ | No | UTC |
| request_saneado | JSONB | No | Payload de solicitud saneado, sin tokens ni secretos |
| response_saneada | JSONB | Sí | Payload de respuesta saneado, nullable hasta obtener respuesta |

Restricciones:
- `orden_externa_id` única por cuenta y ambiente cuando exista.
- `clave_idempotencia` única por integración y ambiente.
- La respuesta de creación solo deja la orden en estado creada; no confirma pago.
- Una orden puede tener cero, una o varias operaciones de pago asociadas.

### 3.6 `webhook_eventos`

| Campo | Tipo PostgreSQL | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| proveedor | VARCHAR(32) | No | mercado_pago |
| cuenta_proveedor_ref | VARCHAR(128) | Sí | no secreto |
| id_evento_externo | VARCHAR(160) | No | identificador de evento/recurso según contrato |
| tipo_evento | VARCHAR(80) | No | por ejemplo order.processed o eventos de mensajería |
| recurso_externo_id | VARCHAR(160) | Sí | ID de order o recurso del proveedor |
| firma_valida | BOOLEAN | No | obligatorio |
| recibido_en | TIMESTAMPTZ | No | UTC |
| procesado_en | TIMESTAMPTZ | Sí | nullable |
| estado_procesamiento | VARCHAR(20) | No | recibido, validado, procesando, procesado, error, descartado |
| intentos | INTEGER | No | >= 0 |
| error_saneado | TEXT | Sí | sin secretos ni datos sensibles |
| payload_saneado | JSONB | Sí | datos necesarios, minimizados |

Reglas:
- Validar la firma `x-signature` antes de procesar el evento.
- Deduplicar por proveedor, cuenta, tipo e ID de evento/recurso conforme al contrato del webhook.
- El webhook dispara una consulta/validación de la order; no se acredita dinero basándose solo en el contenido recibido.
- Procesamiento asíncrono, reintentos controlados y registro de errores.

### 3.7 `caja_movimientos`

Libro operativo de movimientos de efectivo de una caja física.

| Campo | Tipo PostgreSQL | Nulo | Regla |
|---|---|---:|---|
| id | UUID | No | PK |
| caja_id | UUID | No | FK cajas |
| caja_sesion_id | UUID | No | FK caja_sesiones |
| tesoreria_movimiento_id | UUID | No | FK tesoreria_movimientos, UNIQUE |
| tipo_movimiento | VARCHAR(32) | No | cobro, devolucion, gasto, retiro, ingreso, ajuste |
| creado_en | TIMESTAMPTZ | No | UTC |

Reglas:
- No crear una segunda fila financiera independiente: debe referenciar el movimiento de tesorería correspondiente.
- No registrar pagos MP como efectivo en caja física. La vista de caja puede mostrar el cobro MP como medio de pago externo, pero el dinero permanece en la cuenta virtual de MP.
- Los cierres de caja suman exclusivamente movimientos aplicables a esa caja física.

## 4. Reglas transaccionales críticas

1. **Confirmación de cobro:** en una transacción de base de datos, cambiar estado de operación, crear movimiento principal de tesorería, registrar aplicaciones solicitadas y actualizar proyecciones/saldos derivados.
2. **No duplicación:** restricciones únicas + idempotencia en API, webhooks y sincronización offline.
3. **Aplicación parcial:** validar de forma concurrente el saldo disponible del pago y del documento mediante bloqueo de filas o estrategia equivalente.
4. **Reembolso/contracargo:** registrar operación nueva vinculada al pago original y movimiento financiero inverso; no mutar el ingreso histórico.
5. **Timeout de proveedor:** estado resultado_desconocido; consultar/reconciliar antes de crear una segunda orden.
6. **Transferencia propia:** dos movimientos relacionados, nunca ingreso/egreso de ventas.
7. **Monedas:** no sumar monedas distintas; toda conversión guarda cotización, fecha, fuente y ambos importes.
8. **Auditoría:** registrar actor, estado anterior/nuevo, motivo, correlación y resultado; excluir credenciales y secretos.
9. **Concurrencia:** evitar doble cobro del mismo saldo con una reserva/bloqueo lógico de importe pendiente o validación atómica al confirmar.
10. **Fiscal:** la factura ARCA y el cobro son procesos separados; cada uno conserva su propio estado e historial.

## 5. Índices y unicidad recomendados

- `operaciones_pago(proveedor, cuenta_proveedor_ref, ambiente, id_externo)` UNIQUE parcial cuando `id_externo IS NOT NULL`.
- `operaciones_pago(proveedor, cuenta_proveedor_ref, ambiente, clave_idempotencia)` UNIQUE parcial cuando `clave_idempotencia IS NOT NULL`.
- `terminal_operaciones(integracion_terminal_id, ambiente, clave_idempotencia)` UNIQUE.
- `terminal_operaciones(integracion_terminal_id, ambiente, orden_externa_id)` UNIQUE parcial.
- `webhook_eventos(proveedor, cuenta_proveedor_ref, tipo_evento, id_evento_externo)` UNIQUE.
- `caja_movimientos(tesoreria_movimiento_id)` UNIQUE.
- Índices por fecha, estado, cuenta de tesorería, tercero y documento abierto para conciliación y consultas operativas.

## 6. Integridad incorporada en la migración 0004

Se agregaron índices únicos para referencia interna, ID externo e idempotencia de operaciones de pago; idempotencia y order externa de terminales; deduplicación de webhooks; reversas directas de aplicaciones/movimientos; y un único ingreso bruto principal por operación. También se agregaron índices de consulta para aplicaciones, tesorería, estados de pago y webhooks pendientes.

Estos índices impiden duplicados, pero no reemplazan las validaciones transaccionales entre varias filas. El backend deberá bloquear o validar atómicamente el saldo disponible de la operación y el saldo pendiente del documento, y confirmar pago + movimiento de tesorería + aplicaciones en una misma transacción. Los webhooks deben verificarse criptográficamente y reconciliarse consultando el recurso al proveedor.

## 7. Decisiones pendientes antes de migraciones

- Confirmar el catálogo final de medios de pago y cuentas de tesorería.
- Definir si cada tipo de documento de cuenta corriente tendrá tabla origen independiente o una tabla común con FKs tipadas y CHECKs.
- Revisar los casos de anticipos, saldos a favor, aplicaciones entre monedas y devoluciones parciales con ejemplos reales del negocio.
- Validar con contador el tratamiento de comisiones, retenciones, contracargos y conciliación de liquidaciones de Mercado Pago.
- Cerrar nombres definitivos, enums/lookups, nulabilidad y reglas de borrado antes de generar SQL.

No se incluyen credenciales, tokens ni datos reales de clientes. La migración permanece en rama de desarrollo hasta superar CI, pruebas de integración y revisión.
