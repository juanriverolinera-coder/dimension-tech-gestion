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

 
## Auditoría de continuidad — 2026-11-26

### Estado del repositorio verificado antes de esta modificación

- `main`: `dd555105c73275b7b278d821054e5e3813e29891`.
- PR #2: cerrada y fusionada el 13/11/2026; no se reabrió.
- `audit/integridad-relacional`: `1c459733a92962bac9d6040fe25b336f5d164735`; PR #9 permanece abierta/en borrador y conserva la secuencia histórica 0017–0021.
- PR #38: abierta/en borrador, base `integration/stage4-android-web-reconciled`, head `4337441015d1b9e9f471682a8413a8c3c4a7962f`; incorpora las migraciones 0063–0067.
- PR #31: abierta/en borrador, separada de la secuencia de repuestos.
- No se rebasó la rama histórica ni se fusionó o desplegó ninguna PR.

### Hallazgos estructurales y corrección escrita

La revisión de 0063–0067 identificó:
1. Requerimientos de repuestos sin FK compuesta que garantizara la misma sucursal de orden y depósito.
2. Asociaciones entre requerimiento y reserva que solo tenían FK individuales, sin asegurar igualdad de orden, SKU, depósito, intervención ni límite de cantidad.
3. Identidad de custodia modificable después del retiro.
4. Movimientos de custodia que validaban zona/SKU/depósito, pero no el alcance exacto de la custodia.
5. Conciliación de saldos que solo se disparaba desde `inventario_ubicacion_existencias`, no desde el saldo global ni desde cambios de zona/estado.
6. Falta de protección append-only para los historiales de requerimientos/ubicaciones y las asociaciones de reservas.

Se escribió la migración `0068_spare_part_relational_integrity.sql` y la prueba `0041_spare_part_custody_relational_integrity.sql` en la rama `fix/postgres-spare-parts-integrity-20261126`, basada en el head exacto de PR #38. La prueba incluye fixtures sintéticos, rechazos aislados y rollback.

El workflow PostgreSQL se amplió para ejecutar la suite sobre push de esa rama y pull requests cuya base sea `feature/order-spare-parts-lifecycle` o `integration/stage4-android-web-reconciled`; también se agregó `workflow_dispatch` y el paso SQL 0041.

### Estado de validación

- Código de migración y prueba: escrito; pendiente de ejecución PostgreSQL real.
- CI anterior de PR #38: `startup_failure` en las ejecuciones 45613472622 (Backend) y 45613474422 (Android), sin jobs ejecutados.
- CI anterior de la rama de auditoría: 45615511888 terminó FAILURE sin steps; el log devolvió `BlobNotFound`. No valida el código nuevo.
- La nueva ejecución debe comprobar migraciones 0001–0068 desde base PostgreSQL 16 vacía y las pruebas SQL, incluida 0041. No se debe declarar aprobada hasta tener job y steps SUCCESS sobre el head exacto.

### Pendientes

- Ejecutar y corregir cualquier fallo real de migración 0068 o prueba 0041.
- Completar prueba de la ruta de devolución a cuarentena vinculada a la misma custodia y devolución de taller.
- Ejecutar concurrencia real de reservas, consumos, retiros, devoluciones y actualizaciones de saldo.
- Reconciliar periódicamente el ledger contra existencias globales y por ubicación.
- Mantener separadas las decisiones comerciales aún abiertas (vencimiento de reservas, excepciones de stock, anticipos, pagos mixtos, reglas fiscales y caja).

El Backend central no debe declararse completo ni recibir nuevas funcionalidades de dominio hasta que la integridad PostgreSQL esté validada por CI en el head exacto y los pendientes estructurales estén cerrados o clasificados. No se fusionó, desplegó ni modificó producción.

## Continuación de auditoría — 2026-11-28

### Estado de referencias antes de continuar

- `main`: `dd555105c73275b7b278d821054e5e3813e29891`.
- PR #2 está cerrada y fusionada el 13/11/2026; su head histórico fue `db5e0809115eace616488c1bc995e571bc2771aa`. No se reabrió.
- La rama `audit/integridad-relacional` conserva el head `1c459733a92962bac9d6040fe25b336f5d164735`; PR #9 sigue abierta/en borrador. La rama está 29 commits adelante y 734 detrás de `main`, por lo que no se rebasó.
- PR #38 sigue abierta/en borrador sobre `integration/stage4-android-web-reconciled`, head `4337441015d1b9e9f471682a8413a8c3c4a7962f`.
- La continuación de las correcciones 0068/0041 permanece en `fix/postgres-spare-parts-integrity-20261126`, descendiente directo del head de PR #38. Se mantiene separada de la rama histórica para evitar mezclar secuencias divergentes.

### Revisión de migración 0068 y prueba 0041

La migración `0068_spare_part_relational_integrity.sql` añade:

- FKs compuestas para que orden, sucursal, depósito y requerimiento de repuestos conserven el mismo alcance.
- FKs compuestas y validación transaccional para asociar cada reserva al mismo requerimiento, orden, intervención, SKU y depósito.
- Identidad de custodia inmutable y relación tipada con la reserva y ubicación de origen.
- Validación de que cada movimiento conserve el alcance de la custodia y que la cuarentena apunte a una devolución de taller de la misma ubicación.
- Conciliación diferida entre cantidades de custodia y ledger de movimientos.
- Conciliación diferida entre existencias globales y por ubicación, incluyendo cambios de zona/estado, stock bloqueado en cuarentena y prohibición de saldos en ubicaciones inactivas.
- Protección append-only de historiales y asociaciones de reservas.

La prueba `0041_spare_part_custody_relational_integrity.sql` usa fixtures sintéticos, casos de rechazo aislados mediante subbloques PL/pgSQL y `BEGIN/ROLLBACK`.

### Corrección adicional de la prueba 0041

La revisión encontró que el caso de cuarentena con disponibilidad positiva intentaba capturar una restricción diferida sin ejecutar antes `SET CONSTRAINTS ... IMMEDIATE`. Eso podía dejar la validación pendiente hasta el final de la transacción y provocar que la prueba fallara por el propio `RAISE EXCEPTION` de aserción, no por la restricción que pretendía probar.

En el commit `16528f551c8930c896943959aebc984c1f678f17` se corrigió el caso para forzar `ct_inventario_ubicacion_saldos_conciliados` dentro del subbloque y restaurar el modo diferido después.

También se ampliaron las pruebas append-only para verificar:
- DELETE del historial de requerimientos.
- UPDATE y TRUNCATE del historial de ubicaciones.
- DELETE y TRUNCATE de asociaciones requerimiento/reserva.

La suite conserva `ROLLBACK`. El cambio está escrito; todavía requiere una ejecución PostgreSQL real sobre el head exacto.

### Estado de CI

La última ejecución previa sobre el head `5a1d60c6581d8157903545bdf49b44339dcfcf5e` fue [45826579615](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/45826579615): FAILURE. GitHub devolvió un job sin steps (`steps: null`); no se ejecutó PostgreSQL. No se interpreta como fallo funcional ni como aprobación.

El commit `16528f551c8930c896943959aebc984c1f678f17` es el primer head con la corrección de la suite 0041. Debe validarse con PostgreSQL 16 desde una base vacía, aplicando 0001–0068 y ejecutando 0041, además de las suites anteriores. Backend CI debe ejecutarse sobre el mismo head para comprobar la compatibilidad del esquema completo. No hay aprobación registrada para este commit al momento de esta actualización.

### Pendientes de cierre

1. Ejecutar PostgreSQL CI sobre el head exacto con migraciones 0001–0068 y suites SQL, incluida 0041.
2. Ejecutar Backend CI sobre el mismo head.
3. Revisar y corregir cualquier fallo real de migración o prueba; no confundir `startup_failure`/jobs sin steps con ejecución.
4. Completar pruebas de concurrencia real de reservas, retiros, consumos, devoluciones y saldos.
5. Reconciliar el resumen de requerimientos de repuestos con asociaciones, custodias y ledger; mantener separadas las reglas que requieren coordinación transaccional del servicio.
6. Continuar la revisión de constraints y reglas comerciales pendientes sin inferir vencimientos, excepciones de stock, anticipos, pagos mixtos ni reglas fiscales.

No se fusionó ni desplegó ninguna PR y no se modificó producción. El Backend central sigue sujeto al cierre de integridad PostgreSQL.

### Actualización de prueba de conciliación de custodia — 2026-11-28

En el commit `453f6f3527794912eb64c5a285ce7e8b934c8833` se agregó un caso negativo específico para `ct_inventario_custodia_ledger_conciliado`: intenta cambiar el resumen de custodia manteniendo válida la ecuación interna de cantidades, pero sin modificar el movimiento de cuarentena. La prueba fuerza la restricción diferida dentro de un subbloque PL/pgSQL, exige el rechazo y conserva el rollback exterior.

Verificación estática del archivo recuperado desde GitHub:
- Un `BEGIN` exterior y un `ROLLBACK` final.
- La prueba fuerza explícitamente `ct_inventario_ubicacion_saldos_conciliados` y `ct_inventario_custodia_ledger_conciliado` antes de capturar sus errores.
- Casos append-only para DELETE/UPDATE/TRUNCATE de historiales y DELETE/TRUNCATE de asociaciones.

### PR #40 y CI del head de código

Se abrió [PR #40](https://github.com/juanriverolinera-coder/dimension-tech-gestion/pull/40), en borrador, desde `fix/postgres-spare-parts-integrity-20261126` hacia `feature/order-spare-parts-lifecycle`. El head de código probado por el intento de CI es `453f6f3527794912eb64c5a285ce7e8b934c8833`.

- PostgreSQL push [46143825528](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46143825528) y pull_request [46143828928](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46143828928): FAILURE antes de ejecutar steps; ambos jobs informan `runner_id: 0`, `runner_name: ""`, `steps: []`.
- Backend [46143829746](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46143829746): startup_failure, sin jobs.
- Android [46143830572](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46143830572): startup_failure, sin jobs.

No se ejecutaron migraciones, SQL 0041, Maven ni Android. No se considera aprobado el head `453f6f3`; tampoco se atribuye un fallo funcional a SQL que no llegó a ejecutarse.

### Coordinación de numeración con PR #31

PR #31 conserva `0046_budget_authorization_immutability.sql`, mientras que la secuencia de PR #38/PR #40 ya usa `0046_reception_attachments_integrity.sql` y continúa hasta 0068. La comparación actual de `audit/budget-version-immutability` con `main` indica 24 commits adelante y 1 detrás. Antes de integrar ambas líneas, la migración de presupuesto debe renumerarse después de la última migración consolidada y actualizar workflows/documentación. No se reescribió ni fusionó ninguna de las dos ramas.


### Actualización de protección de ubicaciones — 2026-11-28

El commit `22d655cdfa845ef62a5c4e6698b52be8e4d58fff` amplía la migración 0068 con una protección inmediata: una ubicación no puede pasar a INACTIVA mientras conserve existencias, reservas activas, custodia pendiente o devoluciones en cuarentena/evaluación, incluso si su saldo proyectado es cero.

El commit `cf0d4503df937d9d20ed94964ae768a29000989d` amplía la prueba 0041 con un caso que crea una devolución de taller en estado `cuarentena` y, antes de registrar su movimiento de ingreso, intenta inactivar la ubicación de cuarentena con saldo cero. La prueba exige el rechazo de la operación. Mantiene fixtures sintéticos, subtransacción de rechazo y `BEGIN/ROLLBACK`.

### CI del head exacto `cf0d4503df937d9d20ed94964ae768a29000989d`

- PostgreSQL push [46145660415](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46145660415) y pull request [46145664267](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46145664267): FAILURE antes de ejecutar pasos; cada run tiene un job `validate-postgres` con `steps: null`.
- Backend [46145666138](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46145666138) y Android [46145665209](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46145665209): `startup_failure`, sin jobs.
- No se ejecutaron PostgreSQL, la suite SQL 0041, Maven ni Gradle. Estos resultados no prueban un fallo funcional del código y tampoco constituyen una aprobación.

La rama `fix/postgres-spare-parts-integrity-20261126` sigue en PR #40, abierta y en borrador, basada directamente en el head de PR #38. La integridad de 0068/0041 continúa pendiente de CI PostgreSQL 16 real desde una base vacía. No se fusionó, desplegó ni modificó producción.


### Riesgo de concurrencia pendiente — inactivación de ubicaciones

La revisión estática de `fn_validar_inactivacion_ubicacion_inventario` detecta referencias ya visibles al ejecutar el UPDATE, pero los caminos de alta de reservas, custodias y devoluciones no comparten todavía un protocolo explícito de exclusión mutua con el cambio de estado de la ubicación. La FK simple a `inventario_ubicaciones.id` y el `FOR KEY SHARE` usado por la validación de custodia no demuestran por sí solos que un INSERT concurrente quede serializado frente a un UPDATE de la columna no-clave `estado`.

Esto no se probó con dos sesiones PostgreSQL y no se declara un fallo reproducido. Queda como riesgo estático que debe resolverse o descartarse mediante una estrategia de bloqueo consistente y una prueba concurrente real antes de cerrar la integridad de 0068. También deben verificarse reservas activas/custodias/devoluciones pendientes que ya apunten a ubicaciones inactivas al momento de aplicar la migración.


### Reintento de CI — 2026-11-28

Se solicitó reintentar PostgreSQL sobre el run de pull request `46145664267`. GitHub creó el intento 2, pero volvió a finalizar en FAILURE con el job `validate-postgres` sin pasos (`steps: []`). No comenzó el contenedor PostgreSQL ni se aplicaron migraciones.

El reintento de Backend sobre `46145666138` fue rechazado por GitHub con HTTP 403: `This workflow run cannot be retried`. El run original continúa `startup_failure` y sin jobs. No se intentó modificar permisos ni configuración de facturación desde el repositorio.
