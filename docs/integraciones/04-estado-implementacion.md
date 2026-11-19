# Estado de implementación de integraciones externas

Fecha de revisión: 2026-11-18.

## Estado real

Esta rama incorpora la recepción durable de notificaciones, el trabajador programado y la base de conciliación de cobros Point. La confirmación del proveedor solo genera movimientos cuando la orden coincide con el cobro interno y el proveedor informa el estado final acreditado.

El flujo POS Point, la reserva de inventario, la liquidación y la cancelación tienen implementación en esta rama. La CI del head actual terminó correctamente en PostgreSQL 16: 89 pruebas ejecutadas, sin fallos ni omisiones. La prueba `AuthServiceIntegrationTest.pointPosReservesThenSettlesInventoryCashAndTreasuryAndHandlesCancelAndProviderRejection` ejecuta el POS contra PostgreSQL con un proveedor simulado y comprueba venta pendiente, reserva, confirmación, consumo de stock, aplicación del pago, tesorería, caja, repetición idempotente, cancelación, rechazo y timeout con reintento. Esa prueba usa un esquema de integración controlado por el test; no es una homologación contra Mercado Pago real.

Las pruebas PostgreSQL sobre el esquema completo migrado cubren la reimportación idempotente, el rechazo de archivos con referencia/contenido conflictivos, la importación concurrente del mismo reporte y la conciliación de comisiones, financiación, impuestos y envío sin duplicar egresos. También verifican que diferencias de importe bruto o neto queden observadas sin generar nuevos asientos. La homologación real requiere cuenta y terminal de prueba; no habilitar producción.

## Mercado Pago Point

Implementado:
- Cliente HTTP para crear y consultar órdenes en POST /v1/orders y GET /v1/orders/{id}.
- Header obligatorio X-Idempotency-Key al crear órdenes.
- Verificación HMAC-SHA256 del manifiesto, comparación en tiempo constante y ventana de antigüedad de cinco minutos.
- Endpoint sandbox de recepción: valida firma, contrasta el ID del query con el cuerpo, limita el tamaño y guarda un payload saneado.
- Inbox persistente con deduplicación por proveedor/cuenta/tipo/ID de evento, request ID y hash SHA-256.
- Worker programado: reclama lotes con FOR UPDATE SKIP LOCKED, usa lease temporal, recupera eventos abandonados y consulta la orden al proveedor.
- Reconciliador periódico de órdenes Point pendientes: recupera webhooks no recibidos, vuelve a crear con la misma clave si el resultado de creación quedó incierto y reintenta cancelaciones con la clave ya persistida.
- Conciliación contra operación interna: cuenta, ambiente, referencia, orden externa, terminal, importe y moneda deben coincidir.
- Solo un estado de orden processed con detalle accredited habilita el asiento financiero.
- Servicio transaccional de confirmación: aplica el pago al documento de venta, confirma la operación, consume las reservas de inventario vinculadas a cada renglón, registra un ingreso bruto de tesorería y el movimiento de caja. Usa bloqueo de filas e idempotencia para impedir doble consumo/acreditación.
- Endpoint autenticado POST /api/v1/point-payments: crea la venta en PENDIENTE_PAGO, sus detalles y documento de cuenta corriente; reserva stock por renglón controlado; persiste terminal_operaciones y operaciones_pago con clave idempotente antes de llamar al proveedor.
- La llamada a POST /v1/orders ocurre fuera de la transacción local. Si hay timeout o respuesta inconsistente, se conserva la venta y la reserva con RESULTADO_INCIERTO; un reintento reutiliza la misma clave del proveedor.
- La respuesta remota se vincula a la operación local y queda disponible para conciliación del worker.
- El worker procesa estados finales canceled/failed/expired: cierra el cobro sin ingreso, anula la venta pendiente y libera la reserva una sola vez.
- Endpoint autenticado POST /api/v1/point-payments/{operationId}/cancel: persiste motivo, hash y clave idempotente de cancelación antes de invocar POST /v1/orders/{id}/cancel. Para órdenes at_terminal envía el header condicional requerido; una respuesta 202 no libera stock hasta recibir el estado final por webhook o consulta.
- Las ventas con saldo aún no cubierto permanecen PENDIENTE_PAGO; solo se confirman al cubrir el total con pagos y compensaciones.
- La sesión de caja no puede cerrarse si tiene operaciones Point en PENDIENTE_CONFIRMACION o RESULTADO_INCIERTO; la protección existe tanto en servicio como en trigger de base de datos.
- Reintentos exponenciales desde 5 segundos hasta 15 minutos, máximo 10 intentos; luego el evento queda fallido.

Todavía no implementado:
- Contrato de homologación para validar todos los estados reales de la API Point y el mapeo de notificaciones; refunded/contracargos todavía no tienen un flujo contable de reversión.
- Política configurable de vencimiento local de reservas. Por ahora se conservan hasta que el proveedor informe un estado final o un operador resuelva el caso; no se inventa una duración.
- Revisión de la semántica exacta de notificaciones Point con contrato de homologación del modelo de terminal utilizado.
- [x] Importar reportes CSV oficiales de Liquidaciones en modo sandbox, con hash, referencia de reporte, período, cuenta y moneda.
- [x] Conciliar renglones release/payment por ORDER_MP o EXTERNAL_REFERENCE contra cobros Point internos confirmados; validar cuenta, ambiente, moneda, importe bruto y ecuación del neto.
- [x] Registrar comisiones MP, financiación, envío e impuestos/retenciones como egresos separados de tesorería, con idempotencia por cobro y concepto; no duplicar movimientos de caja.
- [x] Conservar renglones no aplicables, sin vínculo o con diferencias para revisión; no generar asientos cuando no hay coincidencia exacta.
- [x] Exponer importación y consulta administrativa: POST /api/v1/point-settlements/imports, GET /api/v1/point-settlements/reports/{reportId} y GET /api/v1/point-settlements/reports/{reportId}/details.
- [ ] Automatizar la generación/descarga del reporte desde la API de Mercado Pago y validar el contrato de producción solo cuando exista autorización explícita; no se activa ahora.
- Pruebas de contrato con respuestas oficiales anonimizadas y ejecución contra cuenta/terminal de prueba.

- Reconciliación de liquidaciones en sandbox: importación administrativa del CSV oficial; se asocian únicamente renglones `RECORD_TYPE=release` y `DESCRIPTION=payment` con `ORDER_MP` o `EXTERNAL_REFERENCE`. Se validan `GROSS_AMOUNT`, `MP_FEE_AMOUNT`, `FINANCING_FEE_AMOUNT`, `SHIPPING_FEE_AMOUNT`, `TAXES_AMOUNT`, `TAX_AMOUNT_TELCO`, `NET_CREDIT_AMOUNT` y `NET_DEBIT_AMOUNT`. Las comisiones, costos de envío y retenciones se registran como egresos separados de tesorería; los desajustes y movimientos no asociables quedan visibles sin asiento.
- La importación exige administrador, integración habilitada en sandbox y referencia de cuenta configurada. No realiza llamadas salientes a Mercado Pago ni acepta ambiente de producción. El hash y la referencia del reporte evitan reimportaciones y el doble asiento.
- Limitación conocida del proveedor: Mercado Pago documenta que los reportes de cuentas de prueba se generan sin datos por limitaciones del ambiente. Por eso, la lógica se valida con CSV sintético y pruebas PostgreSQL; no se simula un reporte real ni se usa una credencial productiva. Ver documentación oficial: https://www.mercadopago.com.ar/developers/es/docs/reports/released-money/introduction y https://www.mercadopago.com.ar/developers/es/docs/reports/released-money/report-fields.

## ARCA WSAA / WSFEv1

Implementado en backend:
- Cliente WSAA LoginCms en homologación: TRA, firma CMS/PKCS#7, ticket de acceso con caché en memoria y renovación anticipada.
- Almacenamiento de certificado y clave privada en JCEKS por instalación; la base conserva referencias opacas. CUIT y datos fiscales se completan durante la instalación.
- Pantalla administrativa ARCA servida desde el mismo origen, con sesión/token solo en memoria del navegador.
- Configuración, verificación de certificado/clave, WSAA y WSFEv1; rotación segura de certificados con verificación del candidato antes de promoverlo.
- Cliente SOAP WSFEv1 para catálogos oficiales de alícuotas y condición IVA del receptor, consulta de último autorizado, FECAESolicitar y FECompConsultar.
- Emisión persistida antes de la llamada externa: hash SHA-256 de payload, clave idempotente, reserva transaccional de número por configuración/punto/tipo, solicitud saneada y correlación.
- Ante timeout, consulta del comprobante y del último número autorizado; no se reenvía a ciegas. El reintento solo se admite sobre el mismo número y payload después de conciliación.
- Gate de emisión exige configuración verificada y habilitada en homologación. No existe habilitación productiva en este flujo.
- En PR #25 se incorpora soporte para notas de crédito/débito: referencias a uno o varios comprobantes originales, validación de tipos compatibles, serialización SOAP `CbtesAsoc`, persistencia relacional con FK y validación diferida que impide confirmar una nota sin relación.
- En PR #25 se agregan pruebas SOAP simuladas para nota de crédito y validación SQL del esquema relacional.

Pendiente:
- Confirmar CI de PR #25, incluyendo migración 0043, prueba SQL 0030, compilación y suite backend/PostgreSQL.
- Completar pruebas PostgreSQL funcionales de relaciones, autorización, rechazo, concurrencia, timeout y recuperación; la prueba estructural no reemplaza estas pruebas.
- Completar el soporte de tributos adicionales y operaciones especiales; el gateway rechaza importes de tributos sin desglose.
- Verificar compatibilidad final contra la revisión vigente del manual WSFEv1 4.8 y ejecutar homologación real con certificado de prueba del titular.
- No habilitar producción hasta revisión contable, normativa, seguridad y autorización expresa.

## Requisitos externos que no se deben simular

ARCA requiere certificado digital de homologación X.509 y asociación del servicio WSFEv1 mediante WSASS. Mercado Pago requiere una aplicación/cuenta de prueba, credencial de acceso, webhook secret y terminal compatible habilitada para la integración. Estos valores se configuran durante la instalación por el administrador en un gestor de secretos o variables seguras; no deben enviarse por chat ni guardarse en GitHub.

## Lista de trabajo pendiente

### Prioridad 1 — Mercado Pago Point
- [x] Implementar flujo POS de venta pendiente, validación de permisos y reserva de stock antes de enviar la orden Point.
- [x] Persistir intención local y clave idempotente antes de llamar al proveedor; recuperar el caso de timeout reutilizando la misma clave sin crear órdenes duplicadas.
- [x] Implementar endpoint sandbox de recepción Point con verificación HMAC, contraste query/cuerpo, límite de tamaño y payload saneado.
- [x] Persistir notificaciones verificadas en el inbox existente con deduplicación, request ID y hash SHA-256.
- [x] Implementar worker asíncrono con bloqueo concurrente, reintentos escalonados y recuperación de eventos abandonados.
- [x] Conciliar orden con cuenta, ambiente, referencia, terminal, importe, moneda y estado acreditado antes de asentar el cobro.
- [x] Conectar la confirmación con pagos, aplicación a la venta, tesorería y caja con bloqueo e idempotencia.
- [x] Bloquear el cierre de caja cuando existan cobros Point pendientes o con resultado incierto.
- [x] Procesar estados finales canceled, failed y expired; liberar reservas y anular venta pendiente sin registrar ingresos.
- [x] Implementar solicitud de cancelación remota idempotente, con espera de confirmación asíncrona cuando la orden ya llegó a la terminal.
- [x] Implementar reconciliación periódica de órdenes pendientes y recuperación de creación/cancelación con la misma clave idempotente.
- [ ] Implementar una política configurable de vencimiento local y flujo contable de contracargos.
- [ ] Extender el POS para combinar una porción Point pendiente con otros medios de pago en una misma venta; el flujo Point actual cobra el total completo con una sola operación Point.
- [x] Implementar importación y conciliación CSV de cobros, comisiones, impuestos y liquidaciones en sandbox.
- [x] Prueba PostgreSQL del circuito POS → venta pendiente → reserva → proveedor simulado → acreditación → consumo de stock → aplicación del pago → tesorería → caja, con repetición idempotente.
- [x] Pruebas del POS para rechazo definitivo, timeout de creación y reintento con la misma clave, cancelación en estado at_terminal y repetición de la cancelación.
- [x] Prueba PostgreSQL de reimportación del mismo CSV: devuelve el reporte existente sin duplicar cabecera ni detalles; rechaza contenido distinto bajo la misma referencia y el mismo contenido bajo otra referencia.
- [x] Prueba PostgreSQL de conciliación con cobro vinculado: registra comisión (incluida financiación), impuestos (incluido impuesto de telecomunicaciones) y envío como tres egresos separados; reimportar no duplica los movimientos.
- [x] Prueba de línea duplicada del mismo cobro dentro de un reporte: queda observada y no genera egresos adicionales.
- [x] Pruebas de diferencias por bruto/neto: el reporte queda con diferencias y no crea nuevos egresos.
- [x] Prueba de concurrencia de dos importaciones simultáneas del mismo reporte: queda una sola cabecera, un solo detalle y una sola serie de egresos de comisión, impuestos y envío.
- [x] Verificar cuenta del proveedor incorrecta, moneda distinta, cobro aún no confirmado y fecha de liquidación fuera del período: todos quedan observados sin asientos.
- [x] Probar importaciones simultáneas de reportes diferentes que contengan el mismo cobro: ambos reportes comparten los mismos egresos idempotentes de comisión, impuestos y envío, sin duplicarlos.
- [ ] Ejecutar homologación real de Point con cuenta y terminal de prueba cuando estén disponibles; el gateway simulado no sustituye esa validación.
- [x] Pruebas del worker para cancelación y fallo final: no contabilizan pagos no acreditados y confirman el evento.
- [x] Pruebas SQL de la relación reserva–detalle de venta y de la idempotencia de cancelaciones.

Base de datos preparada en esta rama:
- Migración 0033 amplía el inbox existente, sin duplicar webhook_eventos.
- Prueba SQL 0019 verifica columnas, restricciones e índices del procesamiento durable.
- Prueba SQL 0020 simula el reclamo inicial, vencimiento del lease, recuperación por otro worker y cierre del evento.
- Migración 0034 vincula operaciones de pago con venta/sesión de caja y agrega protección de cierre.
- Prueba SQL 0021 verifica los vínculos y la existencia del trigger de protección.
- Migración 0035 vincula cada reserva al renglón exacto de venta, evitando ambigüedad cuando hay varios productos iguales.
- Prueba SQL 0022 verifica el vínculo e índice de unicidad.
- Migración 0036 guarda la solicitud de cancelación y su clave idempotente.
- Prueba SQL 0023 verifica el esquema e índice único de cancelación.
- CI ejecuta las pruebas SQL sobre PostgreSQL 16.

### Prioridad 2 — ARCA
- [x] Implementar WSAA LoginCms con certificado X.509, firma CMS y caché/renovación segura del Ticket de Acceso.
- [x] Implementar cliente SOAP WSFEv1 inicial y validación de condición IVA y datos fiscales.
- [ ] Persistir solicitudes y respuestas saneadas; secuenciar comprobantes por punto de venta y tipo.
- [ ] Resolver timeouts y resultados inciertos consultando el último número autorizado antes de reintentar.
- [ ] Implementar notas de crédito y débito vinculadas al comprobante original.
- [ ] Agregar pruebas automatizadas de autorización, consulta, rechazo, timeout y recuperación.

### Prioridad 3 — Homologación e instalación segura
- [ ] Preparar credenciales, certificado y terminales de prueba directamente en el entorno de instalación; nunca por chat ni en Git.
- [ ] Ejecutar homologación real con ARCA y Mercado Pago cuando estén disponibles los accesos oficiales.
- [ ] Verificar conciliación contable, auditoría, permisos y protección contra duplicados.
- [ ] Confirmar que producción permanezca desactivada hasta autorización expresa.
- [ ] Ejecutar revisión final de secretos, configuración, logs y manejo de errores.

## Criterio de cierre

El bloque solo se cierra cuando:
1. La CI del repositorio pasa.
2. Las pruebas de contrato y seguridad pasan.
3. Las pruebas de homologación de ambos proveedores se ejecutan con credenciales y terminales de prueba.
4. Se verifica la conciliación contable y los casos de timeout, duplicados, eventos tardíos y errores.
5. Las integraciones siguen desactivadas en producción hasta autorización expresa del administrador.

### Descubrimiento de terminales Point sin modelo fijo

- Se agregó un cliente de descubrimiento contra `GET /terminals/v1/list`, usando el OAuth de la cuenta configurada.
- El endpoint interno autenticado `GET /api/v1/point-terminals` expone el listado paginado de terminales habilitadas, sin exponer credenciales.
- El identificador completo de Mercado Pago se conserva como valor opaco; el prefijo de modelo se muestra solo como dato informativo. Los modelos nuevos/desconocidos no son rechazados por una lista cerrada.
- Se eliminó la restricción global `MP_TERMINAL_REFERENCE`: el cobro resuelve la terminal activa asociada a la caja en la base de datos. La misma instalación puede vincular distintas terminales a distintas cajas.
- Se agregaron pruebas unitarias para múltiples prefijos de modelo, modos operativos y respuestas inválidas.
- Alcance: neutralidad del backend frente al modelo/serial. No reemplaza la habilitación del modo integrado por Mercado Pago, la vinculación física de cada terminal a una caja/sucursal ni la homologación real. La documentación oficial consultada enumera Point Smart 1 y Point Smart 2; cualquier otro dispositivo depende de que Mercado Pago lo devuelva como terminal integrada y lo habilite para Orders API.


### Vinculación administrativa de terminales Point por caja (sandbox)

- El administrador puede consultar terminales habilitadas mediante `GET /api/v1/point-terminals?offset=0&limit=50`.
- Para consultar las asociaciones activas: `GET /api/v1/point-terminals/assignments`.
- Para vincular una terminal descubierta: `POST /api/v1/point-terminals/{terminalId}/link`, con `branchId` y `boxId`. El servidor vuelve a consultar el listado actual de Mercado Pago y rechaza IDs que ya no aparezcan.
- Para desvincular: `DELETE /api/v1/point-terminals/{terminalId}/link`. La desvinculación conserva el historial; no borra el registro.
- Las operaciones de vinculación/desvinculación requieren rol administrador, configuración de cuenta Point activa en sandbox y quedan auditadas. No se permite al vendedor administrar terminales.
- Se valida que la caja esté activa y pertenezca a la sucursal indicada. Se rechaza asignar una segunda terminal a una caja o asignar una terminal que ya esté vinculada.
- La migración 0038 agrega índices únicos parciales para impedir duplicados incluso ante dos solicitudes simultáneas; la prueba SQL 0025 verifica los índices.
- El POS sigue resolviendo automáticamente la terminal activa asociada a la caja abierta. No se fija marca, modelo ni número de serie en código.
- Pendiente externo: validar físicamente con cuenta y terminal habilitadas por Mercado Pago. La API de descubrimiento y el modo sandbox no prueban la aceptación de un cobro en una terminal real.


### ARCA WSAA — alcance técnico de esta iteración

- El cliente consume únicamente el endpoint configurado de homologación y exige que el host contenga `homo`; la integración continúa apagada por defecto.
- El certificado y la clave privada se leen como PEM desde el proveedor de secretos de la instalación. La clave debe ser PEM sin cifrado de contraseña; no se aceptan archivos, rutas ni material criptográfico dentro del repositorio.
- El TRA utiliza una ventana de diez minutos antes y después de la hora de generación, siguiendo el manual de ARCA.
- El CMS incluye el contenido firmado y el certificado del firmante. La respuesta SOAP se analiza con DTD y entidades externas deshabilitadas.
- WSFEv1 permanece en homologación y solo se puede invocar con configuración sandbox. La emisión de comprobantes reales continúa bloqueada.


### ARCA WSFEv1 — primera capa SOAP

- Implementados los métodos de consulta de último comprobante (`FECompUltimoAutorizado`), emisión individual (`FECAESolicitar`) y consulta (`FECompConsultar`) usando el ticket WSAA.
- El cliente solo admite ambiente sandbox y endpoint cuyo host sea de homologación; no hay ruta de emisión a producción.
- Se exige condición IVA del receptor, tipo/número de documento, concepto, moneda, cotización e importes consistentes. El desglose de IVA se agrupa por código de alícuota, incluido el caso de IVA 0%.
- El gateway rechaza importes de tributos adicionales hasta que exista el detalle tributario completo. No genera comprobantes de crédito/débito todavía.
- La capa SOAP está coordinada con la persistencia fiscal, secuenciación local e idempotencia descritas en la sección de implementación fiscal.


### ARCA — persistencia, correlatividad e idempotencia local

- Migración `0039_arca_fiscal_idempotency_and_sequence.sql`: agrega claves idempotentes y hash SHA-256 al comprobante, seguimiento del estado remoto, unicidad del número por configuración/punto/tipo y tabla `secuencias_fiscales`.
- `ArcaFiscalIssuanceService` calcula el hash del payload en el servidor; no acepta un hash suministrado por el cliente. La misma clave con datos distintos se rechaza.
- Antes de llamar a ARCA se persisten el comprobante, el número reservado y la solicitud saneada en una transacción PostgreSQL. No se guardan Token, Sign, CUIT del receptor ni número de documento dentro del JSON de solicitud.
- La secuencia se bloquea con `SELECT ... FOR UPDATE`, sincroniza el último número informado por ARCA y el máximo local, y evita dos números iguales ante solicitudes simultáneas.
- Se bloquean nuevas emisiones del mismo punto/tipo mientras exista una solicitud pendiente, en envío, incierta o rechazada. Esto evita saltar números por un resultado no resuelto.
- Si se pierde la respuesta, la solicitud queda `INCIERTA`; la recuperación consulta `FECompConsultar` y contrasta el último número autorizado. Solo si ARCA confirma que ese número aún no fue autorizado permite reintentar el mismo número y la misma clave.
- Una respuesta rechazada queda retenida para revisión/corrección; no se continúa automáticamente con el número siguiente.
- Los catálogos oficiales `FEParamGetTiposIva` y `FEParamGetCondicionIvaReceptor` se consultan por SOAP, se cachean en memoria durante seis horas y se validan antes de reservar número. Si ARCA no entrega catálogos válidos, la emisión falla cerrada.
- Se añadieron pruebas simuladas de ambos catálogos, validaciones fiscales y controles previos a llamadas externas.

### Homologación real ARCA — requisito externo

- ARCA exige certificado X.509 de testing obtenido mediante WSASS y asociado al servicio de negocio WSFEv1. El acceso a WSASS se gestiona con Clave Fiscal.
- La homologación real queda pendiente de que el titular configure el certificado y su clave privada PEM en el gestor de secretos local de la instalación, junto con la referencia CUIT. No solicitar ni subir claves fiscales a GitHub o al chat.
- Hasta recibir esa configuración y autorización para usarla, solo se ejecutan pruebas unitarias y SOAP simuladas; no se declara homologación real completada.
- La emisión en producción permanece bloqueada.


### API de administración fiscal sandbox

- `GET /api/v1/arca/catalogs/iva-rates`: consulta los códigos de alícuota publicados por ARCA.
- `GET /api/v1/arca/catalogs/receiver-vat-conditions?voucherClass=A`: consulta condiciones IVA válidas para la clase indicada.
- `POST /api/v1/arca/fiscal-issuances`: inicia una emisión, con configuración fiscal, punto de venta, clave idempotente y datos fiscales del comprobante.
- `POST /api/v1/arca/fiscal-issuances/{documentId}/recover`: consulta y reconcilia una emisión que quedó en estado incierto.
- Todos los endpoints requieren autenticación y rol administrador. La integración rechaza cualquier configuración que no esté explícitamente habilitada en sandbox.
- El campo `voucherClass` debe ser un valor devuelto por el contrato de catálogo aplicable (A, ALEY, B, C o BU/49). La condición del receptor se contrasta contra esa clase; las alícuotas se contrastan contra el catálogo vigente.
