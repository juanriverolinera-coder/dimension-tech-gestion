# Auditoría transversal de integridad — Dimensión Tech

Estado actualizado: 2026-11-16. Los hallazgos H-01 a H-08 que siguen debajo se conservan como historial de diseño; las secciones de estado y pendientes fueron revisadas contra las migraciones y ejecuciones CI actuales.

## Estado verificado del repositorio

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

## Reglas estructurales materializadas en SQL y cubiertas por CI

- XOR persona/organización en clientes y proveedores; XOR de titular en autorizaciones/personas vinculadas; coherencia de tercero y origen en cuenta corriente (migración 0002).
- Consistencia entre modelo y marca del equipo mediante FK compuesta (0002).
- Orígenes tipados y cardinalidad máxima de origen en tareas, alertas, notificaciones y outbox (0002). La política de qué eventos se pueden confirmar offline sigue siendo un contrato de servicio.
- Existencias no negativas y disponibilidad igual a físico menos reservado menos bloqueado (0002); ciclo de reserva, consumo parcial, liberación, estados terminales, ledger append-only y reserva inicial activa (0020–0022).
- Numeración única de órdenes por sucursal/año (0012). La asignación concurrente de la siguiente secuencia debe usar bloqueo/contador transaccional en el servicio; no usar MAX()+1.
- Importes positivos, coherencia de monedas y tipos/sentidos en varias entidades de pagos/tesorería (0002 y migraciones posteriores). Los índices de idempotencia para pagos, inventario, recepciones, tesorería, ventas y conciliación tienen pruebas SQL específicas.
- Conciliación bancaria con idempotencia, claves externas únicas por conciliación y vínculo único de movimiento conciliado (0018).
- Movimientos de inventario confirmados inmutables; las correcciones deben registrarse como movimientos compensatorios (0020).
- Jerarquía de categorías acíclica, protegida por trigger recursivo y advisory lock transaccional (0023).
- Vínculo caja/tesorería sin duplicación mediante índice UNIQUE sobre caja_movimientos.tesoreria_movimiento_id (DDL 0001).

## Reglas que siguen dependiendo del backend o de verificación específica

1. Bloqueo transaccional para impedir sobreaplicación concurrente de pagos contra saldo del pago/documento.
2. Un único movimiento financiero principal por cobro/cuenta de fondos, con comisiones, retenciones y devoluciones separados; la relación caja/tesorería ya está protegida por UNIQUE en SQL.
3. Impedir modificaciones de una versión de presupuesto una vez vinculada a una autorización/aceptación; la FK a presupuesto_versiones ya identifica la versión exacta.
4. Asignación de secuencias por sucursal/año mediante contador/bloqueo, además del índice único ya existente.
5. Bloqueo de entrega ante pruebas obligatorias de calidad fallidas y auditoría de excepciones.
6. Rechazo de confirmaciones de caja, pagos, stock definitivo y fiscalidad desde sincronización offline.
7. Replay idempotente desde el servicio: devolver la operación original, no limitarse a rechazar una clave UNIQUE duplicada.
8. Matriz efectiva de permisos por acción, sucursal y dato sensible; alcance global o limitado de administradores secundarios.
9. Reconciliación periódica de existencias contra el ledger y pruebas concurrentes reales de reserva/consumo/liberación.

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
- `0034_polymorphic_reference_integrity.sql`: prueba de referencias tipadas y rollback.
- `0041_spare_part_custody_relational_integrity.sql`: prueba de integridad de requerimientos, reservas, custodia, movimientos y ubicaciones; su referencia de migración se actualiza a 0071.
- La suite `0013_inventory_reservation_lifecycle.sql` integra también las comprobaciones adicionales de PR #31 sobre las dos FK tipadas de devoluciones de cliente/proveedor y los rechazos de referencias inexistentes; se evita mantener una segunda copia completa de la misma suite.

El workflow PostgreSQL de la rama incluye la ejecución explícita de las suites 0033, 0034, 0041 y 0042, además de las suites ya configuradas. No se ejecutó GitHub Actions ni se afirma que las migraciones o pruebas hayan pasado.

### Contrato de autenticación y asignación laboral

La provisión de cuentas de empleados exige exactamente una asignación laboral vigente a la fecha actual, cuya sucursal esté activa y coincida con la sucursal y puesto solicitados. Se bloquea la fila de asignación durante la validación y se rechaza el alta si falta, venció, está duplicada, corresponde a una sucursal inactiva o no coincide con el puesto. La asignación laboral debe registrarse antes de crear el acceso.

La prueba de autenticación usa una base dedicada `dimension_tech_auth_test` como fallback local, `DB_URL` en CI y una barrera por nombre de base antes de ejecutar `DROP SCHEMA ... CASCADE`.

### Estado de verificación

Esta rama es una consolidación candidata revisada estáticamente. La numeración, rutas de workflow, nombres de archivos, contratos DTO de inventario y correspondencia de campos Web/Android/Backend fueron inspeccionados. La ejecución de PostgreSQL, Maven, TypeScript y Gradle queda pendiente de validación local; no se atribuye éxito a pruebas no ejecutadas.


## Brechas de paridad de contratos Web/Android — 2026-11-30

La comparación estática de rutas Backend con `FinanceApi.kt` y `OrderPaymentPanel.tsx` detectó operaciones que existen en Backend/Web pero no tienen una operación Android equivalente:

- Cobros y consulta de la cuenta de una orden autorizada: `GET/POST /api/v1/orders/{orderId}/payments`.
- Consulta y aplicación de créditos de clientes: `GET /api/v1/sales/customers/{customerId}/credits`.
- Anulación de una venta: `POST /api/v1/sales/{saleId}/cancel`.
- Transferencia de efectivo de caja a banco y reversión de transferencia bancaria: `POST /api/v1/treasury/cash-to-bank` y `POST /api/v1/treasury/bank-transfers/{transferId}/reverse`.

Se alineó `FinanceApi.kt` con esos contratos: la solicitud de venta ahora incluye `creditDocumentId`/`creditAmount`; se agregaron DTO y métodos Retrofit para créditos disponibles, cancelación de venta, cobro/consulta de cuenta de orden, inicio/consulta/cancelación de Mercado Pago Point en sandbox, transferencia caja-banco y reversión bancaria. Los paths, query parameters, body fields y header de idempotencia se contrastaron con los controladores Backend. No se agregaron pantallas incompletas: los flujos visuales Android de cobro de orden, aplicación de crédito, cancelación y transferencias especiales siguen pendientes de integración en sus pantallas.

Además, el contrato de estado de cuenta integral del cliente permanece documentado pero no implementado: no hay endpoint unificado para deudas, cobros, créditos, compensaciones y reversiones. No se debe confundir con la consulta limitada de créditos disponibles.

Estas brechas no bloquean la compilación de la rama candidata, pero sí impiden declarar paridad funcional completa entre Web y Android.


### Correcciones adicionales de DTO financiero

La comparación de records Backend con DTO Retrofit detectó desajustes que no eran errores de ruta:

- Compras: Android esperaba `received/accepted/rejected` en el detalle de la orden, mientras Backend devuelve `ordered/cancelled/unitCost/subtotal`. También faltaban `subtotal/taxes/shipping` en la cabecera y `purchaseRequestId` en la solicitud. Se alinearon los DTO.
- Conciliación: los contadores Backend son `long`; Android ahora usa `Long` y no `Int`.
- Candidatos de conciliación: se retiró `description` del DTO Android porque el record Backend no lo devuelve.
- Nota de crédito de proveedor: se incorporó `payloadHash` que forma parte del record Backend.

La revisión de los campos principales de caja, ventas, compras, proveedores, tesorería, conciliación, Point y cobros de orden se hizo contra los records del Backend. La compilación Kotlin/serialización real sigue pendiente de ejecutar localmente.
