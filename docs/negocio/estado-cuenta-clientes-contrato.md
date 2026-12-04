# Estado de cuenta de clientes — contrato funcional y técnico

## Decisión de alcance

La consulta inicial será de solo lectura y estará acotada a una sucursal y una moneda. No se ofrecerá una cuenta consolidada entre sucursales hasta definir permisos multi-sucursal y conversión de monedas.

## Endpoint propuesto

`GET /api/v1/customers/{customerId}/account-statement?branchId={uuid}&currency=ARS&from=2026-01-01&to=2026-12-31`

- Autenticación Bearer.
- Permiso `clientes.ver` en la sucursal solicitada.
- Cliente activo o histórico existente; la baja lógica no debe borrar su historia financiera.
- Fechas opcionales, inclusivas, validadas (`from <= to`).
- Moneda obligatoria para evitar sumar ARS, USD u otras monedas.
- Respuesta paginada/limitada, ordenada por fecha y desempate estable por ID.
- Solo lectura: ninguna consulta debe modificar estados ni reservar créditos.

## Modelo de respuesta

### Resumen
- clienteId, sucursalId, moneda y período;
- total de documentos de deuda;
- cobros netos aplicados;
- créditos emitidos;
- créditos netos aplicados;
- devoluciones/reintegros;
- saldo deudor y saldo a favor, presentados por separado.

### Movimientos cronológicos
Cada elemento expone:
- id y fecha;
- tipo de movimiento;
- número de documento o referencia;
- documento origen y documento relacionado;
- importe débito/crédito;
- importe aplicado y reversado;
- saldo acumulado;
- sucursal y moneda;
- estado y referencia a la operación original, cuando corresponda.

## Reglas de cálculo

1. El universo de la consulta se limita a ventas de la sucursal elegida, cliente y moneda.
2. La deuda nace del documento `deuda_cliente` asociado a la venta.
3. Los cobros se obtienen de `pagos_aplicaciones` unidas a operaciones de pago confirmadas. Las filas con `reversa_de_id` deben netear la aplicación original; nunca se deben sumar como cobro adicional.
4. Los créditos por devoluciones se obtienen de `credito_cliente`. Cuando `venta_id` no está informado, el origen puede reconstruirse por `documento_relacionado_id` hacia el documento de deuda de la venta y desde allí hacia su sucursal.
5. Las compensaciones se calculan por documento crédito y deuda, neteando las filas de reversión de `documentos_compensaciones_reversas`.
6. Las devoluciones con `MISMO_MEDIO` se presentan como reintegros de cobros originales y reversiones de compensaciones, sin duplicar el importe como un crédito nuevo.
7. Las devoluciones con `SALDO_FAVOR` se presentan como nuevo documento de crédito. Sus orígenes consumidos no deben volver a contabilizarse como reintegro adicional.
8. Un crédito disponible es el importe original menos compensaciones netas y consumos/reintegros netos. La pantalla de estado de cuenta es informativa; la aplicación definitiva siempre vuelve a bloquear y validar el crédito dentro de la transacción de venta.
9. Tesorería y caja no son fuentes para recalcular deuda del cliente. Sus movimientos pueden mostrarse como referencia de cobro/reintegro, pero no sumarse además de las aplicaciones contables.
10. No mezclar monedas ni clientes, no sumar pagos pendientes/rechazados y no usar únicamente el estado textual del documento para calcular importes.

## Reglas de seguridad y consistencia

- No aceptar `branchId` sin comprobar el permiso en servidor.
- Verificar que el cliente exista y que cada documento incluido pertenezca a ese cliente.
- Para créditos originados en devoluciones, resolver sucursal mediante la venta/documento original y no por datos enviados por el cliente HTTP.
- No revelar documentos de otra sucursal aunque pertenezcan al mismo cliente.
- Las fechas se interpretan en calendario local de negocio y se almacenan/ordenan usando timestamps de base de datos.
- El endpoint no modifica documentos, aplicaciones, estados ni tesorería.
- Orden estable: fecha del documento/movimiento, timestamp de creación y UUID.

## Pruebas de integración requeridas

1. Venta pagada íntegramente en efectivo: deuda y cobro se compensan; saldo cero.
2. Venta con pago mixto y crédito parcial: se refleja cada origen una sola vez y el saldo final es cero.
3. Crédito de devolución disponible: aparece como crédito con vínculo a la venta de origen.
4. Aplicación parcial del crédito: el disponible disminuye exactamente por el importe aplicado.
5. Devolución `MISMO_MEDIO` de una venta financiada parcialmente con crédito: la compensación se revierte y el crédito original se restituye por el importe exacto.
6. Devolución `SALDO_FAVOR`: se emite un nuevo crédito y se consumen los orígenes reintegrables sin duplicarlos.
7. Reversión de aplicación: se recupera saldo una sola vez y no se genera un cobro/ingreso de tesorería adicional.
8. Dos ventas concurrentes intentan consumir el mismo crédito: el saldo nunca queda negativo.
9. Consulta con sucursal o moneda distinta: no devuelve movimientos ajenos ni mezcla importes.
10. Operaciones de pago pendientes/rechazadas: no se cuentan como cobros confirmados.

## Estado

Este documento define el contrato y los criterios de aceptación. No significa que el endpoint o la pantalla estén implementados. La auditoría estática previa confirmó los controles transaccionales de aplicación de crédito, pero la consulta integral todavía requiere implementación y pruebas PostgreSQL reales.


## Mapeo confirmado contra el esquema y servicios actuales

La inspección del esquema inicial y de los servicios de ventas/devoluciones confirmó estas fuentes concretas:

| Concepto | Fuente | Tratamiento |
|---|---|---|
| Deuda de venta | `documentos_cuenta_corriente` tipo `deuda_cliente`, unido a `ventas` por `venta_id` | Débito por `importe_original`; sucursal desde `ventas.sucursal_id`. |
| Cobro de venta | `pagos_aplicaciones` + `operaciones_pago` tipo `COBRO_VENTA` | Crédito solo cuando la operación está `CONFIRMADA`; netear aplicaciones con `reversa_de_id`. |
| Crédito de devolución | `documentos_cuenta_corriente` tipo `credito_cliente` | Crédito por `importe_original`; para créditos sin `venta_id`, resolver venta/sucursal a través de `documento_relacionado_id`. |
| Crédito aplicado a una venta | `documentos_compensaciones` | Es una asignación entre dos documentos, no un cobro ni un movimiento de tesorería. No sumarlo otra vez al saldo global si ya se contabilizan el débito de la deuda y el crédito emitido. |
| Reversión de compensación | `documentos_compensaciones_reversas` | Revierte la asignación y restituye disponibilidad del crédito; no es un ingreso/egreso de tesorería. |
| Reintegro real registrado | `ventas_devoluciones_pagos` y operación `REINTEGRO_VENTA` | Identifica la porción de cobro original reintegrada. No duplicar el reintegro contando además el movimiento de tesorería. |
| Devolución y su detalle | `ventas_devoluciones` / `ventas_devoluciones_detalles` | Determinan importe devuelto, fecha y tipo de reintegro; la sucursal se obtiene de la venta original. |

### Invariantes que debe respetar la implementación

- La tabla `documentos_cuenta_corriente` no contiene `sucursal_id`: la sucursal se deriva de la venta original. Un crédito de devolución sin `venta_id` solo se incluye si puede resolverse de forma inequívoca por su documento relacionado.
- Las ventas crean el documento `deuda_cliente` con estado textual `pagado` incluso cuando una parte se cubre con saldo a favor y otra con cobros. Por eso el estado textual no sirve para reconstruir saldo ni cobros.
- La aplicación de saldo a favor crea una fila en `documentos_compensaciones`; no crea un nuevo cobro. La consulta debe tratar la compensación como asignación y no duplicar el importe.
- Una reversión de aplicación de pago es una fila nueva en `pagos_aplicaciones` que apunta a la original mediante `reversa_de_id`. La consulta debe presentar el efecto neto y mantener trazabilidad a ambas filas.
- Para una devolución `MISMO_MEDIO`, el reintegro se desglosa por cobros originales y compensaciones consumidas. La compensación revertida restituye crédito; el importe efectivamente reintegrado de un cobro reduce el cobro neto. No se debe volver a emitir un documento `credito_cliente` por esa misma devolución.
- Para una devolución `SALDO_FAVOR`, el backend crea un nuevo documento `credito_cliente` relacionado con el documento de deuda de la venta. Los orígenes consumidos en `ventas_devoluciones_origenes` impiden que se presenten como reintegros adicionales.
- Los importes de `tesoreria_movimientos` y de movimientos de caja son evidencia operativa/financiera, no una segunda fuente de saldo de cuenta corriente.

Esta matriz es la base de la consulta SQL y de sus pruebas. Si un crédito no tiene una cadena de origen verificable hasta una venta de la sucursal consultada, se excluye de forma segura; no se debe inferir la sucursal por el cliente, porque un cliente puede operar en más de una sucursal.

## Criterio contable para el saldo global — precisión de implementación

El saldo global se calcula sobre documentos y cobros netos, no sumando todas las tablas financieras:

- **Neto deudor** = deuda de ventas de la sucursal y moneda consultadas.
- **Neto cobrado** = aplicaciones de cobros confirmados, menos sus reversiones y menos los reintegros efectivamente registrados contra esos cobros originales.
- **Crédito emitido** = documentos `credito_cliente` válidamente vinculados a ventas de esa sucursal y moneda.
- **Posición neta** = deuda − neto cobrado − crédito emitido. Un resultado positivo es saldo deudor; uno negativo es saldo a favor. La respuesta expone ambos importes como valores no negativos y nunca mezcla monedas.

Las compensaciones entre un crédito y una deuda **no vuelven a modificar la posición global**: el crédito ya está incluido como documento a favor y la deuda ya está incluida como débito. La compensación solo determina cuánto de ese crédito sigue disponible y debe aparecer como evento informativo con impacto monetario global cero. Su reversión tiene el mismo tratamiento: restaura disponibilidad, pero no crea otro crédito ni otro cobro.

### Ejemplos de control aritmético

| Caso | Deuda | Cobro neto | Crédito emitido | Resultado |
|---|---:|---:|---:|---:|
| Venta cobrada completa | 100 | 100 | 0 | 0 |
| Venta de 100, cobro 60 y crédito aplicado 40 | 100 | 60 | 40 | 0 |
| Devolución de 50 por `MISMO_MEDIO` sobre una venta cobrada 100 | 100 | 50 | 0 | 50 deudor |
| Devolución de 50 por `SALDO_FAVOR` sobre una venta cobrada 100 | 100 | 100 | 50 | 50 a favor |

En el último caso, el cobro original no se borra ni se registra como un segundo egreso contable: se conserva como cobro histórico y el nuevo documento de crédito representa el importe que el cliente tiene a favor.

### Criterio para la cronología

La cronología debe permitir auditar cada origen, pero distinguir entre:

- **Movimiento con impacto en saldo:** deuda, cobro neto, reintegro aplicado al cobro y emisión de crédito.
- **Evento de aplicación:** compensación o reversión de compensación, con impacto global cero y vínculo a ambos documentos.
- **Referencia operativa:** número de venta, devolución u operación de pago. Los movimientos de caja/tesorería no se vuelven a sumar como movimientos de cuenta corriente.

Los importes del resumen deben calcularse sobre el conjunto completo del período solicitado; la paginación limita únicamente el detalle mostrado. El saldo acumulado del detalle se obtiene con un orden estable y debe incluir el saldo anterior al inicio del período para que el primer movimiento no arranque artificialmente en cero.

### Verificación pendiente antes de codificar

La inspección confirmó el modelo de origen de los cobros y reintegros, pero todavía debe verificarse en el código el contrato exacto de las filas de reversión de `pagos_aplicaciones` (operación asociada, signo y fecha efectiva). No se debe asumir que toda fila con `reversa_de_id` representa un cobro confirmado ni inventar su fecha. La implementación SQL y sus fixtures PostgreSQL deben fijar ese comportamiento antes de habilitar el endpoint.
