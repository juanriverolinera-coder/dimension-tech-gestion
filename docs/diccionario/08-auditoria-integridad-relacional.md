# Auditoría transversal de integridad — Dimensión Tech

Fecha de revisión: 2026-11-18.

## Estado comprobado del repositorio — 2026-11-18

- Repositorio privado; `main` apunta a `11428d695e3168a482b7edf39654b1053493902a`.
- PR #2 está cerrada y fusionada desde el 2026-11-13 en `research/integraciones-arca-mercadopago`; no se reabrió ni se modificó. La continuidad de esta auditoría se realiza en `audit/integridad-relacional` y PR #9.
- El último cambio de esquema SQL sigue siendo la migración 0021 del commit `bf27d41b9c2b140ecc4acfde2a77731309bce42c`. La cobertura de la prueba de inventario se amplió en `0c730dc8452bde6bc3f473dc31283116c28682ff` y `7017a09fb3499cdaed8bf58d78ceaee97873e520`; el último commit de código/pruebas es `7017a09fb3499cdaed8bf58d78ceaee97873e520`. PR #9 continúa abierta y en borrador.
- PostgreSQL 16 terminó SUCCESS sobre el commit de pruebas `7017a09fb3499cdaed8bf58d78ceaee97873e520` en [run 44303781996 (pull request)](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44303781996) y [run 44303769967 (push)](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/44303769967). Ambos aplicaron migraciones 0001–0021 desde una base vacía y ejecutaron pruebas SQL 0001–0015; todos los pasos terminaron SUCCESS. La prueba 0012 ahora cubre replay idempotente después del consumo total, bloqueo de TRUNCATE y rechazo de una proyección disponible positiva pero inconsistente.
- PR #9 está 9 commits por detrás y 27 por delante de `main`; el merge-base sigue siendo `1d8b98bf7859f324afa4c1871b0a8929ba40c80d`. Los cambios recientes de `main` incluyen saneamiento de información específica de instalación y neutralización de referencias comerciales en documentación; deben preservarse al reconciliar. No se hizo rebase ni actualización automática.
- PR #8 sigue abierta y en borrador en `feature/backend-central-stage3-sync`, SHA `be709d7fbae22f51b2e9062d0b0c8ce18111e811`. PostgreSQL CI run [43877476759](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43877476759) y Backend CI run [43877476663](https://github.com/juanriverolinera-coder/dimension-tech-gestion/actions/runs/43877476663) terminaron SUCCESS en ese SHA. La migración 0021 de esta rama deberá renumerarse al consolidar con la secuencia de PR #8, que ya utiliza 0021–0023.
- PR #3 (base Spring Boot), PR #10 y PR #11 siguen abiertas y en borrador.
- Esta ejecución no fusionó PR, no desplegó y no modificó producción. La CI valida los commits indicados, no una aceptación funcional completa.

## Hallazgo H-09 — Ciclo de reservas y consumo parcial

La prueba anterior 0005 actualizaba directamente la proyección de stock y no insertaba una reserva real. La prueba 0008 comprobaba el índice con una tabla temporal, no con `inventario_reservas`. Tampoco existía un FK desde el movimiento de consumo a la reserva concreta.

Corrección:
- Migración 0017 agrega `inventario_movimientos.reserva_id`, FK y validación transaccional del consumo parcial.
- La cantidad de la reserva conserva el total original; los movimientos vinculados permiten calcular el remanente.
- Se refuerzan estados y liberación, coherencia tipo/sentido/origen y append-only del ledger.
- La prueba 0012 crea organización, sucursal, cliente, usuario, equipo, orden, producto, depósito, existencia, reserva y movimientos sintéticos dentro de BEGIN/ROLLBACK.

## Hallazgo H-10 — Integridad de consumo y estados terminales

La revisión del DDL encontró dos brechas:
- Un movimiento `consumo_reparacion` podía insertarse sin `reserva_id`, aunque el modelo exige auditar cada consumo contra su reserva.
- Una reserva podía marcarse `consumida` antes de agotar su cantidad o reabrirse después de consumida/liberada.

Corrección aplicada en migración 0018:
- Exigir `reserva_id` para `consumo_reparacion`.
- Permitir `estado='consumida'` solo cuando la suma de movimientos de consumo vinculados coincide exactamente con la cantidad original.
- Impedir reabrir reservas consumidas o liberadas.

- Migración 0019: una reserva nueva debe comenzar activa; no se admite insertar directamente una reserva consumida, liberada o vencida.
- No se define la transición automática a `vencida`; la política de expiración continúa pendiente.

La prueba SQL 0012 agrega escenarios de rechazo para consumo sin reserva, sobreconsumo, cierre prematuro, reapertura y estados iniciales consumida/liberada/vencida, además de un caso válido de consumo total. Todos los fixtures permanecen dentro de BEGIN/ROLLBACK.

## Hallazgo H-11 — Cardinalidad de referencias tipadas y cola offline

La regla estaba ya materializada en la migración 0002, pero no había una prueba dedicada que verificara su definición y comportamiento:
- `alertas` y `notificaciones` admiten cero o una de sus ocho referencias tipadas.
- `outbox_eventos` exige exactamente una referencia entre orden, tarea y evento de agenda.

Corrección de cobertura:
- No se agregó una migración duplicada: se conservaron los CHECK existentes `ck_alerta_max_un_referente`, `ck_notificacion_max_un_referente` y `ck_outbox_un_origen`.
- La prueba SQL 0014 usa fixtures sintéticos y ROLLBACK; verifica las ocho FK de ambas tablas, que los CHECK contemplen las columnas, que se acepten los casos válidos y que se rechacen múltiples referencias o ausencia de origen en outbox.
- La autorización de eventos offline y la prohibición de confirmar pagos, caja, stock o fiscalidad offline siguen siendo reglas del backend; el CHECK solo valida la cardinalidad del origen.

## Hallazgo H-12 — Límites numéricos y condiciones de importes

La revisión de los diccionarios 04 y 06 encontró reglas de campo explícitas que no estaban materializadas en SQL.

Corrección:
- Migración 0021 agrega 21 CHECKs para cantidades e importes de solicitudes/órdenes de compra, recepciones, facturas de proveedor, ventas, descuentos, devoluciones, caja, gastos, tipos de cambio, puntos de venta fiscales, comprobantes, archivos y restauraciones.
- La prueba SQL 0015 verifica la existencia y columnas de las 21 definiciones; además rechaza tasa no positiva, override sin motivo y tamaño negativo de copia, acepta tamaño cero y termina con ROLLBACK.
- No se impusieron topes entre documentos ni fórmulas fiscales: esos límites requieren bloqueo transaccional, contrato fiscal o decisión funcional.

## Reglas materializadas en SQL
- Referencias tipadas: alertas y notificaciones admiten como máximo una de ocho FK; outbox exige exactamente una entre orden, tarea y agenda (migración 0002, prueba 0014).
- Límites de cantidades/importes documentados para compras, ventas, caja y fiscalidad (migración 0021, prueba 0015).

- Existencias no negativas y disponibilidad igual a físico menos reservado menos bloqueado.
- Cantidad positiva y sentido válido de movimiento.
- Origen tipado y coherencia de tipo/sentido para movimientos de inventario.
- Idempotencia parcial de movimientos y reservas; el índice SQL impide duplicar la clave. El backend resuelve el replay devolviendo la operación original.
- Consumo parcial vinculado a la reserva; no supera la cantidad original y exige reserva activa.
- Todo consumo de reparación requiere `reserva_id`.
- Estado consumida requiere ledger completo; reservas consumidas/liberadas no pueden reabrirse.
- Reserva con origen exclusivo, estado válido y liberación con fecha/motivo.
- Devolución de cliente/proveedor con su origen tipado y cantidad positiva.
- Stock mínimo/objetivo y precios/costos de producto no negativos.
- Compatibilidad validada con actor y fecha.
- Ledger de movimientos inmutable mediante trigger.
- Jerarquía de categorías acíclica: la migración 0020 serializa mutaciones con advisory lock y rechaza auto-referencias/ciclos; prueba 0013 con fixtures y ROLLBACK.
- Vínculo caja/tesorería sin duplicación: caja_movimientos.tesoreria_movimiento_id tiene índice UNIQUE en el DDL inicial.

## Reglas que requieren backend o una decisión funcional

1. Bloqueo de la fila de existencia y actualización atómica de reserva, movimiento y proyección.
2. Reconciliación periódica de `inventario_existencias` contra el ledger.
3. Vencimiento automático de reservas y política de liberación de reservas expiradas.
4. Permisos para ajustes, aperturas, bajas, cuarentena y aprobación de devoluciones.
5. Reglas de inventario para productos con `controla_stock=false` y la eventual excepción futura de `permite_stock_negativo`; hasta definirla, la base no permite saldo disponible negativo.
6. Pruebas concurrentes de consumo, reserva, liberación y movimientos desde el servicio.

### Otros pendientes transversales del diccionario

- Aplicaciones de pagos: impedir sobreaplicación concurrente y validar saldos con bloqueo transaccional.
- Caja/tesorería: garantizar un único movimiento financiero principal y conciliación sin duplicaciones; la relación caja_movimientos→tesoreria_movimientos ya tiene UNIQUE en SQL.
- Calidad/entrega: bloquear entrega ante pruebas obligatorias fallidas y auditar excepciones.
- Secuencias: ampliar numeración por sucursal/año a documentos que todavía no tengan regla definitiva.
- Offline: impedir confirmaciones de caja, pagos, stock y fiscalidad desde la cola offline.
- Seguridad: matriz de permisos por acción/sucursal/dato sensible, baja lógica de cuentas y conservación del historial.
- Datos fiscales y redondeos: validar con contador antes de homologación.

## Decisiones comerciales/contables que no se deben inventar

- Valores reales de tarifas, especialmente modalidades Comisión/Gremio, y reglas de redondeo.
- Tratamiento de anticipos, saldos a favor, notas de crédito, devoluciones parciales y pagos mixtos.
- Catálogo final de medios de pago y cuentas de tesorería.
- Reglas fiscales por régimen y comprobante.
- Umbral de obsolescencia de listas de proveedor y moneda de referencia.
- Política exacta de reserva vencida, excepción de stock negativo y depósito de cuarentena.

## Privacidad y configuración de instalación

- No se incorporan nombre comercial, sucursales reales, CUIT, domicilios, teléfonos, cuentas, identificadores de equipos, IMEI ni credenciales de integraciones en el código o fixtures.
- ARCA, Mercado Pago/Point y cualquier proveedor externo se mantienen sin cuentas, certificados, tokens ni datos de facturación reales.
- Los datos de organización y sucursales se completarán en la configuración de instalación. Los secretos se cargarán en un mecanismo seguro fuera del repositorio.
- Los tests usan exclusivamente identificadores y datos sintéticos reservados para CI.

## Criterio de cierre de integridad y avance del Backend central

La secuencia de auditoría tiene validación SQL verificable desde una base PostgreSQL 16 vacía: migraciones 0001–0021 y pruebas SQL 0001–0015 pasaron en el commit de pruebas `7017a09fb3499cdaed8bf58d78ceaee97873e520`, con SUCCESS en los runs 44303781996 (pull request) y 44303769967 (push). Los jobs aplicaron todas las migraciones y ejecutaron todas las pruebas declaradas, incluidas las pruebas de reservas, referencias tipadas y límites numéricos/fiscales. El commit 7017a09 modifica únicamente la prueba 0012; no agrega migraciones.

La CI confirma las restricciones estructurales implementadas y probadas en esta rama. No cierra por sí sola las reglas transaccionales que dependen de servicios ni las decisiones comerciales/contables abiertas. Durante la ampliación de la prueba TRUNCATE, los runs 44303404742 y 44303392723 fallaron porque PostgreSQL detectó una FK entrante antes de llegar al trigger; la prueba se corrigió con `TRUNCATE ... CASCADE` dentro de un bloque de excepción y ROLLBACK, y quedó validada en los runs 44303546179/44303536416. La PR #9 debe reconciliar sus nueve commits de atraso respecto de `main`, preservando los cambios de privacidad y neutralización de datos específicos de instalación, antes de una revisión final.

Pendientes de cierre de integridad:
- Bloqueo de existencias y actualización atómica de reserva, movimiento y proyección; concurrencia real y reconciliación periódica.
- Política de vencimiento de reservas y tratamiento de productos sin control de stock o excepción de stock negativo.
- Unicidad de sesiones de caja abiertas, sujeta a definir la excepción configurable.
- Unicidad temporal de puntos de venta/comprobantes por emisor y ambiente, sujeta a definir la clave fiscal y estados válidos.
- Secuencias de documentos por sucursal/año aún no cubiertas.
- Revisión de otras relaciones polimórficas y retención/cifrado de datos y archivos.
- Decisiones funcionales: tarifas Comisión/Gremio, redondeos, anticipos, saldos a favor, pagos mixtos, devoluciones parciales y catálogo de medios de pago.

El Backend central continúa como trabajo en curso en PR #8 y PR #3. La CI aprobada de PR #8 no significa que la etapa esté completa ni que sus integraciones externas estén conectadas. No ampliar ni aceptar funcionalidad adicional hasta cerrar el gate de integridad y resolver las reglas pendientes aplicables. Mantener las PR abiertas; no fusionar ni desplegar sin aprobación explícita.
