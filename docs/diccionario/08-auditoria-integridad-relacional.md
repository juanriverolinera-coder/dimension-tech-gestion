# Auditoría transversal de integridad — Dimensión Tech

> **Estado de continuidad — 2026-12-02:** PR #2 permanece cerrada y fusionada. La consolidación PostgreSQL está aislada en `db/postgres-integrity-consolidation-20261202`, creada desde `main` `dd555105c73275b7b278d821054e5e3813e29891`; el primer commit de esquema es `c7a7d765bd0d8afd91f71478322835b117d9f42d` y la actualización de trazabilidad es `3997d39825b0b2ae6e03c563eaf13dcfcce776b4`. No se modificó `main`, no se creó una PR que dispare Actions y no se ejecutó CI en GitHub.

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


## Actualización de integridad PostgreSQL — 2026-12-02

### Estado de ramas y trazabilidad

- `main`: `dd555105c73275b7b278d821054e5e3813e29891`; permanece sin modificaciones.
- PR #2: cerrada y fusionada en `research/integraciones-arca-mercadopago`; no se reabre.
- Rama `audit/integridad-relacional` / PR #9: HEAD `d5b79f258853ef8fc5416153b9d53384dee25952`; 31 commits adelante y 734 detrás de `main`, con historia divergente. Sus migraciones 0017–0021 son una línea histórica que no debe copiarse encima de las migraciones consolidadas 0020–0023 de `main`.
- PR #43: HEAD `a7a22480c20007e77a4a5daed6bff1e9723e047a`, basada en `work/finalization-web-android`; la comparación con `main` informa 946 commits adelante y 1 detrás. Incluye cambios de backend, web y Android además de SQL, por lo que no se utiliza como candidata única para cerrar la base.
- La rama `db/postgres-integrity-consolidation-20261202` contiene 48 archivos de alcance exclusivamente PostgreSQL: 30 migraciones, 15 pruebas SQL agregadas/actualizadas, el workflow PostgreSQL y los diccionarios de productos e integridad. Los commits iniciales de esquema y trazabilidad son `c7a7d765bd0d8afd91f71478322835b117d9f42d` y `3997d39825b0b2ae6e03c563eaf13dcfcce776b4`; la FK de autoría 0075/0046 quedó registrada en `bfe675eec944fc8c5a2a5b53a12452d90ee372e9`; todavía no tiene PR para no iniciar Actions antes de la validación local. No se modifica `main`, no se fusiona ni despliega.

### Alcance SQL consolidado

- Secuencia de migraciones prevista: 0001–0075, 75 archivos consecutivos, sin huecos ni números duplicados.
- Cobertura: 50 archivos SQL bajo `db/tests`. Las pruebas históricas de asignación laboral 0035/0036 se ejecutan sobre una base histórica separada alrededor de las migraciones 0049 y 0055.
- El workflow PostgreSQL se amplía para invocar las 50 suites, no solo la selección de 28 que ejecutaba antes. El workflow Backend cubre 36; la unión previa de ambos workflows cubría 49, pero el workflow PostgreSQL por sí solo no.
- Las migraciones 0046–0075 agregan integridad de adjuntos/recepciones, trazabilidad de reservas, sucursal y puesto laboral, permisos por puesto, cuarentena, devoluciones y notas de crédito de proveedor, requerimientos de repuestos, ubicaciones QR, zonas internas, custodia física, conciliación relacional y no solapamiento de asignaciones.
- La migración 0071 instala FK compuestas para conservar sucursal/orden/depósito/SKU/intervención/reserva/custodia y vínculos recíprocos de compra; también deja historiales y asociaciones confirmadas append-only.
- La migración 0075 cierra la referencia del creador de `orden_repuestos` a `usuarios`, con `RESTRICT` y control previo de registros huérfanos; la prueba 0046 verifica FK validada, acciones referenciales e índice.
- La migración 0073 bloquea la fila de ubicación antes de validar nuevas referencias físicas. La prueba 0044 verifica las funciones de reserva, custodia, movimiento y devolución, y ahora inspecciona también la protección de inactivación frente a stock, reservas, custodias y devoluciones pendientes.
- La migración 0074 serializa cambios de asignación por empleado y rechaza intervalos inclusivos superpuestos. La prueba 0045 verifica el bloqueo por empleado y el trigger de INSERT/UPDATE, además de los casos de solapamiento y continuidad.
- La prueba 0013 de inventario utiliza fixtures sintéticos con BEGIN/ROLLBACK, reserva 3, consumo parcial de 1, liberación del remanente 2, disponibilidad, consumo total, idempotencia y estados terminales. Comprueba que `ck_existencias_no_negativas` esté validado y contenga los cuatro límites. Los intentos de saldo negativo se ajustan para que la ecuación de disponibilidad sea coherente y cada prueba no quede confundida por una segunda infracción aritmética. El bloque posterior a ROLLBACK comprueba también personas, tipos de equipo, marca, modelo y estado de orden, además de las entidades principales.
- La prueba SQL de inventario sigue verificando constraints y proyecciones mediante SQL directo; no ejecuta el servicio Java ni demuestra por sí sola atomicidad/concurrencia de sus transacciones.

- Hallazgo cerrado en migración 0075: `orden_repuestos.creado_por` ahora referencia `usuarios(id)` con `ON UPDATE/DELETE RESTRICT`, preflight de huérfanos e índice de soporte. El diccionario de productos/inventario documenta la autoría histórica; la cuenta se desactiva lógicamente, no se elimina.

### Estado de validación

- CI histórica aprobada para la secuencia 0001–0045: run PostgreSQL `44504892153` y Backend `44504892071`, ambos sobre `314a29f0d0a09bdfd81aefd29765614994731009`. Esa evidencia no valida las migraciones 0046–0074 ni los cambios de esta actualización.
- El HEAD de PR #43 no tiene workflow runs ni status checks asociados en la consulta verificada.
- En esta actualización no se ejecutó PostgreSQL, Maven ni GitHub Actions. No se registra ningún PASS nuevo. La validación local sigue pendiente antes de abrir una PR que active los workflows.
- La validación SQL pendiente debe aplicar desde cero las 75 migraciones, ejecutar las 48 pruebas sobre el esquema completo y ejecutar 0035/0036 sobre la base histórica; además debe verificar que el ROLLBACK deje los fixtures eliminados.

### Reglas y verificaciones todavía pendientes

1. Pruebas de dos sesiones reales para reserva, consumo, liberación, inactivación de ubicaciones y asignaciones laborales. Los `FOR UPDATE` y triggers reducen la carrera, pero la prueba SQL actual es estática/secuencial, no una prueba concurrente.
2. Atomicidad del servicio entre reserva, movimiento, proyección global y saldo por ubicación; replay idempotente que devuelva la operación original y no solo una violación UNIQUE.
3. Reconciliación periódica de existencias contra el ledger y tratamiento de discrepancias.
4. Política de vencimiento y liberación automática de reservas; no se define por inferencia.
5. Comportamiento de `controla_stock=false` y eventual excepción de `permite_stock_negativo`; hasta decisión expresa, no habilitar saldos disponibles negativos.
6. Sesiones de caja abiertas por puesto/caja y excepciones autorizadas.
7. Unicidad temporal de puntos de venta y comprobantes fiscales por emisor/ambiente, con semántica de vigencia y estados pendiente de definición.
8. Secuencias transaccionales de documentos distintos de órdenes.
9. Reglas de anticipos, saldos a favor, notas de crédito, devoluciones parciales, pagos mixtos, tarifas, medios de pago y redondeos.
10. Contratos de offline y permisos efectivos por acción/sucursal; no se consideran resueltos por la sola existencia de FK o CHECK.

La base no se declara cerrada hasta que la secuencia completa y todas las suites SQL hayan sido ejecutadas localmente o en una CI autorizada y verificable, con resultado exitoso sobre el HEAD exacto. La Etapa 2 Backend central permanece bloqueada hasta ese cierre.
