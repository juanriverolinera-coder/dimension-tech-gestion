# Auditoría transversal de integridad — Dimensión Tech

Estado: primera auditoría estructural automatizada y revisión manual. No equivale a validación SQL ejecutada ni habilita migraciones productivas.

## Conclusiones

- Se identificaron 172 tablas únicas y 1.697 campos documentados en los ocho documentos revisados. La pasada automatizada encontró cero nombres de tabla duplicados, cero tablas sin ficha de campos, cero tablas sin PK `id` y cero columnas repetidas dentro de una misma tabla. Las 172 fichas incluyen columna explícita de nulabilidad y todas las filas de campos pasaron una comprobación de formato.
- Las referencias FK explícitas apuntan, en general, a tablas definidas en el conjunto documental. La comprobación es preliminar: todavía deben convertirse en constraints SQL reales y validar dependencias circulares y columnas destino.
- Se detectaron relaciones polimórficas críticas, una duplicación de la definición de `documentos_cuenta_corriente` y un campo `ambiente` usado en restricciones de pago pero ausente en la tabla.
- El diccionario no está cerrado. No se generó ni ejecutó todavía un esquema PostgreSQL.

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

## Reglas transversales pendientes de materializar en constraints SQL

1. XOR de persona/organización en perfiles cliente/proveedor y XOR del tercero en cuenta corriente.
2. Integridad marca/modelo/equipo y consistencia de `marca_id` con el modelo.
3. Secuencias por sucursal/año con bloqueo transaccional; prohibido MAX()+1.
4. La autorización refiere a una versión inmutable del presupuesto.
5. Aplicaciones vigentes no superan el importe disponible del pago ni el saldo del documento; validar con bloqueo transaccional.
6. Un ingreso bruto principal por cobro confirmado/cuenta de fondos; comisiones, retenciones y devoluciones como movimientos separados.
7. `caja_movimientos.tesoreria_movimiento_id` UNIQUE; no duplicar el libro financiero.
8. Existencias no negativas por defecto; reservas afectan disponibilidad, no cantidad física.
9. No entregar si falla una prueba obligatoria de calidad; excepción administrativa auditada.
10. No confirmar fiscalidad, caja, pagos ni stock desde sincronización offline.
11. Unicidad parcial para IDs externos, idempotencia y documentos no anulados.
12. No borrar físicamente operaciones confirmadas; usar reversas/compensaciones.

## Decisiones todavía abiertas

- Catálogo exacto de orígenes de inventario y referencias tipadas de alertas/notificaciones.
- Numeración central por sucursal/año para todos los documentos.
- Anticipos, saldos a favor, notas de crédito y devoluciones parciales.
- Valores faltantes de tarifas Comisión/Gremio y redondeo/base de fórmula de módulos.
- Reglas fiscales y redondeos con contador antes de emisión ARCA.
- Catálogo final de medios de pago y cuentas de tesorería.
- Matriz de permisos por acción/sucursal/dato sensible.
- Retención y cifrado de datos personales, identificadores, credenciales temporales y documentos laborales.
- Orden de creación y constraints para FKs circulares.

## Próximo proceso técnico

1. Verificar que las correcciones H-01 a H-08 se mantengan consistentes.
2. Generar DDL PostgreSQL desde las 172 fichas: borrador creado en `db/migrations/0001_initial_schema_draft.sql` con tablas, columnas, 448 FKs y 29 índices únicos de campo.
3. Ejecutar el borrador en PostgreSQL 16 desde una base vacía mediante GitHub Actions (`.github/workflows/validate-postgres-schema.yml`); la ejecución en PostgreSQL 16 desde base vacía terminó correctamente: 172 tablas creadas, 172 PK, 448 FKs, 47 índices únicos y control automático de cantidad aprobado. La primera ejecución detectó que faltaba declarar PK en el DDL; se corrigió. Luego se agregó `0002_integrity_constraints_draft.sql` con 28 CHECKs estructurales y una FK compuesta para validar marca/modelo; ambas migraciones pasaron la ejecución limpia.
4. Incorporar CHECKs de negocio, índices parciales/compuestos restantes y defaults; revisar los constraints que requieren triggers/transacciones.
5. Probar con datos sintéticos: recepción, presupuesto, reparación, consumo de repuesto, venta, pago mixto, devolución, cierre de caja y comprobante fiscal de prueba.
6. Iniciar backend y clientes Android/web contra contratos estables.

## Criterio de cierre

El diccionario se declara cerrado solo cuando desaparecen las FK genéricas críticas, las relaciones quedan tipadas, cada tabla tiene definición completa y el DDL puede crearse desde una base vacía y pasar pruebas automatizadas. Las decisiones comerciales o contables no se inventan: se registran como pendientes hasta su confirmación.


## Integración de integridad de inventario en Etapa 3

La migración de ciclo de reservas se incorpora como `0020_inventory_lifecycle_integrity.sql`, después de las migraciones `0017` a `0019` ya asignadas a proveedores, conciliación bancaria y cierre de medios de pago. Su suite de aceptación se ejecuta como `0013_inventory_reservation_lifecycle.sql`, separada de `0012_bank_reconciliation_integrity.sql`. Las pruebas `0005` y `0008` verifican proyección sintética e índice parcial real; la suite `0013` cubre el ciclo de reserva, consumo parcial, liberación e inmutabilidad del ledger con fixtures y rollback.


## Hallazgo H-10 — Integridad de consumo y estados terminales

La migración 0021 de la secuencia consolidada aplica la misma corrección validada en la rama de auditoría:
- Todo movimiento `consumo_reparacion` exige `reserva_id`.
- Una reserva solo puede pasar a `consumida` cuando el ledger suma exactamente la cantidad original.
- Las reservas consumidas/liberadas no pueden reabrirse.
- La prueba SQL 0013 incluye fixtures sintéticos, rechazos y consumo total válido dentro de la suite que termina en `ROLLBACK`.

No se define la transición automática a `vencida`; la política de expiración continúa pendiente.


## Hallazgo H-11 — Estado inicial de las reservas

La migración 0022 exige que una reserva nueva se inserte únicamente como `activa`; no permite crearla directamente como consumida, liberada o vencida. La prueba SQL 0013 incluye rechazos para inserciones iniciales no activas. La política de vencimiento y su transición automática siguen pendientes.
