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

## Consolidación transversal de migraciones y suites SQL — 2026-11-30

La rama de auditoría consolidada parte del cierre técnico Web/Android y mantiene main sin modificaciones. Se normalizaron las secuencias que estaban en ramas paralelas:

- 0063_order_spare_parts_lifecycle.sql: conserva la definición de PR #40, reutilizando la clave compuesta creada por 0048 en lugar de crear un índice duplicado sobre orden_intervenciones(id, orden_id).
- 0068_inventory_custody_movement_direction.sql, 0069_inventory_workshop_quarantine_origin.sql y 0070_order_budget_receivables.sql: se conservan en ese orden desde el cierre técnico.
- 0071_spare_part_relational_integrity.sql: incorpora el cierre relacional de PR #40 después del ciclo de custodia.
- 0072_budget_authorization_immutability.sql: incorpora la inmutabilidad de versiones y renglones de presupuesto después de la secuencia de repuestos.

Las suites SQL quedaron con identificadores únicos:
- 0033_reception_attachment_integrity.sql y 0034_reception_idempotency.sql permanecen en la secuencia de recepción.
- 0041_spare_part_custody_relational_integrity.sql.
- 0042_polymorphic_reference_integrity.sql.
- 0043_budget_authorization_immutability.sql.

La prueba 0013_inventory_reservation_lifecycle.sql combina la cobertura de ambas ramas de auditoría: replay idempotente de reserva y consumo, consumo terminal, saldos y proyección, restricciones de cantidades, FK tipadas de devoluciones, append-only del ledger, TRUNCATE CASCADE y verificación posterior del rollback.

Los workflows Backend y PostgreSQL se actualizaron para incluir las suites 0033, 0034 y 0037–0043. Las pruebas especiales 0035/0036 siguen ligadas al escenario de migración histórica, no al lote genérico.

**Alcance de esta actualización:** consolidación estática de archivos, numeración, referencias y pasos de validación. No se ejecutaron migraciones, PostgreSQL, Maven, Web ni Android; tampoco se ejecutaron GitHub Actions. La rama no se fusionó ni desplegó.
## Consistencia temporal de asignaciones y bloqueo de ubicaciones — 2026-11-30

Se alineó AuthService y AdministrationController con la regla del diccionario: una asignación laboral está vigente cuando su fecha de inicio ya llegó y su fecha de fin es nula o no anterior al día actual. Se actualizaron autenticación de sesión, permisos efectivos, contexto de trabajo, listados administrativos, altas, transferencias, cambios de puesto y bajas.

Las operaciones que crean o cambian asignaciones bloquean primero el legajo del empleado. Transferencia y cambio de puesto respetan el orden de bloqueo legajo → cuenta, compatible con la baja administrativa, y rechazan asignaciones futuras que se superpondrían con una nueva vigencia abierta.

El backfill 0055 y su assertion 0036 también usan el rango temporal, evitando convertir una asignación futura en el puesto vigente del empleado.

Se agregó 0073_inventory_location_reference_locking.sql: los triggers de reserva, custodia, movimientos y devoluciones bloquean la fila de ubicación antes de validar su estado; el backend también bloquea la ubicación activa antes de modificar su saldo. Así, una inactivación concurrente se serializa con las operaciones que crean referencias físicas.

Se agregó 0044_inventory_location_reference_locking.sql para verificar la presencia de esos bloqueos y triggers. Esta prueba es estructural: no sustituye una prueba concurrente con dos sesiones PostgreSQL.

El alcance sigue siendo revisión y cambios estáticos en la rama de consolidación. No se ejecutaron PostgreSQL, Maven, TypeScript, Gradle ni GitHub Actions.
## Contratos Web/Android y aislamiento de pruebas

Se alineó Android con el contrato de ventas del backend para consultar créditos disponibles por cliente y sesión de caja, y aplicarlos total o parcialmente en una venta junto con otros medios de pago. La pantalla valida importe positivo, saldo disponible y precisión de dos decimales; la cantidad respeta hasta cuatro decimales.

Se verificaron estáticamente las rutas Retrofit de OperationsApi y FinanceApi contra los controladores backend correspondientes: las 97 rutas móviles tienen correspondencia en backend, incluidas las rutas de créditos a favor añadidas. Los flujos de ARCA, Mercado Pago Point y pagos de órdenes permanecen en Web/Admin según la superficie actual del producto; no se inventaron endpoints móviles equivalentes.

AuthServiceIntegrationTest usa DB_URL en CI o una base local separada dimension_tech_auth_test. Antes de ejecutar DROP SCHEMA dimension_tech CASCADE verifica tanto current_database como current_user; solo admite dimension_tech_test/dimension_test y dimension_tech_auth_test/dimension_tech_test_runner. La URL del esquema completo no se reutiliza para esta prueba destructiva.
## Protección de sucursales activas y asignaciones de empleados

Las altas, asignaciones laborales y transferencias ahora bloquean el legajo y luego la sucursal de destino antes de confirmar que siga activa. La suspensión administrativa bloquea primero la sucursal y rechaza la operación si conserva empleados activos con asignación laboral vigente. Se evita así que una suspensión concurrente deje empleados sin una sucursal operativa o que un alta se confirme contra una sucursal recién suspendida.
Las asignaciones también bloquean la fila del puesto al validar el perfil activo. Esto se coordina con la baja administrativa del puesto: si la asignación gana el bloqueo, la baja ve al empleado y se rechaza; si la baja gana, la asignación ve el puesto inactivo y se rechaza. Se agregaron pruebas de integración para suspensión de sucursal y desactivación de puesto con empleados vigentes.
## Alineación de permisos de tesorería en Web

Se detectó que la navegación Web mostraba Tesorería y formularios de pago bancario a usuarios con `compras.ver`, aunque TreasuryService y los métodos de pago a proveedores exigen administrador. Se restringieron el módulo, el puesto y las acciones bancarias a administradores; también se deshabilitó la consulta de cuentas bancarias para el resto de usuarios. Las operaciones de compras y proveedores no bancarias permanecen disponibles según sus permisos propios.