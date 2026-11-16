# Auditoría transversal de integridad — Dimensión Tech

Fecha de revisión: 2026-11-16.

## Estado comprobado del repositorio

- Repositorio privado; rama principal: `main`.
- PR #2 está cerrada y fusionada en `research/integraciones-arca-mercadopago`. No se reabrió ni se alteró.
- Al comenzar esta revisión, `audit/integridad-relacional` apuntaba a `8ddac4328a7e249258741e984e69182415cd0c49`; PR #9 estaba abierta/en borrador y apuntaba a esa misma rama.
- Ese SHA no tenía ejecución CI asociada. La ejecución PostgreSQL más reciente de la rama de auditoría era 43598070872, sobre `d564bdfda1e3885e003a194196220f5bfc990fd1`; por tanto, no se considera evidencia para el head posterior.
- `main` apuntaba a `11428d695e3168a482b7edf39654b1053493902a`. La rama de auditoría estaba divergida respecto de `main` (6 commits propios y 9 commits de diferencia en el otro sentido). No se rebasó ni se fusionó automáticamente; los cambios documentales de `main` requieren revisión antes de actualizar la base de PR #9.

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

Corrección propuesta en migración 0018:
- Exigir `reserva_id` para `consumo_reparacion`.
- Permitir `estado='consumida'` solo cuando la suma de movimientos de consumo vinculados coincide exactamente con la cantidad original.
- Impedir reabrir reservas consumidas o liberadas.

- Migración 0019: una reserva nueva debe comenzar activa; no se admite insertar directamente una reserva consumida, liberada o vencida.
- No se define la transición automática a `vencida`; la política de expiración continúa pendiente.

La prueba SQL 0012 agrega escenarios de rechazo y un caso válido de consumo total. Todos los fixtures permanecen dentro de BEGIN/ROLLBACK.

## Reglas materializadas en SQL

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

## Reglas que requieren backend o una decisión funcional

1. Bloqueo de la fila de existencia y actualización atómica de reserva, movimiento y proyección.
2. Reconciliación periódica de `inventario_existencias` contra el ledger.
3. Vencimiento automático de reservas y política de liberación de reservas expiradas.
4. Permisos para ajustes, aperturas, bajas, cuarentena y aprobación de devoluciones.
5. Prevención de ciclos en categorías.
6. Reglas de inventario para productos con `controla_stock=false` y la eventual excepción futura de `permite_stock_negativo`; hasta definirla, la base no permite saldo disponible negativo.
7. Pruebas concurrentes de consumo, reserva, liberación y movimientos desde el servicio.

### Otros pendientes transversales del diccionario

- Aplicaciones de pagos: impedir sobreaplicación concurrente y validar saldos con bloqueo transaccional.
- Caja/tesorería: garantizar un único movimiento financiero principal y conciliación sin duplicaciones.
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

## Criterio para iniciar Backend central

No iniciar ni ampliar los servicios hasta que las migraciones 0018–0019 y la suite SQL pasen en GitHub Actions desde una base vacía, la integridad de inventario esté resuelta y las reglas que dependen de transacciones estén documentadas como contratos del backend. No fusionar ni desplegar sin aprobación explícita.
