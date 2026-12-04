# Auditoría transversal de integridad — Dimensión Tech

Estado actualizado: 2026-12-01. Los hallazgos H-01 a H-08 y los resultados fechados de Etapa 3 se conservan como historial; el estado actual de integración y validación se registra en las secciones finales.

## Estado histórico de la auditoría de Etapa 3 — 2026-11-16

- Repositorio privado; main apunta a 11428d695e3168a482b7edf39654b1053493902a.
- PR #2 está cerrada y fusionada en research/integraciones-arca-mercadopago, actualmente en 3c2069e1f5777291a06fb8d331d6a20d87a9bbaa.
- La rama de auditoría audit/integridad-relacional apunta a 21b1cf63adf36b95c0dc7ffc56121c97c8d75354; PostgreSQL CI run 43876195226 terminó SUCCESS para ese head. PR #9 permanece abierta/en borrador.
- La rama consolidada feature/backend-central-stage3-sync apunta a cc6bfc1793e357f36f2481326760419919c53ec0; PostgreSQL CI run 43876372999 y Backend CI run 43876373057 terminaron SUCCESS para ese head. Maven registró 44 pruebas, sin fallas, errores ni omisiones. PR #8 permanece abierta/en borrador.
- La secuencia consolidada de PR #8 aplica migraciones 0001–0023 desde base vacía y ejecuta pruebas SQL 0001–0014. Backend CI ejecuta Maven y la integración de inventario contra PostgreSQL; el resultado registrado para ese SHA fue 44 pruebas, sin fallas ni errores.
- PR #10 y #11 continúan abiertas/en borrador y basadas en ef59d18555787afcc1d850ee1624c1cd737d5f44; no se consideran integradas.
- PR #2 no se reabrió; no se fusionó ninguna PR ni se desplegó o alteró producción en esta revisión.

## Conclusiones actualizadas

- El DDL ya no es solo un borrador documental: la secuencia PostgreSQL se aplica desde una base vacía en CI.
- La secuencia auditada y la consolidada contienen las correcciones del ciclo de reservas y la protección contra ciclos de categorías; la consolidada usa migraciones 0020–0023 y pruebas 0013–0014.
- Los resultados CI anteriores validan exactamente los SHA y ejecuciones indicados. No equivalen a concurrencia completa de servicios, aceptación comercial ni despliegue.
- Los hallazgos H-01 a H-08 se mantienen como historial de decisiones de modelado. La clasificación actual de lo materializado y lo pendiente está en las secciones siguientes.

## Hallazgos y correcciones aplicadas en esta rama

### H-01. Inventario: orígenes polimórficos — aplicado en diccionario

`inventario_movimientos` usa `origen_tipo/origen_id`; `inventario_reservas` usa otro par equivalente. Un UUID no puede tener FK declarativa a varias tablas según el valor de un texto.

- En movimientos, reemplazar por FKs tipadas a orden/intervención, detalle de venta, detalle de recepción de compra y devolución de inventario; conservar `movimiento_relacionado_id` para transferencias/reversiones.
- Los movimientos de apertura/ajuste pueden carecer de documento origen, pero deben exigir motivo y autorización.
- En reservas, reemplazar por `orden_id` y `venta_id`; exigir exactamente uno. El origen `reserva_cliente` queda fuera hasta que exista una entidad comercial propia.
- CHECKs deben alinear tipo, sentido y origen. El ledger confirmado permanece append-only.

### H-02. Tareas: discriminador redundante — aplicado en diccionario

`tareas` contiene `origen_tipo` además de FKs `orden_id`, `venta_id` y `compra_id`.

- Eliminar `origen_tipo`.
- Renombrar `compra_id` a `orden_compra_id`.
- CHECK: como máximo una referencia de origen; tareas sin origen operativo siguen permitidas.

### H-03. Alertas y notificaciones — aplicado en diccionario

`alertas(entidad, entidad_id)` y `notificaciones(referencia_tipo, referencia_id)` carecen de FK real.

- Sustituir por FKs tipadas a los objetos de primera versión: orden, venta, tarea, evento de agenda, cliente, producto, comprobante fiscal y empleado, según corresponda.
- Permitir alertas del sistema sin entidad vinculada.
- CHECK para permitir cero o una referencia tipada por registro.

### H-04. Outbox offline — aplicado en diccionario

`outbox_eventos(entidad_tipo, entidad_id)` no garantiza que el objeto exista.

- Usar FKs tipadas solo para borradores offline permitidos: orden, tarea y evento de agenda.
- Rechazar eventos offline de cobros, caja, movimientos confirmados de stock y emisión fiscal.
- Mantener idempotencia por dispositivo y UUID de evento.

### H-05. Definición duplicada de cuenta corriente — aplicado en diccionario

`documentos_cuenta_corriente` está descrita en el documento 07 y en el modelo de pagos con diferencias:

- `proveedor_factura_id` frente a `factura_proveedor_id`.
- El modelo de pagos omite `numero_documento` y `creado_por`, presentes en el documento 07.
- Nulabilidad y reglas de origen no están expresadas igual.

Corrección: mantener una única definición canónica en `pagos-aplicaciones-tesoreria.md`; normalizar el campo como `proveedor_factura_id`; incorporar número documental y actor de creación; aplicar XOR de tercero y FKs/CHECKs por tipo. En el documento 07 dejar referencia a la definición canónica.

### H-06. Ambiente de operaciones de pago — aplicado en diccionario

Las restricciones únicas de `operaciones_pago` mencionan ambiente, pero la tabla no declara el campo.

Corrección: agregar `ambiente` (prueba/produccion) y usarlo en índices únicos de identificadores externos e idempotencia. Normalizar timestamps a `creado_en/actualizado_en`.

### H-07. Definiciones duplicadas — aplicado en diccionario
Se detectaron dos nombres de tabla repetidos entre documentos: `webhook_eventos` y `caja_movimientos`. Se consolidó `webhook_eventos` en el modelo de pagos para todos los proveedores y se dejó una única definición de `caja_movimientos` en el mismo documento.

### H-08. Auditoría y archivos

- `auditoria_eventos(entidad, entidad_id)` puede mantenerse como puntero histórico deliberadamente no FK: el log debe sobrevivir a cambios de módulos. Debe quedar explícito que no es una relación operacional.
- Se omite `archivos_relaciones` genérica; se conservan vínculos tipados como `orden_documentos`, `tarea_adjuntos` y `documentos_empleados`.

## Reglas estructurales materializadas en SQL (CI histórica; HEAD consolidado pendiente de validar)

- XOR persona/organización en clientes y proveedores; XOR de titular en autorizaciones/personas vinculadas; coherencia de tercero y origen en cuenta corriente (migración 0002).
- Consistencia entre modelo y marca del equipo mediante FK compuesta (0002).
- Orígenes tipados y cardinalidad máxima de origen en tareas, alertas, notificaciones y outbox (0002). La política de qué eventos se pueden confirmar offline sigue siendo un contrato de servicio.
- Existencias no negativas y disponibilidad igual a físico menos reservado menos bloqueado (0002); ciclo de reserva, consumo parcial, liberación, estados terminales, ledger append-only y reserva inicial activa (0020–0022).
- Numeración única de órdenes por sucursal/año (0012). La asignación concurrente de la siguiente secuencia debe usar bloqueo/contador transaccional en el servicio; no usar MAX()+1.
- Importes positivos, coherencia de monedas y tipos/sentidos en varias entidades de pagos/tesorería (0002 y migraciones posteriores). Los índices de idempotencia para pagos, inventario, recepciones, tesorería, ventas y conciliación tienen pruebas SQL específicas.
- Conciliación bancaria con idempotencia, claves externas únicas por conciliación y vínculo único de movimiento conciliado (0018).
- Movimientos de inventario confirmados inmutables; las correcciones deben registrarse como movimientos compensatorios (0020).
- Versiones de presupuesto y sus renglones inmutables después de una respuesta, con serialización entre edición y respuesta y respuestas append-only (0072; prueba SQL 0033).
- Jerarquía de categorías acíclica, protegida por trigger recursivo y advisory lock transaccional (0023).
- Vínculo caja/tesorería sin duplicación mediante índice UNIQUE sobre caja_movimientos.tesoreria_movimiento_id (DDL 0001).

## Reglas que siguen dependiendo del backend o de verificación específica

1. Bloqueo transaccional para impedir sobreaplicación concurrente de pagos contra saldo del pago/documento.
2. Un único movimiento financiero principal por cobro/cuenta de fondos, con comisiones, retenciones y devoluciones separados; la relación caja/tesorería ya está protegida por UNIQUE en SQL.
3. Asignación de secuencias por sucursal/año mediante contador/bloqueo, además del índice único ya existente.
4. Bloqueo de entrega ante pruebas obligatorias de calidad fallidas y auditoría de excepciones.
5. Rechazo de confirmaciones de caja, pagos, stock definitivo y fiscalidad desde sincronización offline.
6. Replay idempotente desde el servicio: devolver la operación original, no limitarse a rechazar una clave UNIQUE duplicada; la prueba SQL solo verifica unicidad y conservación del movimiento original.
7. Matriz efectiva de permisos por acción, sucursal y dato sensible; alcance global o limitado de administradores secundarios.
8. Reconciliación periódica de existencias contra el ledger y pruebas concurrentes reales de reserva/consumo/liberación.
9. Sesiones de caja: el diccionario exige no abrir dos sesiones simultáneas en el mismo puesto/caja salvo configuración explícita. El DDL actual no define dónde se almacena esa excepción ni contiene índice parcial/trigger que aplique la regla; no se inventa un flag ni se agrega un índice que impida la excepción.
10. Puntos de venta fiscales: el diccionario exige unicidad por emisor/ambiente/número durante la vigencia. El DDL actual valida número positivo y evita repetir el número de comprobante dentro de la misma configuración/punto/tipo, pero no evita solapamientos de vigencia entre configuraciones del mismo emisor. Falta fijar la semántica de los límites de vigencia y serializar altas/cambios concurrentes antes de agregar la restricción.
11. Consistencia del ambiente entre configuración fiscal y punto de venta: ambos almacenan `ambiente`, pero no hay un CHECK/FK compuesto que garantice igualdad. El diccionario no define aún si un punto puede migrar de ambiente o requiere una nueva identidad; no se impone esa regla por inferencia.

## Decisiones comerciales/contables y de operación todavía abiertas

- Anticipos, saldos a favor, notas de crédito, devoluciones parciales y pagos mixtos.
- Catálogo definitivo de medios de pago y cuentas de tesorería.
- Valores de tarifas Comisión/Gremio, base de cálculo y redondeos.
- Reglas fiscales por régimen y comprobante, a validar con contador antes de homologación ARCA.
- Política de vencimiento y liberación automática de reservas; excepción de stock negativo y depósito de cuarentena.
- Umbral de obsolescencia de listas de proveedor y moneda de referencia.
- Alcance por sucursal de los administradores secundarios.
- Retención/cifrado de datos personales, identificadores, credenciales temporales y documentos laborales.
- Numeración para documentos distintos de órdenes cuando todavía no exista una regla confirmada.

## Próximo proceso técnico

1. Mantener la secuencia PostgreSQL consolidada y la rama de auditoría sincronizadas en las reglas de inventario; no duplicar PR #9 y PR #8.
2. Añadir únicamente constraints SQL respaldados por reglas inequívocas del diccionario, con fixtures sintéticos, casos de rechazo y ROLLBACK.
3. Cerrar la revisión de constraints pendientes; clasificar explícitamente lo que requiere bloqueo transaccional o decisión comercial.
4. Después del cierre de integridad, completar pruebas de concurrencia y transacciones del Backend central para inventario, pagos, caja, ventas y devoluciones.
5. Completar contratos OpenAPI, pruebas E2E, seguridad y staging antes de cualquier aceptación. Las integraciones ARCA, Mercado Pago/Point y bancos permanecen sin conexión productiva.

## Criterio de cierre

La integridad de base de datos se considera cerrada cuando el esquema se crea desde una base vacía, todas las migraciones y pruebas SQL relevantes pasan en CI para el head exacto, las relaciones críticas tienen FKs/constraints tipados y no quedan brechas estructurales conocidas sin clasificar. Las reglas de concurrencia y coordinación entre módulos deben estar especificadas como contratos backend; las decisiones comerciales/contables permanecen pendientes hasta confirmación y no se codifican por inferencia.

## Integración de integridad de inventario en Etapa 3

La integridad del ciclo de reservas se incorpora en la secuencia consolidada como 0020_inventory_lifecycle_integrity.sql, 0021_inventory_reservation_state_integrity.sql y 0022_inventory_reservation_initial_state.sql. Su suite es 0013_inventory_reservation_lifecycle.sql, separada de 0012_bank_reconciliation_integrity.sql. La jerarquía de categorías se protege con 0023_product_category_hierarchy_integrity.sql y se prueba en 0014_product_category_hierarchy_integrity.sql. Las pruebas 0005 y 0008 cubren escenarios sintéticos e idempotencia; las suites 0013–0014 cubren reserva, consumo parcial/total, liberación, disponibilidad, stock no negativo, idempotencia, estados iniciales inválidos, rechazo de ciclos/auto-referencias e inmutabilidad del ledger, con fixtures y ROLLBACK.


## Hallazgo H-10 — Integridad de consumo y estados terminales

La migración 0021 de la secuencia consolidada aplica la misma corrección validada en la rama de auditoría:
- Todo movimiento `consumo_reparacion` exige `reserva_id`.
- Una reserva solo puede pasar a `consumida` cuando el ledger suma exactamente la cantidad original.
- Las reservas consumidas/liberadas no pueden reabrirse.
- La prueba SQL 0013 incluye fixtures sintéticos, rechazos y consumo total válido dentro de la suite que termina en `ROLLBACK`.

No se define la transición automática a `vencida`; la política de expiración continúa pendiente.


## Hallazgo H-11 — Estado inicial de las reservas

La migración 0022 exige que una reserva nueva se inserte únicamente como `activa`; no permite crearla directamente como consumida, liberada o vencida. La prueba SQL 0013 verifica explícitamente el rechazo de los tres estados iniciales no activos. La política de vencimiento y su transición automática siguen pendientes.


## Consolidación transversal de integración — 2026-11-30

Se preparó una rama de integración aislada a partir del cierre Web/Android de PR #39, incorporando los cambios estructurales de PR #40, PR #31 y la cobertura SQL de PR #42 sin modificar `main`.

### Secuencia de migraciones resultante

- `0063_order_spare_parts_lifecycle.sql`: conserva la revisión de PR #40 que reutiliza la clave compuesta ya creada por `0048`, evitando un índice único duplicado.
- `0064`–`0067`: ubicaciones QR, cancelación de necesidades, depósito único con zonas internas y custodia física.
- `0068_inventory_custody_movement_direction.sql`: admite el sentido `consumo` para el movimiento específico de custodia.
- `0069_inventory_workshop_quarantine_origin.sql`: permite el origen múltiple exclusivamente para cuarentena de taller con sus referencias obligatorias.
- `0070_order_budget_receivables.sql`: genera la deuda activa de la orden desde el presupuesto autorizado, evitando duplicar una deuda activa existente.
- `0071_spare_part_relational_integrity.sql`: renumera el cierre relacional de PR #40 para eliminar la colisión con 0068.
- `0072_budget_authorization_immutability.sql`: renumera la inmutabilidad de presupuestos de PR #31 para ubicarla después de la secuencia de cierre técnico.

### Suites SQL preservadas

- `0013_inventory_reservation_lifecycle.sql`: versión ampliada de PR #42 con replay idempotente, consumo terminal, saldos no negativos, proyección y rollback.
- `0033_budget_authorization_immutability.sql`: prueba de versiones, renglones y respuestas inmutables.
- `0033_reception_attachment_integrity.sql` y `0034_reception_idempotency.sql`: verificaciones estructurales de adjuntos e idempotencia de recepción.
- `0034_polymorphic_reference_integrity.sql`: prueba de referencias tipadas y rollback.
- `0035_employee_position_backfill_legacy_fixture.sql` y `0036_employee_position_backfill_assertions.sql`: fixture histórico y aserciones del backfill; se ejecutan en una segunda base que recibe las migraciones en secuencia, sembrando el empleado antes de 0049 y verificándolo después de 0055.
- `0037_inventory_quarantine_integrity.sql`, `0038_supplier_returns_integrity.sql`, `0039_supplier_credit_notes_integrity.sql` y `0040_supplier_credit_note_reversals.sql`: aislamiento de cuarentena, devoluciones y notas de crédito/reversión.
- `0041_spare_part_custody_relational_integrity.sql`: integridad de requerimientos, reservas, custodia, movimientos y ubicaciones; su referencia de migración se actualiza a 0071.
- La suite `0013_inventory_reservation_lifecycle.sql` integra también las comprobaciones adicionales de PR #31 sobre las dos FK tipadas de devoluciones de cliente/proveedor y los rechazos de referencias inexistentes; se evita mantener una segunda copia completa de la misma suite.

Se corrigió una omisión de cobertura: las seis suites 0033 de adjuntos, 0034 de idempotencia de recepción y 0037–0040 no estaban invocadas por ninguno de los dos workflows. Ahora ambos workflows las ejecutan explícitamente. También se agregó a PostgreSQL CI la ruta histórica separada para 0035/0036. En conjunto, `validate-postgres-schema` y `backend-ci` invocan las 47 rutas SQL presentes en `db/tests`; las rutas duplicadas por prefijo (0033/0034) se llaman por nombre completo para evitar ambigüedad.

Los workflows quedaron actualizados en la rama candidata, pero no se ejecutaron GitHub Actions ni PostgreSQL/Maven local sobre este HEAD. Por tanto, esto corrige la cobertura declarada y configurada; no certifica que las migraciones o pruebas hayan pasado.

### Contrato de autenticación y asignación laboral

La provisión de cuentas de empleados exige exactamente una asignación laboral vigente a la fecha actual, cuya sucursal esté activa y coincida con la sucursal y puesto solicitados. Se bloquea la fila de asignación durante la validación y se rechaza el alta si falta, venció, está duplicada, corresponde a una sucursal inactiva o no coincide con el puesto. La asignación laboral debe registrarse antes de crear el acceso.

La prueba de autenticación usa una base dedicada `dimension_tech_auth_test` como fallback local, `DB_URL` en CI y una barrera por nombre de base antes de ejecutar `DROP SCHEMA ... CASCADE`.

### Estado de verificación

Esta rama es una consolidación candidata revisada estáticamente. La numeración, rutas de workflow, nombres de archivos, contratos DTO de inventario y correspondencia de campos Web/Android/Backend fueron inspeccionados. La ejecución de PostgreSQL, Maven, TypeScript y Gradle queda pendiente de validación local; no se atribuye éxito a pruebas no ejecutadas.


## Correcciones de paridad e integridad — 2026-12-01

La rama candidata `integration/stage4-final-audit-20261130` se mantiene en la PR #43, abierta y en borrador, con base en `work/finalization-web-android`. La cadena de dependencias continúa siendo PR #27 → #32 → #37 → #38 → #39 → #43; no son entregas independientes. PR #9, #3, #33 y #7 siguen sin considerarse listas por conflictos o por estar reemplazadas por etapas posteriores.

### Flujos financieros Android agregados

- Cobro y consulta de saldo de órdenes de reparación mediante `GET/POST /api/v1/orders/{orderId}/payments`.
- Consulta y aplicación de créditos de clientes en ventas.
- Cancelación de ventas mediante `GET /api/v1/sales/{saleId}/cancellation-lines` para recuperar únicamente cantidades pendientes y `POST /api/v1/sales/{saleId}/cancel` para anularlas. Android admite los modos válidos `SALDO_FAVOR` y `MISMO_MEDIO`, con sesión de caja obligatoria para medios originales.
- Inicio, consulta y cancelación de cobros Point en sandbox.
- Depósito Caja → Banco y reversión de transferencias bancarias.
- Las opciones de cobro manual excluyen medios que requieren confirmación externa; las pantallas se muestran según permisos.

### Estado de cuenta integral del cliente

Se agregó `GET /api/v1/customers/{customerId}/account`. Devuelve documentos de deuda y crédito, pagos y compensaciones netas, y saldos agrupados por moneda. Los documentos anulados no generan saldo. La consulta respeta permisos de clientes/ventas por sucursal; las notas de crédito heredan la sucursal del documento original relacionado. Los documentos sin sucursal se excluyen de la vista de usuarios no administradores y la respuesta informa si la vista es parcial. La pantalla Android muestra el detalle documental y los saldos por moneda.

### Identidad inmutable de ubicaciones QR

La migración 0071 protege la identidad de producto, depósito y token QR de una ubicación. Se corrigió `InventoryLocationService.assignProduct`: el cambio de SKU ya no actualiza el registro vinculado al QR anterior. Si la ubicación está vacía y no tiene reservas, custodia ni devoluciones pendientes, se inactiva el registro anterior y se crea una ubicación nueva con código y QR nuevos. El nuevo payload QR codifica código de sucursal + SKU + token y el backend valida esos datos contra la ubicación; los QR antiguos con token opaco siguen aceptándose por compatibilidad. Si conserva existencias o referencias operativas, el cambio se rechaza. Se agregó una prueba de integración contra el esquema completo para comprobar rechazo con stock, reemplazo seguro, inmutabilidad del SKU anterior y revocación del QR viejo.

### Pruebas agregadas y límite de validación

Se agregaron pruebas de contrato para el endpoint de estado de cuenta y las líneas pendientes de cancelación, además de una prueba de integración de reemplazo de ubicación QR con rechazo de stock y manipulación de payload. Las suites SQL 0033, 0034 y 0041 siguen incluidas. Se añadió `.github/workflows/frontend-ci.yml` para typecheck, Vitest y build cuando una PR apunte a `main`; no se ejecutó. El repositorio aún no contiene `frontend/package-lock.json`, por lo que el workflow usa `npm install` y la fijación reproducible de dependencias sigue pendiente.

**No se ejecutaron** Maven, TypeScript, Gradle ni las suites SQL para el HEAD actual. No se ejecutaron jobs de GitHub Actions. GitHub registró 107 intentos automáticos de Backend/Android con `startup_failure`; los dos runs más recientes consultados muestran cero jobs; después se restringieron los disparadores de PR de esos workflows a base `main`, evitando que esta rama de integración vuelva a iniciarlos antes de la validación local. Los cambios fueron revisados estáticamente y no deben presentarse como compilación o validación funcional aprobada. La validación pendiente debe ejecutarse en la copia local existente de Ubuntu/WSL antes de declarar la candidata lista.

### Correcciones adicionales de DTO financiero

La comparación de records Backend con DTO Retrofit detectó desajustes que no eran errores de ruta:

- Compras: Android esperaba `received/accepted/rejected` en el detalle de la orden, mientras Backend devuelve `ordered/cancelled/unitCost/subtotal`. También faltaban `subtotal/taxes/shipping` en la cabecera y `purchaseRequestId` en la solicitud. Se alinearon los DTO.
- Conciliación: los contadores Backend son `long`; Android ahora usa `Long` y no `Int`.
- Candidatos de conciliación: se retiró `description` del DTO Android porque el record Backend no lo devuelve.
- Nota de crédito de proveedor: se incorporó `payloadHash` que forma parte del record Backend.

La revisión de los campos principales de caja, ventas, compras, proveedores, tesorería, conciliación, Point y cobros de orden se hizo contra los records del Backend. La compilación Kotlin/serialización real sigue pendiente de ejecutar localmente.

## Cobertura adicional de constraints — 2026-12-01

- En la suite `0013_inventory_reservation_lifecycle.sql` se agregó una inspección de `pg_constraint`: exige que `ck_existencias_no_negativas` esté validado y contenga los cuatro límites explícitos `>= 0` (físico, reservado, bloqueado y disponible). Esto complementa los intentos de actualización negativa, que por sí solos podían fallar por otra parte del CHECK combinado.
- En `0034_polymorphic_reference_integrity.sql` se reemplazó el conteo por nombre por una comprobación de las 19 FK tipadas: tabla/columna de origen, tabla/columna destino, esquema y estado validado. La lista se contrastó estáticamente con las definiciones de `0001_initial_schema_draft.sql`; los 19 mapeos coinciden.
- Commits de código: `e2be14bafcae7a3b40ba0e4a2917b35a15794883` y `60b473d3edcb72d3047242d2c9a35242e0a6cb84`. No se modificaron migraciones ni reglas comerciales.
- No se ejecutaron PostgreSQL ni Maven. Los workflows de esta rama están filtrados para no dispararse por push en `integration/stage4-final-audit-20261130` ni por pull request cuya base sea `work/finalization-web-android`; no se solicitó ni inició CI.
- La PR #43 sigue en borrador. La revisión estática no equivale a ejecución SQL, compilación ni validación funcional.

## Auditoría estática de secuencia y workflows — 2026-12-01

- En la candidata PR #43 se verificó el árbol completo: 72 migraciones numeradas consecutivamente de 0001 a 0072, sin números duplicados ni faltantes.
- Se encontraron 47 archivos de pruebas SQL. Los workflows PostgreSQL y Backend invocan los 47 por ruta explícita; no hay archivos de prueba sin invocación ni rutas referenciadas inexistentes. Existen prefijos repetidos en algunos nombres de prueba, pero los nombres de archivo son distintos y los workflows los invocan individualmente.
- La secuencia incluye las migraciones 0063–0072: ciclo de repuestos/custodia, sentido de consumo, origen de cuarentena, cuenta por cobrar de presupuesto, integridad relacional y presupuesto inmutable. La colisión histórica 0068/0046 está resuelta en esta candidata como 0071/0072.
- La rama de PR #43 tiene 83 commits por delante y 0 por detrás de su base `work/finalization-web-android`; no se rebasó ni fusionó. Su HEAD después de los dos commits de código y la primera actualización documental fue `55b32127196747b4d2f957c10fba482963e622e5`; esta sección añade solo trazabilidad documental.
- No se ejecutó CI, PostgreSQL, Maven, TypeScript ni Gradle. Los workflows están filtrados para no ejecutarse por push en esta rama ni por PR cuya base sea `work/finalization-web-android`. La secuencia está revisada estáticamente, no validada funcionalmente.


## Auditoría integral adicional — 2026-12-01

La revisión transversal detectó defectos de integridad y autorización que no debían haber llegado a la etapa de integración:

- Las asignaciones laborales podían solaparse porque los cambios cerraban el período anterior el mismo día en que comenzaba el nuevo. La migración `0074_employee_assignment_non_overlap.sql` incorpora una protección transaccional en base de datos. Los cambios de sucursal y puesto ahora preservan intervalos sin solapamiento y actualizan en el mismo registro los cambios ocurridos el mismo día. La autenticación y el contexto operativo rechazan empleados inactivos o con fecha de egreso.
- Las consultas y mutaciones de inventario podían competir con la reasignación de una ubicación. La migración `0073_inventory_location_reference_locking.sql` y el bloqueo de ubicación activa en `InventoryService` serializan estas operaciones.
- El estado de cuenta del cliente aceptaba `clientes.ver` como autorización financiera. Ahora exige permisos de ventas o caja, y las notas de crédito heredan el ámbito de sucursal del documento original.
- La clasificación de medios de pago dependía indebidamente de `requiere_confirmacion`. La política compartida identifica Mercado Pago/Point por proveedor o código incluso cuando el catálogo esté mal configurado, evitando registrar un cobro externo como efectivo o transferencia manual.
- Tesorería estaba expuesta de forma inconsistente entre interfaz y permisos. La web limita cuentas y operaciones financieras a administradores; Android incorpora navegación administrativa y selector explícito de sucursal mediante el endpoint administrativo de sucursales.
- Los reintentos podían generar una clave de idempotencia nueva en cada intento. Web centraliza claves persistentes para solicitudes POST con clave en cuerpo o cabecera; Android las conserva por cuenta, ruta y payload hasta recibir una respuesta exitosa.

Se añadieron las suites SQL `0044_inventory_location_reference_locking.sql` y `0045_employee_assignment_non_overlap.sql`, pruebas de autorización financiera, política de medios externos, idempotencia y regresiones de asignación laboral. Los workflows de esquema y backend las incluyen. No se ejecutaron Maven, TypeScript, Gradle ni PostgreSQL; la revisión de GitHub no se presenta como prueba de compilación o ejecución.

## Comparación funcional y alcance

La cobertura operativa se alinea con funciones de gestión de reparaciones, POS, inventario y compras que ofrece RepairDesk. Frente a sus funciones publicadas, siguen fuera del alcance actual la agenda de turnos, el auto check-in, la pantalla de cliente/firma digital, campañas de mensajería, fidelización y tarjetas regalo. Square for Retail publica además cobros offline, lectura de GTIN/códigos de barras, inventario sincronizado por sucursal y devoluciones/cambios completos; Dimensión Tech no debe declararse equivalente en esos puntos mientras no estén implementados y validados. ERPNext documenta un libro mayor con asientos balanceados de débito/crédito por transacción: el módulo actual de caja/tesorería y los saldos auxiliares de clientes/proveedores no equivalen a contabilidad de partida doble ni generan por sí solos Libro Diario, Libro Mayor, Balance y Estado de Resultados. Esa diferencia debe mantenerse explícita; no se debe presentar Tesorería como un ERP contable completo.

La comparación con proyectos públicos de GitHub también señala brechas de producto, no defectos de código: OpenRepairPOS publica agenda, seguimiento público del ticket, escaneo de códigos de barras, store credit y notificaciones; RepairShop Management System publica seguimiento público, mensajería automática y un flujo explícito de diagnóstico, presupuesto, reparación, QA y garantía. Dimensión Tech ya tiene el núcleo operativo y la trazabilidad de órdenes/repuestos, pero no debe darse por equivalente en portal de seguimiento, agenda, mensajería automática y escaneo comercial de códigos hasta implementarlos y probarlos. Estas comparaciones se basan en el alcance declarado en sus repositorios, no en una auditoría independiente de su calidad o seguridad.


## Actualización de estado verificado — 2026-12-04

Esta sección reemplaza los estados históricos anteriores cuando describen PR #9 o PR #43 como abiertas, o cuando indican que la secuencia consolidada aún no tiene validación CI.

### Referencias Git verificadas

- La PR #2 está cerrada y fusionada desde 2026-11-13. Su HEAD histórico fue `db5e0809115eace616488c1bc995e571bc2771aa`; la ejecución `43499656682` valida únicamente el alcance histórico de aquella PR.
- La PR #9 sobre `audit/integridad-relacional` está cerrada sin fusionar. Su HEAD histórico fue `d5b79f258853ef8fc5416153b9d53384dee25952`. No se debe reabrir ni copiar sus migraciones históricas sin reconciliación.
- La PR #43 fue fusionada a `main` el 2026-12-04. El merge commit es `5d382f35adff7922ebba63e7852eef44ef615877`. Esta fusión ocurrió fuera de esta actualización; no se ejecutó ninguna operación de merge durante la presente auditoría.
- El HEAD de `main` consultado durante esta auditoría es `fcffc17cd2648253612264faa3f7dbb0bd920b3d`. La comparación entre el merge commit de PR #43 y este HEAD muestra nueve commits posteriores y ningún cambio en `db/migrations/**` ni `db/tests/**`.

### Evidencia CI de la secuencia consolidada

Sobre el merge commit exacto `5d382f35adff7922ebba63e7852eef44ef615877`:

- PostgreSQL CI: ejecución `47320660822`, conclusión **SUCCESS**. El job `validate-postgres` aplicó las migraciones desde bases vacías y ejecutó las suites de inventario sintético, idempotencia y ciclo de reservas, además de las validaciones históricas de asignaciones laborales.
- Backend CI: ejecución `47320660843`, conclusión **SUCCESS**. El job `test-backend` completó las validaciones SQL configuradas, Maven y las pruebas de integración PostgreSQL; el job Android también terminó SUCCESS en esa ejecución.
- La suite `db/tests/0013_inventory_reservation_lifecycle.sql` se ejecutó en PostgreSQL CI y terminó correctamente. Usa fixtures sintéticos y `BEGIN/ROLLBACK`; verifica reserva, consumo parcial y total, liberación, disponibilidad, idempotencia, estados terminales, límites no negativos e inmutabilidad del ledger.
- La misma suite declara que la actualización directa de la proyección representa los efectos esperados y no reemplaza las pruebas concurrentes del servicio backend.

Sobre el HEAD posterior de `main`, `fcffc17cd2648253612264faa3f7dbb0bd920b3d`:

- Backend CI, ejecución `47338541128`: job `test-backend` **SUCCESS**, incluyendo Maven e integración PostgreSQL.
- El job Android de esa ejecución seguía en curso al momento de esta revisión; no se declara aprobado en esa ejecución.
- No hubo cambios posteriores a PR #43 en las migraciones ni suites SQL, por lo que la aprobación PostgreSQL del merge commit cubre el contenido de base de datos presente en el HEAD consultado.

### Criterio y límites de cierre

Se considera aprobado el gate de esquema y suites SQL para la secuencia consolidada 0001–0075, con la evidencia CI indicada. Esto no certifica por sí solo concurrencia real de los servicios, replay idempotente desde cada API, reconciliación periódica del ledger ni reglas de negocio aún abiertas.

Siguen clasificadas como decisiones o contratos pendientes, no como constraints omitidos inadvertidamente:

1. Sesiones de caja simultáneas por caja/puesto y la excepción configurable permitida.
2. Solapamiento de vigencias de puntos de venta fiscales, incluidos límites y serialización concurrente.
3. Igualdad de ambiente entre configuración fiscal y punto de venta, hasta decidir si el cambio de ambiente conserva identidad o requiere una nueva.
4. Política de expiración de reservas, excepción de stock negativo, depósitos de cuarentena y tratamiento de productos que no controlan stock.
5. Reglas comerciales/contables de anticipos, saldos a favor, notas de crédito, devoluciones parciales, pagos mixtos, tarifas y redondeos.

El siguiente trabajo autorizado por la secuencia del proyecto es completar y validar los contratos transaccionales del Backend central. Las integraciones productivas ARCA, Mercado Pago/Point y bancos permanecen separadas y no se consideran conectadas por estas pruebas.

Esta actualización es documental. No modifica migraciones, datos, producción ni configuración de despliegue.
