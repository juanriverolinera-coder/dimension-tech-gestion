# Etapa 4 — Validación E2E y auditoría de integridad

**Alcance:** pruebas automatizadas sobre PostgreSQL completo, con fixtures sintéticos y rollback. No se habilitan pagos externos, ARCA productivo ni despliegues.

## Estado de compilación

| Interfaz / módulo | Commit validado | Resultado |
|---|---|---|
| Web | `0fdb14d5c73ec19fe712a20d5436489e03874cc9` | CI #922 SUCCESS: pruebas, type-check y build frontend; backend SUCCESS |
| Android | `3461d273997a09d78b287c9cca24bcc02cb90b5d` | CI #923 SUCCESS: unit tests y assembleDebug; backend SUCCESS |
| API / PostgreSQL | `b9ac9bfeabb2db224003f0ffbb60c667bc04ad78` | Nueva ejecución CI #925 pendiente al redactar esta versión |

## Cobertura de circuitos

### Ventas → inventario → caja → tesorería
Se amplió `InventoryServiceFullSchemaIntegrationTest` para ejecutar una venta mediante `SalesService` sobre el esquema PostgreSQL completo:
- apertura de sesión de caja y cobro en efectivo;
- venta de producto con control de stock;
- replay idempotente de la misma solicitud;
- rechazo de la misma clave con payload diferente;
- comprobación del egreso de inventario;
- comprobación de que el importe de pago coincide con los ingresos de tesorería y movimientos de caja;
- cierre de caja contra el efectivo teórico.

Los fixtures se revierten al finalizar la prueba.

### Compras → cuentas por pagar → pagos → tesorería
`SupplierTreasuryTariffFullSchemaIntegrationTest` cubre alta y validación de factura, generación de saldo por pagar, solicitud y aprobación de pago, confirmación idempotente, rechazo de replay con datos distintos, movimiento bancario, aplicación y reversión de pagos, y conciliación de saldos.

### Inventario
`InventoryServiceFullSchemaIntegrationTest` cubre reservas, replay, consumo parcial, rechazo de consumo incompatible, liberación de remanente, consumo total, ajustes y rechazo de stock negativo. La extensión añade la venta real que descuenta existencias.

### Tesorería y conciliaciones
`TreasuryConcurrentBankTransferIntegrationTest` ejecuta dos transferencias simultáneas de 300 contra un saldo de 500: debe prosperar exactamente una y el saldo final debe ser 200. La integración de proveedores prueba transferencias, reversión, conciliación bancaria, detección de coincidencias exactas y bloqueo de cierre con renglones pendientes. Además, `TreasuryConcurrentBankTransferIntegrationTest` intenta emparejar simultáneamente el mismo renglón y movimiento desde dos transacciones: exactamente una puede confirmar el vínculo.

## Auditoría de consistencia

Las aserciones del nuevo escenario E2E comparan:
- total confirmado de venta contra total de cobros;
- total de cobros contra ingresos de tesorería;
- total de cobros contra movimientos asociados a la sesión de caja;
- cantidad vendida contra egreso de inventario;
- efectivo teórico contra fondo inicial más cobros en efectivo.

## Pendientes explícitos antes del cierre

1. Esperar y revisar CI #925 sobre el nuevo E2E y corregir cualquier fallo.
2. Agregar una prueba de carrera específica para dos confirmaciones simultáneas del mismo pago a proveedor.
3. Ejecutar y aprobar la prueba concurrente de emparejamiento bancario incorporada en el commit `565314d41abe55a56c4d5cfc1d4624a6d01fa74a`.
4. Ejecutar la auditoría final de saldos y vínculos huérfanos sobre el conjunto completo de pruebas.
5. Registrar resultados finales de Web, Android y backend en esta matriz.

**Criterio de cierre:** todos los trabajos CI aprobados, escenarios de concurrencia aprobados, sin diferencias entre importes operativos y movimientos financieros, y sin despliegue ni activación productiva como parte de esta validación.
