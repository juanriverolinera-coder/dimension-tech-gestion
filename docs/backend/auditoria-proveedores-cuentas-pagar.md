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
