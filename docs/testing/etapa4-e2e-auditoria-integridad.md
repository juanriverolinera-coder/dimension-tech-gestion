# Etapa 4 — Validación E2E y auditoría de integridad

**Alcance:** pruebas automatizadas sobre PostgreSQL completo, con fixtures sintéticos y rollback. No se habilitan pagos externos, ARCA productivo ni despliegues.

## Estado de compilación

| Interfaz / módulo | Commit validado | Resultado |
|---|---|---|
| Web | `0fdb14d5c73ec19fe712a20d5436489e03874cc9` | CI #922 SUCCESS: pruebas, type-check y build frontend; backend SUCCESS |
| Android | `3461d273997a09d78b287c9cca24bcc02cb90b5d` | CI #923 SUCCESS: unit tests y assembleDebug; backend SUCCESS |
| API / PostgreSQL | `c9f9d3e04de0ab7268b175bf1bb831cc10e983e3` | CI #936 SUCCESS: 147 pruebas, 0 fallas, 0 errores, 0 omitidas; PostgreSQL 16 y BUILD SUCCESS |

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
`SupplierTreasuryTariffFullSchemaIntegrationTest` cubre alta y validación de factura, generación de saldo por pagar, solicitud y aprobación de pago, confirmación idempotente, rechazo de replay con datos distintos, movimiento bancario, aplicación y reversión de pagos, y conciliación de saldos. Su segundo escenario crea un pago aprobado y dispara dos confirmaciones simultáneas con claves idempotentes diferentes: exactamente una confirma, se genera una única operación y un único egreso de tesorería, y el saldo bancario pasa de 500 a 400.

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

1. CI #930 aprobó el E2E de venta/stock/caja/tesorería y la carrera de conciliación bancaria: 146 pruebas, 0 fallas, 0 errores.
2. La carrera de dos confirmaciones simultáneas del mismo pago a proveedor quedó aprobada en CI #936: una confirmación ganadora, una rechazada, una operación y un egreso.
3. Ejecutar la auditoría SQL de solo lectura `docs/testing/etapa4-auditoria-integridad.sql` en un entorno de validación con datos completos y registrar sus siete consultas sin anomalías.
4. Registrar cualquier diferencia detectada en la auditoría de saldos/vínculos antes del cierre.

**Criterio de cierre:** todos los trabajos CI aprobados, escenarios de concurrencia aprobados, sin diferencias entre importes operativos y movimientos financieros, y sin despliegue ni activación productiva como parte de esta validación.

## Auditoría SQL reproducible

Se agregó `docs/testing/etapa4-auditoria-integridad.sql`, un conjunto de siete consultas de solo lectura para comprobar pagos de proveedores, operaciones de pago, movimientos de tesorería, vínculos de caja, egresos de stock, documentos de deuda y cierres de conciliación. Cada consulta debe devolver cero filas. Este archivo aún requiere ejecutarse sobre una base de validación poblada; CI valida los escenarios sintéticos mediante las pruebas de integración, pero no se afirma que la auditoría global de datos reales ya se haya ejecutado.
