# Auditoría inicial — Proveedores, facturas y cuentas por pagar

Fecha: 2026-11-13  
Rama: `feature/backend-central-stage3-sync`  
PR: [#8](https://github.com/juanriverolinera-coder/dimension-tech-gestion/pull/8)

## Alcance revisado

Se inspeccionaron las definiciones de `proveedores`, `proveedor_contactos`, `proveedor_facturas`, `proveedor_pagos`, `proveedor_pagos_aplicaciones`, `operaciones_pago`, `tesoreria_cuentas`, `tesoreria_movimientos`, órdenes de compra y recepciones; además de las migraciones de integridad y de idempotencia.

## Hallazgos confirmados

1. Las relaciones estructurales principales sí están declaradas como claves foráneas en `0001_initial_schema_draft.sql`:
   - proveedor → persona u organización;
   - factura → proveedor, orden de compra, recepción, archivo y usuario validador;
   - pago a proveedor → proveedor, operación de pago, solicitante y aprobador;
   - aplicación → pago, factura, usuario aplicador y aplicación original revertida;
   - orden de compra y recepción → proveedor, sucursal, depósito, usuario y detalles.
2. `0002_integrity_constraints_draft.sql` valida que el proveedor tenga exactamente una persona u organización y que el plazo de pago no sea negativo.
3. Las restricciones actuales no completan la integridad de cuentas por pagar. No se encontraron checks específicos para importes/monedas/estados de factura, pago y aplicación, ni una clave única de comprobante por proveedor.
4. `proveedor_facturas` guarda tipo, punto de venta, número, fechas, moneda, neto, impuestos, total y estado de validación. El número y punto de venta son opcionales en el DDL, por lo que la regla anti-duplicados debe contemplar comprobantes identificados y documentos sin numeración fiscal sin bloquearlos indebidamente.
5. `proveedor_pagos` permite vincular una operación de pago y conserva estado, importe, moneda, solicitud, aprobación y confirmación. `proveedor_pagos_aplicaciones` registra aplicaciones parciales y referencia reversas, pero el DDL por sí solo no impide sobreaplicar una factura ni aplicar pagos de otro proveedor o moneda.
6. El modelo ya dispone de `documentos_cuenta_corriente` y `pagos_aplicaciones` generales. La implementación debe decidir y documentar cómo se relacionan con los libros específicos de proveedor para evitar duplicar deuda o contabilizar dos veces una misma operación.
7. `FullSchemaSmokeTest` no enumera todavía las tablas de proveedor, facturas, pagos ni sus constraints/índices entre las comprobaciones explícitas.

## Hallazgo crítico del CI y corrección aplicada

El workflow `.github/workflows/backend-ci.yml` hacía checkout de `audit/integridad-relacional` sobre `db/migrations` antes de ejecutar las pruebas. Eso podía validar una versión distinta de las migraciones incluidas en la PR.

Se eliminó esa sustitución. El workflow ahora comprueba y aplica las migraciones presentes en el commit de la PR. El cambio quedó en el commit `d07469947bbe1bdbf1fa7d93ff40d6d83038de35`. **Debe pasar una nueva ejecución CI antes de considerar validado este cambio.**

## Trabajo requerido antes de aceptar el módulo

- Definir estados y transiciones permitidas de proveedor, factura y pago.
- Añadir restricciones e índices para identidad de comprobante, importes no negativos/positivos, coherencia de moneda y referencias de reversa.
- Implementar alta/consulta de proveedores, alta y validación de facturas, consulta de deuda y vencimientos.
- Implementar pagos solicitados/aprobados/confirmados y aplicaciones parciales con bloqueo transaccional para impedir sobrepagos y dobles aplicaciones.
- Integrar el pago confirmado con `operaciones_pago` y el libro de tesorería sin permitir operaciones bancarias a roles no administradores.
- Incorporar auditoría, idempotencia, reversas compensatorias y pruebas de rollback/concurrencia.
- Ampliar el smoke test de esquema y las pruebas de integración PostgreSQL 16.

## Criterio de aceptación

No marcar proveedores/cuentas por pagar como completos hasta que el CI aplique el DDL de la propia PR desde una base vacía y las pruebas cubran: alta, duplicados, validación, deuda pendiente, vencimientos, pago parcial, sobreaplicación, proveedor/moneda incorrectos, permisos, idempotencia, reversa y rollback.

No habilita pagos reales, facturación productiva ni despliegue productivo.

## Implementación y validación posterior (2026-11-13)

Se implementó `SupplierService` y `SupplierController` con endpoints versionados para alta/consulta de proveedores, carga/consulta/validación de facturas, estado de cuenta por factura, solicitudes de pago, aprobación, confirmación de pagos ya ejecutados, aplicaciones parciales y reversas.

Se agregó `db/migrations/0017_supplier_payables_integrity.sql`, con checks de importes y fechas, unicidad de códigos y comprobantes, claves idempotentes de facturas/pagos/aplicaciones, índices de consulta y vínculo entre subregistro de proveedor y aplicaciones de cuenta corriente general.

Los pagos no se envían a bancos ni a pasarelas: el endpoint de confirmación registra un pago ya realizado y verificado por un administrador. Requiere cuenta bancaria activa, moneda coincidente y referencia externa. No habilita pagos reales automáticos.

Pruebas confirmadas en commit `17850719f7b7da66cadea3941dcf1eb242a11d90`: backend CI #43525999657, 40 pruebas sin fallas/errores/omisiones; validación de esquema #43526000137, migraciones 0001–0017 aplicadas desde base vacía. El recorrido PostgreSQL de proveedor/factura/deuda/pago/aplicación/reversa pasó.

Este módulo puede considerarse implementado y probado en el alcance indicado. La Etapa 3 completa sigue abierta: conciliación, medios de pago mixtos, devoluciones, tarifas, ARCA, Mercado Pago Point, outbox/inbox, OpenAPI completo, seguridad ampliada, pruebas E2E restantes y staging siguen pendientes.
## Tesorería — transferencias bancarias entre cuentas

Se amplió `TreasuryService` con transferencias Banco → Banco y reversas compensatorias. El flujo exige administrador, bloquea ambas cuentas en orden estable, valida que estén activas y sean bancarias, comprueba moneda y saldo, registra dos movimientos vinculados y usa idempotencia. La reversa registra dos movimientos opuestos con `movimiento_reversa_id` y cambia el estado original a `REVERSADA` sin borrar asientos.

Prueba de integración PostgreSQL: saldo inicial 100 ARS, transferencia de 30 ARS, replay idempotente, rechazo de la misma clave con otro importe, reversa, replay de reversa y comprobación final de saldos 100/0.

Evidencia del head `f5b8751b37a261e8a1afcf181fc47f3e30b1a50f`: backend CI #43527045542, 41 pruebas sin fallas/errores/omisiones; validación de esquema #43527045544, SUCCESS.

El módulo de conciliación de extractos bancarios todavía no está implementado. Tampoco se consideran terminados los pagos mixtos, devoluciones, ARCA, Point ni los demás pendientes de la Etapa 3.
## Conciliación bancaria — implementada y probada

Se agregó la migración `0018_bank_reconciliation.sql` con cabecera y renglones de extracto, claves idempotentes, unicidad de movimientos conciliados e integridad de fechas/importes/sentidos.

El servicio permite cargar un extracto mediante JSON, autoemparejar movimientos por cuenta/moneda/fecha/referencia/importe/sentido, resolver coincidencias manuales, consultar pendientes y cerrar únicamente cuando todos los renglones del extracto están conciliados y el saldo final coincide con el libro. Todos los endpoints requieren ADMIN.

Limitación: todavía no se importan archivos bancarios CSV/OFX ni hay conexión automática a bancos. Los extractos se envían como datos JSON. Tampoco se concilian automáticamente movimientos que solo estén en el libro y no aparezcan en el extracto; su efecto se refleja en la diferencia de saldos.

Prueba PostgreSQL: crea extracto con saldo inicial 0, ingreso 100, egreso 30, ingreso 30; autoempareja tres movimientos, verifica diferencia 0, repite idempotentemente y cierra la conciliación.

Evidencia head `c3ed8824c16dbb9d9243be1c59cf3440365ba000`: backend CI #43528156114 — 42 pruebas sin fallas/errores/omisiones; esquema PostgreSQL #43528156084 — SUCCESS, migraciones 0001–0018.