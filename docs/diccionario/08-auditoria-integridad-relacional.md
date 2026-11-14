# Auditoría transversal de integridad — Dimensión Tech

Fecha de revisión: 2026-11-14.

## Estado comprobado del repositorio

- La rama `audit/integridad-relacional` estaba exactamente en `db5e0809115eace616488c1bc995e571bc2771aa`; se confirmó con comparación de commits.
- PR #2 ya estaba **cerrada y fusionada**. Su destino era `research/integraciones-arca-mercadopago`; no se modificó ni se intentó revertir.
- La rama de auditoría estaba 5 commits detrás de `main`. Se adelantó por fast-forward, sin reescritura, hasta `1d8b98bf7859f324afa4c1871b0a8929ba40c80d`.
- El commit `db5e0809115eace616488c1bc995e571bc2771aa` tiene ejecución GitHub Actions 43499656682 **success**: PostgreSQL 16 desde base vacía, 16 pasos de validación completados. Esta evidencia corresponde a ese SHA, no a commits posteriores.
- El commit actual de `main` era documental; no tenía una ejecución de CI asociada. La siguiente PR debe generar una nueva ejecución verificable.

## Hallazgo H-09 — Ciclo de reservas y consumo parcial

La prueba anterior 0005 actualizaba directamente la proyección de stock y no insertaba una reserva real. La prueba 0008 comprobaba el índice con una tabla temporal, no con `inventario_reservas`. Tampoco existía un FK desde el movimiento de consumo a la reserva concreta.

Corrección propuesta en esta rama:
- Migración 0017 agrega `inventario_movimientos.reserva_id`, FK y validación transaccional del consumo parcial.
- La cantidad de la reserva conserva el total original; los movimientos vinculados permiten calcular el remanente.
- Se refuerzan estados y liberación, coherencia tipo/sentido/origen y append-only del ledger.
- La prueba 0012 crea organización, sucursal, cliente, usuario, equipo, orden, producto, depósito, existencia, reserva y movimiento sintéticos dentro de BEGIN/ROLLBACK.

## Reglas del diccionario revisadas

### Materializadas en SQL

- Existencias no negativas y disponibilidad igual a físico menos reservado menos bloqueado.
- Cantidad positiva y sentido válido de movimiento.
- Origen tipado y coherencia de tipo/sentido para movimientos de inventario.
- Idempotencia parcial de movimientos y reservas.
- Consumo parcial vinculado a la reserva; no supera la cantidad original y exige reserva activa.
- Reserva con origen exclusivo, estado válido y liberación con fecha/motivo.
- Devolución de cliente/proveedor con su origen tipado y cantidad positiva.
- Stock mínimo/objetivo y precios/costos de producto no negativos.
- Compatibilidad validada con actor y fecha.
- Ledger de movimientos inmutable mediante trigger.

### Reglas que requieren backend o una decisión funcional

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

No iniciar los servicios hasta que la nueva migración y la suite SQL pasen en GitHub Actions desde una base vacía, los hallazgos de inventario estén resueltos y las reglas que dependen de transacciones estén documentadas como contratos del backend. No fusionar ni desplegar sin aprobación explícita.
