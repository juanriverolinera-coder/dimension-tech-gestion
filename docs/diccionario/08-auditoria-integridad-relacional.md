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

## Continuidad verificada — 2026-11-30

- `main` permanece en `dd555105c73275b7b278d821054e5e3813e29891`; no se modificó.
- PR #2 está cerrada y fusionada en `research/integraciones-arca-mercadopago`. No se reabrió.
- La rama `audit/integridad-relacional` continúa en PR #9, abierta/en borrador. Su HEAD histórico está 31 commits adelante y 734 detrás de `main`; no debe fusionarse directamente.
- La secuencia de migraciones de PR #9 ya está representada en `main` con numeración consolidada: 0017–0019 de auditoría corresponden a 0020–0022 en `main`; la jerarquía 0020 corresponde a 0023; los checks financieros 0021 corresponden a 0045. Evitar duplicar esas migraciones.
- PR #42, basada directamente en `main`, concentra la cobertura SQL que faltaba en la secuencia vigente: endurecimiento de `0013_inventory_reservation_lifecycle.sql` y nueva `0034_polymorphic_reference_integrity.sql`. No agrega migraciones.
- PR #31 agrega `0046_budget_authorization_immutability.sql`, mientras la rama de PR #38 agrega `0046_reception_attachments_integrity.sql`; la numeración debe reconciliarse antes de integrar PR #31, #38 o la dependiente #40.
- La prueba de referencias tipadas comprueba las ocho FK de negocio de alertas/notificaciones, las tres FK de origen del outbox, los CHECK de cardinalidad, referencias válidas, rechazo de múltiples/sin referencias y rechazo de IDs inexistentes; los fixtures terminan en ROLLBACK y se verifica su ausencia posterior.
- Se incorporó la ejecución de estas suites tanto en PostgreSQL CI como en Backend CI contra el esquema completo.

### Evidencia de CI — estado pendiente

- La secuencia SQL vigente de `main` (migraciones 0001–0045 y suites SQL entonces configuradas) pasó PostgreSQL CI en [run 44504892153](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44504892153), commit `314a29f0d0a09bdfd81aefd29765614994731009`; se aplicó desde base vacía y todos los pasos, incluidas las pruebas 0013, 0014 y 0032, terminaron SUCCESS.
- Backend CI también terminó SUCCESS en [run 44504892071](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44504892071) sobre el mismo commit; ejecutó las validaciones de esquema, Maven y pruebas de integración PostgreSQL.
- `main` actual `dd555105c73275b7b278d821054e5e3813e29891) solo añade una línea a `.github/workflows/backend-ci.yml` respecto de ese commit; no modifica migraciones ni pruebas SQL. Los runs posteriores sobre `dd555` fallaron antes de iniciar runner, por lo que el éxito anterior es evidencia del mismo contenido SQL, no una aprobación del HEAD exacto.

- PR #9, run [46423619328](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46423619328): dos intentos terminaron en `failure` antes de iniciar el runner; el job devolvió `steps: null` y `logs_url: null`. No se ejecutó PostgreSQL.
- PR #42, runs iniciales [46423927525](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46423927525) y [46423927547](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46423927547), y runs del HEAD actual [46424532107](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46424532107) y [46424532139](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46424532139): terminaron antes de ejecutar steps; no se ejecutó SQL ni Maven.
- Tras renombrar la suite tipada a 0034 y actualizar los workflows, los runs [46425471209 — PostgreSQL](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46425471209) y [46425471277 — Backend](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/46425471277), sobre el commit `2115e2dd74098ea5bd039e2117c39709693bdc7c`, volvieron a fallar antes de iniciar runner; ambos jobs tienen `steps: null` y `logs_url: null`.
- Por tanto, la nueva cobertura está escrita y registrada, pero no está validada por CI todavía. No contabilizar estos fallos de inicialización como fallos funcionales ni como pruebas aprobadas.

### Pendientes que siguen abiertos

1. Ejecutar migraciones 0001–0045 desde PostgreSQL 16 vacío y todas las pruebas SQL en el HEAD consolidado.
2. Validar en servicios las operaciones de reserva/consumo/liberación con bloqueo de existencia, atomicidad, concurrencia e idempotencia de replay que devuelva el resultado original.
3. Implementar reconciliación periódica de existencias contra el ledger.
4. Definir vencimiento/liberación automática de reservas y el tratamiento de `controla_stock=false` y de cualquier excepción de stock negativo.
5. Definir unicidad temporal de cajas abiertas y puntos de venta/comprobantes fiscales por emisor/ambiente.
6. Completar secuencias de documentos por sucursal/año y revisar relaciones polimórficas restantes.
7. Mantener sin inferir las decisiones comerciales/contables enumeradas arriba: anticipos, saldos a favor, notas de crédito, devoluciones parciales, pagos mixtos, tarifas, redondeos y catálogo definitivo de medios de pago.

No se fusionó ninguna PR, no se desplegó y no se alteró producción.

## Revisión estática adicional de constraints — 2026-12-01

- Rama de trabajo: `audit/postgres-constraint-test-hardening-20261201`, creada desde el HEAD `c968079b35882026fe360f6778d5e1a55e92c651` de la PR #42. No se creó una PR para evitar disparar workflows automáticamente.
- Commits de esta rama: `ddb73c42c4c6144e10224f9dbf50a114fce2d699` (CHECK no negativo de inventario), `0685b8e58507b8a0b74a072c5bd5c3f7e0d413f8` (mapeo exacto de FK), `b0668d4887e879d798aac06fdded9267e98aaf50` (registro documental), `45c35e99bd95b4d81ccd5b3fed7a08be0d9c014f` (corrección de escapes regex) y `265ce683c115de82b425b1fbc006ec1cd5d00d19` (casts explícitos de identificadores del catálogo). Último commit de código: `265ce683c115de82b425b1fbc006ec1cd5d00d19`; las actualizaciones documentales posteriores no modifican las suites SQL.
- La revisión estática final confirmó que las expresiones regex se almacenan con un único escape PostgreSQL (`\\s`) y que el bloque de FK espera 19 mapeos simples validados dentro del esquema `dimension_tech`.
- La suite `0013_inventory_reservation_lifecycle.sql` ahora inspecciona `pg_constraint` y exige que `ck_existencias_no_negativas` esté validado y contenga límites explícitos `>= 0` para cantidad física, reservada, bloqueada y disponible. Las pruebas de actualización negativa siguen cubriendo el rechazo de datos; la inspección del catálogo evita que una restricción combinada o incompleta dé una falsa sensación de cobertura.
- La suite `0034_polymorphic_reference_integrity.sql` ahora verifica las 19 FK tipadas por nombre, columna de origen, tabla y columna destino exactas, esquema y estado validado. Antes solo comprobaba los nombres y el número de constraints, por lo que no detectaba una FK renombrada correctamente pero conectada a una tabla equivocada.
- No se modificaron migraciones ni reglas comerciales. Los cambios son exclusivamente de cobertura de pruebas y documentación.
- No se ejecutó PostgreSQL ni Maven. Desde el 2026-12-01 no se disparan GitHub Actions para este trabajo. Los cambios quedan sin validar hasta disponer de una ejecución local PostgreSQL aislada o autorización para reanudar CI.
- Última evidencia observada para PR #42: runs `46425576774` (PostgreSQL) y `46425576689` (Backend), ambos `failure` antes de crear steps; los jobs devolvieron `steps: null` y `logs_url: null`. No son fallos funcionales ni aprobaciones.
- PR #9 sigue abierta/en borrador en `d5b79f258853ef8fc5416153b9d53384dee25952`; no hay workflow asociado ni status check en ese SHA. PR #2 sigue cerrada y fusionada; no se reabrió. `main` continúa en `dd555105c73275b7b278d821054e5e3813e29891`.
- No se fusionó ninguna rama, no se desplegó y no se modificó producción.

