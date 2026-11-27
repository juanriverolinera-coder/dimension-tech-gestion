# Auditoría transversal de integridad — Dimensión Tech

Estado actualizado: 2026-11-22. Los hallazgos H-01 a H-08 se conservan como historial de diseño; esta fotografía distingue el estado real de main, las ramas de auditoría y las validaciones CI del head actual.

## Estado verificado del repositorio — 2026-11-22

- Repositorio privado. `main` apunta a `dd555105c73275b7b278d821054e5e3813e29891` (padre `314a29f0d0a09bdfd81aefd29765614994731009`). La secuencia integrada aplica migraciones 0001–0045; la última validación estructural documentada para la base anterior registró 191 tablas, 191 PK, 503 FK y 129 CHECK. El commit actual de `main` solo habilita `workflow_dispatch` en el workflow Backend; no agrega migraciones ni modifica el esquema.
- PR #2 está cerrada y fusionada en `research/integraciones-arca-mercadopago`; merge commit `4fe1d559545451fc95744e209865f9f2dea3b6d8`. No se reabre.
- PR #36 está cerrada y fusionada en `main` el 2026-11-21; el commit resultante es `dd555105c73275b7b278d821054e5e3813e29891`. Habilita ejecución manual del workflow Backend. No habilita ejecución manual del workflow PostgreSQL.
- PR #8 está cerrada y fusionada en `main` (merge commit `d1a286b36e9186d1d4f7203f02ba1e55a7713195`). Su integración de Backend Stage 3 forma parte de la base actual; esto no significa que todo el Backend central o las integraciones externas estén terminados.
- La rama histórica `audit/integridad-relacional` apunta a `b99cfe6dcc8229023c2f6821140d6674a8bdd73f`. PR #9 sigue abierta/en borrador, con 28 commits propios; la comparación actual contra `main` muestra 28 commits adelante, 734 detrás y merge-base `1d8b98bf7859f324afa4c1871b0a8929ba40c80d`. PostgreSQL CI [44304033535](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44304033535) es un resultado histórico para ese head. La rama está muy divergida y sus migraciones se solapan con la secuencia consolidada; no rebasar ni fusionar automáticamente.
- PR #30 (`fix/inventory-idempotency-replay-payload`) sigue abierta/en borrador, head `c1235db0f5df4df91610567f2db676214f84ab00`; Backend CI [44528727161](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44528727161) terminó SUCCESS con 146 pruebas Maven, sin fallas ni errores. La corrección sigue sin integrarse en `main`.
- PR #31 (`audit/budget-version-immutability`) sigue abierta/en borrador. Su head actual es `93f6165e6dec74cddac086a330f95002a17b8dec`; tiene 16 commits propios y está 1 commit detrás de `main` (merge-base `314a29f0d0a09bdfd81aefd29765614994731009`). Incluye migración 0046, prueba SQL 0033 y ampliación de prueba 0013 para verificar las dos FK tipadas de devoluciones de inventario. La última modificación de código es `c0cfc54f35425a733b986918d4d382d333aad075`; los commits posteriores `3d5667c` y `93f6165` son documentales. No se rebasó ni fusionó.
- La migración 0046 y prueba 0033 pasaron PostgreSQL y Backend CI en el head anterior `4fbf8acded0b728c2e5a4bbdf387b6b8868bb94c`: [44740618607](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44740618607) y [44740618593](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44740618593), ambos SUCCESS. Esas ejecuciones no incluyen la nueva cobertura 0013 de `c0cfc54`.
- Para el head actual `93f6165`, PostgreSQL [44904483958](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44904483958) y Backend [44904483897](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44904483897) terminaron FAILURE. Ambos jobs registran `runner_id=0`, `runner_name` vacío y cero pasos; no se asignó runner ni comenzó una prueba. La descarga de logs devuelve 404 `BlobNotFound`. El mismo patrón aparece en ejecuciones del `main` posterior a PR #36, incluida Backend [44940987642](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44940987642) y el despacho manual [44941230502](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44941230502). No se puede inferir la causa exacta (por ejemplo, cuota o servicio) con los datos expuestos. Ambos workflows de esta PR declaran `runs-on: ubuntu-latest`; el runner Windows autoalojado local no es el ejecutor configurado para estos jobs. La cobertura nueva queda sin validar.
- En esta revisión no se fusionó ninguna PR, no se desplegó ni se modificó producción.

## Conclusiones de auditoría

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

## Estado de las reglas del diccionario — revisión 2026-11-21

### Implementadas en el backend, con alcance de prueba identificado

1. **Aplicación de pagos a proveedores:** `SupplierService.applyPayment` bloquea pago y factura con `FOR UPDATE`, calcula ambos saldos dentro de una transacción y valida la clave/payload. Falta una prueba de concurrencia específica de sobreaplicación simultánea.
2. **Caja/tesorería y cobros:** el vínculo caja–tesorería tiene UNIQUE en SQL; ventas y Point generan sus movimientos dentro de flujos transaccionales separados por medio/concepto. Reversas de contracargos y algunos estados externos siguen pendientes.
3. **Secuencias de órdenes:** `OrderService` usa `INSERT ... ON CONFLICT ... DO UPDATE ... RETURNING` sobre (sucursal, año), evitando `MAX()+1`; la prueba SQL 0007 valida el alcance. Falta carga concurrente específica.
4. **Control de calidad y entrega:** `QualityService` exige registrar pruebas obligatorias y bloquea el aprobado si hay fallas; `OrderService` exige el último control aprobado, presupuesto vigente autorizado, ninguna reserva activa y ninguna intervención abierta. Las excepciones requieren permiso y motivo.
5. **Permisos por sucursal:** `AuthService.effectivePermissions` combina permisos directos y de rol, alcance global/sucursal, vencimientos y denegaciones. La visibilidad por campo sensible y el alcance de administradores secundarios todavía requieren cierre.

### Brechas pendientes o en validación

6. **Inmutabilidad del presupuesto:** migración 0046 y prueba SQL 0033 implementadas en PR #31; PostgreSQL y Backend CI pasaron sobre el head `4fbf8acded0b728c2e5a4bbdf387b6b8868bb94c`. Congela versión, renglones y respuesta una vez autorizada/rechazada, sin impedir crear una versión nueva. La cobertura posterior de FK de devoluciones en la prueba 0013 (commit `c0cfc54`) todavía no tiene CI válida: los intentos para el head `3d5667c` no asignaron runner. La PR no está integrada en `main`.
7. **Confirmaciones offline:** el modelo tipa los orígenes permitidos del outbox, pero falta demostrar en todos los puntos de entrada que una sincronización offline no pueda confirmar caja, pagos, stock definitivo ni fiscalidad.
8. **Replay idempotente:** los servicios usan claves y varios persisten hash/payload. PR #30 corrige el caso detectado de consumo parcial frente al overload “consumir todo”; sigue sin fusionar y debe ampliarse la revisión a los demás endpoints.
9. **Inventario:** faltan reconciliación periódica de existencias contra el ledger y pruebas concurrentes reales de reserva, consumo, liberación y venta sobre el mismo producto/depósito.
10. **Concurrencia financiera:** falta prueba específica de aplicaciones simultáneas contra el mismo saldo de factura/pago, además de ampliar las pruebas de reversas y devoluciones.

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

1. Recuperar la asignación de GitHub-hosted runner y ejecutar PostgreSQL 16 y Backend CI sobre el head exacto `93f6165e6dec74cddac086a330f95002a17b8dec`, que contiene la cobertura SQL 0013 añadida en `c0cfc54`. Las ejecuciones 44904483958/44904483897 terminaron sin runner ni pasos; no clasificarlas como pruebas SQL fallidas ni como aprobadas. Revisar Actions/billing o la disponibilidad de GitHub Actions sin modificar el workflow a ciegas.
2. Mantener PR #9 como registro histórico supersedido; no rebasarla ni fusionarla sobre la secuencia consolidada.
3. Después del cierre de 0046, completar pruebas concurrentes de inventario y de aplicación de pagos, con PostgreSQL real y rollback.
4. Completar la revisión de idempotencia de cada endpoint y la política de sincronización offline; no inventar expiración de reservas, stock negativo ni reglas de crédito.
5. Completar OpenAPI versionado, pruebas E2E por rol/sucursal, seguridad, restauración de backups y staging antes de aceptar el Backend central.
6. ARCA, Mercado Pago/Point y bancos siguen en sandbox o simulación; no conectar producción sin autorización expresa.

## Criterio de cierre

La integridad de base de datos se considera cerrada cuando el esquema se crea desde una base vacía, todas las migraciones y pruebas SQL relevantes pasan en CI para el head exacto, las relaciones críticas tienen FKs/constraints tipados y no quedan brechas estructurales conocidas sin clasificar. La migración 0046 y la prueba 0033 pasaron PostgreSQL y Backend CI en el head `4fbf8acded0b728c2e5a4bbdf387b6b8868bb94c`. La cobertura adicional de FK tipadas de devoluciones, incorporada luego en `c0cfc54`, sigue sin validación CI porque los jobs del head `93f6165` no recibieron runner. Por tanto, la PR #31 todavía no satisface el criterio de validación del head actual. La secuencia `0046` tampoco está integrada en `main`; requiere aprobación explícita. Las reglas de concurrencia y coordinación entre módulos quedan clasificadas como contratos backend; las decisiones comerciales/contables permanecen pendientes hasta confirmación y no se codifican por inferencia.

## Integración de integridad de inventario en Etapa 3

La integridad del ciclo de reservas se incorpora en la secuencia consolidada como 0020_inventory_lifecycle_integrity.sql, 0021_inventory_reservation_state_integrity.sql y 0022_inventory_reservation_initial_state.sql. Su suite es 0013_inventory_reservation_lifecycle.sql, separada de 0012_bank_reconciliation_integrity.sql. La jerarquía de categorías se protege con 0023_product_category_hierarchy_integrity.sql y se prueba en 0014_product_category_hierarchy_integrity.sql. Las pruebas 0005 y 0008 cubren escenarios sintéticos e idempotencia; la suite 0013 cubre reserva, consumo parcial/total, liberación, disponibilidad, stock no negativo, rechazo de disponibilidad positiva inconsistente, idempotencia, estados iniciales inválidos e inmutabilidad del ledger frente a UPDATE/DELETE/TRUNCATE CASCADE. La ampliación de FK tipadas de devoluciones en esa misma suite (commit `c0cfc54`) está pendiente de CI por falta de runner. La suite 0014 cubre ciclos y auto-referencias. Todas usan fixtures y ROLLBACK.


## Hallazgo H-10 — Integridad de consumo y estados terminales

La migración 0021 de la secuencia consolidada aplica la misma corrección validada en la rama de auditoría:
- Todo movimiento `consumo_reparacion` exige `reserva_id`.
- Una reserva solo puede pasar a `consumida` cuando el ledger suma exactamente la cantidad original.
- Las reservas consumidas/liberadas no pueden reabrirse.
- La prueba SQL 0013 incluye fixtures sintéticos, rechazos y consumo total válido dentro de la suite que termina en `ROLLBACK`.

No se define la transición automática a `vencida`; la política de expiración continúa pendiente.


## Hallazgo H-11 — Estado inicial de las reservas

La migración 0022 exige que una reserva nueva se inserte únicamente como `activa`; no permite crearla directamente como consumida, liberada o vencida. La prueba SQL 0013 verifica explícitamente el rechazo de los tres estados iniciales no activos. La política de vencimiento y su transición automática siguen pendientes.

## Actualización de pruebas de existencias no negativas — 2026-11-23

- Estado de referencias verificado: `main` apunta a `dd555105c73275b7b278d821054e5e3813e29891`; el último commit solo habilita `workflow_dispatch` en Backend CI y no cambia el esquema.
- PR #2 continúa cerrada y fusionada en `research/integraciones-arca-mercadopago`; no se reabre.
- La rama histórica `audit/integridad-relacional` permanece en `b99cfe6dcc8229023c2f6821140d6674a8bdd73f`; comparación actual con `main`: 28 commits adelante, 734 detrás, merge-base `1d8b98bf7859f324afa4c1871b0a8929ba40c80d`. PR #9 sigue abierta/en borrador y no se rebasó.
- La continuación consolidada está en PR #31 (`audit/budget-version-immutability`). El commit de código más reciente es `0ea217f002bde92641424db37b9eecf005d8e240`; agrega dos casos a `db/tests/0013_inventory_reservation_lifecycle.sql` para rechazar `cantidad_reservada < 0` y `cantidad_bloqueada < 0` aun cuando la disponibilidad se mantiene aritméticamente igual a físico menos reservado menos bloqueado. Se conservan fixtures sintéticos y `BEGIN/ROLLBACK`.
- La cobertura previa ya comprobaba cantidad física negativa (prueba 0005), disponibilidad negativa/inconsistente, reserva, consumo parcial y total, liberación, idempotencia por índice único, FK tipadas de devoluciones y ledger append-only. La nueva ampliación individualiza las dos columnas que no estaban probadas por separado.
- PostgreSQL CI [45174459476](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/45174459476) y Backend CI [45174459426](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/45174459426) terminaron `failure`. Los jobs no exponen pasos; la consulta de pasos devuelve una lista vacía y la descarga de logs responde 404 `BlobNotFound`. Se solicitó re-ejecución de ambos jobs; los intentos terminaron con el mismo resultado sin pasos ni logs. Esto no prueba que el SQL haya fallado, pero tampoco constituye CI aprobada.
- Las ejecuciones SUCCESS anteriores [44740618607](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44740618607) y [44740618593](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44740618593) corresponden a un head anterior y no cubren los dos casos nuevos. No se reutilizan como evidencia para `0ea217f`.
- PR #31 sigue abierta/en borrador. No se fusionó ninguna PR, no se desplegó y no se modificó producción.

## Pendientes para el cierre de integridad

1. Obtener una ejecución real de PostgreSQL 16 y Backend CI sobre el head `0ea217f`, con pasos y resultados visibles.
2. Completar pruebas concurrentes del servicio para reservas, consumos parciales, liberaciones y ventas sobre el mismo producto/depósito; la prueba SQL actual valida constraints y triggers, no reemplaza la concurrencia de aplicación.
3. Probar reconciliación del saldo proyectado contra el ledger y recuperación ante fallos transaccionales.
4. Completar la revisión de concurrencia/idempotencia de pagos y conciliación.
5. Confirmar políticas pendientes del diccionario sin inferir reglas comerciales: vencimiento de reservas, productos sin control de stock, excepciones de stock negativo, sesiones simultáneas de caja, secuencias fiscales/documentales por sucursal y año, y reversas/devoluciones financieras.

La Etapa 2 Backend central no se declara cerrada hasta que la integridad PostgreSQL esté aceptada e integrada con aprobación explícita y sus pruebas estén aprobadas. Las integraciones ARCA y Mercado Pago Point permanecen sujetas a homologación externa y no se consideran productivas.

### Preservación del disparador manual de Backend CI — 2026-11-23

- La rama de PR #31 también conserva `workflow_dispatch` en `.github/workflows/backend-ci.yml`, alineado con el cambio integrado en `main` por PR #36. Esto evita que la versión de workflow incluida en la PR quite el disparador manual al integrarse.
- Commit de configuración: `53201c0ec8fb2ec8731c5fa38514e6b5715cc9b0`.
- Sobre ese head se registraron PostgreSQL CI [45174957996](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/45174957996) y Backend CI [45174958005](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/45174958005), ambos `failure`. Los jobs no registran pasos y las descargas de logs responden 404 `BlobNotFound`; no hay evidencia de que haya comenzado PostgreSQL o Maven.
- El cambio de workflow no altera DDL ni lógica de negocio. La última prueba SQL sigue siendo el commit `0ea217f002bde92641424db37b9eecf005d8e240`; sus ejecuciones también fallaron antes de ejecutar pasos (45174459476 y 45174459426).
- La rama de PR #31 queda 20 commits adelante y 1 detrás de `main`, con merge-base `314a29f0d0a09bdfd81aefd29765614994731009`. No se actualizó el historial mediante rebase ni se fusionó.

## Seguimiento de integridad PostgreSQL — 2026-11-27

### Ramas y PR
- PR #2 está cerrada y fusionada (2026-11-13) en research/integraciones-arca-mercadopago; head histórico db5e0809115eace616488c1bc995e571bc2771aa, merge commit 4fe1d559545451fc95744e209865f9f2dea3b6d8.
- La referencia viva audit/integridad-relacional apunta a 1c459733a92962bac9d6040fe25b336f5d164735. Comparada con main dd555105c73275b7b278d821054e5e3813e29891 está 29 commits adelante y 734 detrás; merge-base 1d8b98bf7859f324afa4c1871b0a8929ba40c80d. No rebasar ni fusionar automáticamente.
- La continuidad se mantiene en PR #31, rama audit/budget-version-immutability, abierta y en borrador.

### Cobertura SQL añadida
- Commit 9f643bc09f61ff18f6172ab5ffd9846625be76fe: la prueba 0013 verifica que ck_existencias_no_negativas contiene las condiciones no negativas para cantidad física, reservada, bloqueada y disponible; además intenta una existencia física negativa.
- Commit 9653ceccf302068f19b4e979d1df56c8b8651278: agrega un intento de disponibilidad positiva inconsistente, manteniendo los componentes no negativos para aislar el CHECK de proyección.
- db/tests/0013_inventory_reservation_lifecycle.sql conserva fixtures sintéticos y BEGIN/ROLLBACK; el workflow PostgreSQL de PR #31 incluye la ejecución de esa suite.
- La prueba SQL valida restricciones/trigger e idempotencia por unicidad; no sustituye replay de payload ni pruebas concurrentes del servicio.

### CI del commit de código 9653ceccf302068f19b4e979d1df56c8b8651278
- PostgreSQL [45996976161](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/45996976161): FAILURE.
- Backend [45996975105](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/45996975105): FAILURE.
- Se reintentaron ambos runs. Los jobs terminaron sin pasos (steps vacíos) y sin logs descargables. No se ejecutó PostgreSQL, SQL ni Maven; no se clasifica como fallo funcional del código ni como aprobación.
- La ejecución de la rama histórica [45615511888](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/45615511888) también terminó sin pasos.

### Pendientes para el cierre
- Obtener una ejecución real de PostgreSQL 16 y Backend CI sobre el head de código actual.
- Pruebas concurrentes de reserva, consumo parcial, liberación y venta sobre el mismo producto/depósito.
- Reconciliación periódica del saldo proyectado contra el ledger y recuperación ante fallos transaccionales.
- Concurrencia de aplicaciones de pagos, caja/tesorería y secuencias por sucursal/año.
- Demostrar que la sincronización offline no confirme caja, pagos, stock definitivo ni fiscalidad.
- Definir con el responsable las políticas aún abiertas: vencimiento de reservas, productos sin control de stock, excepción de stock negativo, sesiones de caja, reglas fiscales, anticipos, saldos a favor, devoluciones y redondeos. No codificar por inferencia.

PR #31 permanece abierta y en borrador. Sin merge, despliegue ni cambios en producción.
