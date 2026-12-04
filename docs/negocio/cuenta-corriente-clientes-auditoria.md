# Auditoría de cuenta corriente de clientes — corte 2026-11-23

## Alcance revisado

Se revisaron `SalesService`, `SalesReturnsService`, `CustomerService` y la pantalla Web de ventas en la rama de integración Stage 4. Esta revisión es estática: no se ejecutaron compilaciones ni pruebas.

## Comportamiento confirmado

- Una venta crea un documento `deuda_cliente` y registra los cobros confirmados como aplicaciones a ese documento.
- La aplicación de saldo a favor se registra en `documentos_compensaciones`, vinculando el documento de crédito con la deuda de la venta.
- Antes de aplicar un crédito, el backend bloquea el documento de crédito con `FOR UPDATE`, valida cliente, moneda y estado, y calcula el disponible neteando aplicaciones y reversiones.
- La operación de venta y su compensación se ejecutan dentro de la misma transacción. La clave de idempotencia evita repetir la venta.
- Una devolución `SALDO_FAVOR` consume los orígenes de cobro y compensación que todavía son reintegrables, y crea un nuevo documento `credito_cliente`; no crea un movimiento de tesorería.
- Una devolución `MISMO_MEDIO` revierte la porción de compensación asociada a la venta. Al hacerlo vuelve a marcar el crédito de origen como `vigente`.
- La consulta de créditos disponibles filtra por cliente, moneda de la caja y estado vigente, y devuelve únicamente documentos con saldo positivo.

## Hallazgos y límites actuales

1. **No existe todavía una vista integral de cuenta corriente de clientes.** `CustomerService` cubre alta, edición, listado y consulta de datos del cliente; no expone un estado de cuenta con documentos, cobros, compensaciones, devoluciones, reversas y saldo neto.
2. **La pantalla Web de clientes no ofrece el historial financiero.** La operación de saldo a favor está disponible en el contexto de ventas, pero Administración no tiene aún una vista consolidada para auditar cómo se formó el saldo.
3. **La deuda original de una venta se inserta inicialmente como pagada.** Esto depende de que el flujo de venta complete correctamente, dentro de la misma transacción, la suma de saldo a favor y cobros. Es coherente con el control transaccional actual, pero una futura consulta de cuenta corriente debe calcular el saldo desde los movimientos/aplicaciones netas, no confiar únicamente en el estado persistido del documento.
4. **La consulta de créditos disponibles y su aplicación deben conservar la misma regla de moneda y cliente.** El backend vuelve a validar y bloquear el crédito al confirmar la venta; la consulta previa es informativa y no reserva el importe.
5. **La revisión no prueba concurrencia real ni escenarios completos de devolución/anulación.** Las pruebas unitarias de aritmética no sustituyen pruebas PostgreSQL con dos ventas concurrentes, devolución parcial, reversión y saldo final.

## Diseño requerido para el próximo paso

Implementar una consulta de estado de cuenta de cliente, con filtros de cliente, moneda y período, que exponga:
- documentos de deuda por venta;
- créditos a favor y su documento de origen;
- cobros confirmados y sus aplicaciones;
- compensaciones entre créditos y deudas;
- devoluciones, reintegros y reversiones;
- saldo por documento y saldo neto del cliente por moneda.

Reglas:
- No mezclar monedas ni compensar entre clientes.
- No contabilizar como cobro una operación pendiente o rechazada.
- No sumar movimientos de tesorería como si fueran documentos de cuenta corriente: tesorería y cuenta corriente son registros relacionados, pero distintos.
- Mostrar trazabilidad al documento/operación original y a cada reversión.
- Calcular saldos con importes netos de reversiones; evitar depender solo del campo de estado.
- La consulta debe respetar permisos y sucursal, y no debe permitir modificar datos.
- Las acciones de cobro, compensación y reversión seguirán siendo operaciones transaccionales independientes, con idempotencia y auditoría.

## Próxima secuencia

1. Definir la consulta de estado de cuenta y su contrato API.
2. Implementar resumen por moneda y detalle cronológico trazable.
3. Conectar la vista en Web desde la ficha del cliente.
4. Agregar pruebas de integración PostgreSQL para venta con pago mixto, saldo a favor parcial/total, reversión de compensación y devolución.
5. Incorporar una prueba concurrente que intente aplicar el mismo crédito desde dos ventas y verifique que el disponible nunca se vuelva negativo.

No se declara compilación ni ejecución de pruebas en este corte.
