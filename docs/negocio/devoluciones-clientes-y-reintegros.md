# Devoluciones de clientes, cambios y anulaciones

## Alcance de la revisión

Revisión del circuito actual de ventas, devoluciones, cambios, cuenta corriente, caja y tesorería en la rama de integración Stage 4.

## Comportamiento actual verificado en el código

### Cobro de una venta

- La venta genera un documento de deuda de cliente.
- Cada medio de pago aceptado genera una operación `COBRO_VENTA`, una aplicación a la deuda, un movimiento de tesorería de tipo ingreso y su vínculo operativo con la sesión de caja.
- Los medios que requieren confirmación de un proveedor externo se rechazan mientras no exista el adaptador de confirmación. No se consideran cobrados por el mero hecho de iniciar la operación.
- El total de los medios de pago debe coincidir exactamente con el saldo de la venta después de aplicar saldo a favor.

### Devolución `SALDO_FAVOR`

- Se emite un documento `credito_cliente` en cuenta corriente.
- El crédito queda vinculado al documento original de la venta.
- Se registran los orígenes económicos consumidos para impedir que una misma porción de cobro o saldo se devuelva dos veces.
- No se crea un movimiento de tesorería: el crédito es una obligación comercial con el cliente, no dinero que haya ingresado a caja.

### Devolución `MISMO_MEDIO`

- Exige una sesión de caja abierta de la misma caja y moneda de la venta.
- Distribuye el importe entre los cobros originales y, si corresponde, las compensaciones de saldo a favor aplicadas a la venta.
- Para cobros internos, crea una operación `REINTEGRO_VENTA`, un movimiento de tesorería de egreso vinculado al movimiento de ingreso original y un movimiento operativo en la caja.
- Si el origen requiere un proveedor externo o no tiene cuenta de tesorería interna, la operación se rechaza. No se simula el reintegro externo.
- Si parte del precio original provenía de saldo a favor, esa parte se restaura mediante una reversión de la compensación contable; no genera un egreso de tesorería.
- Las devoluciones parciales consumen solo el importe aún disponible de cada origen. La relación con el movimiento original no tiene una restricción de unicidad que impida varios reintegros parciales.

### Anulación de venta

- La anulación calcula las cantidades pendientes de devolución y exige una condición de producto para cada renglón pendiente.
- Reutiliza el mismo circuito transaccional de devolución y luego cambia el estado de la venta a `ANULADA`.
- Las devoluciones previas se respetan: no se reintegra otra vez lo ya devuelto.
- La clave idempotente y la huella del contenido impiden repetir la operación con datos distintos.

### Cambios de producto

- El producto devuelto genera saldo a favor y ese crédito se aplica a la venta de reemplazo.
- Solo se cobra la diferencia positiva; si queda crédito remanente, permanece como saldo a favor.
- El cambio no crea un reintegro de efectivo por la diferencia negativa.

### Conciliación y cierre de caja

- La conciliación bancaria trabaja sobre movimientos reales registrados en `tesoreria_movimientos`; por eso un reintegro interno registrado como egreso puede conciliarse como tal.
- El cierre de caja calcula el saldo por medio de pago a partir de los movimientos vinculados a la sesión, incluyendo egresos de devoluciones.
- Las notas de crédito y las compensaciones de cuenta corriente no aparecen como movimientos bancarios ni de caja.

## Punto de control operativo que debe quedar explícito

El servicio actual registra la devolución `MISMO_MEDIO` como `EJECUTADA` y crea el movimiento de egreso dentro de la misma transacción. El código no ejecuta una transferencia bancaria externa.

Por lo tanto:

1. Para efectivo, el operador debe entregar físicamente el importe al cliente y recién entonces confirmar la devolución en el sistema.
2. Para una transferencia o reintegro bancario manual, el operador debe realizar primero la operación fuera del sistema, verificar el comprobante o referencia bancaria y luego registrar/confirmar el reintegro.
3. Para medios con proveedor externo, no se debe habilitar la devolución hasta integrar un mecanismo de confirmación verificable.
4. No se debe crear un egreso al preparar o solicitar un reintegro que todavía no fue realizado.
5. Una futura evolución debería separar preparación de devolución y confirmación de reintegro, con usuario, fecha, referencia/comprobante e idempotencia. La conciliación bancaria debe seguir viendo únicamente el movimiento real confirmado.
6. El saldo a favor continúa siendo un documento de cuenta corriente; nunca debe generar automáticamente un movimiento de tesorería.

## Cobertura y límites de validación

- Existe prueba unitaria para el cálculo proporcional de devoluciones parciales y la distribución de centavos entre orígenes.
- La revisión de código confirma los caminos de servicio descritos arriba.
- No se encontró en la cobertura revisada una prueba de integración que ejecute de punta a punta una venta real, una devolución `MISMO_MEDIO`, una devolución `SALDO_FAVOR`, una anulación y el efecto de cada una en caja/tesorería.
- No se declara compilación ni ejecución exitosa de pruebas: los workflows recientes de CI terminan en `startup_failure` antes de asignar jobs.

## Decisión de implementación

Mantener el comportamiento contable actual sin crear movimientos ficticios. Antes de habilitar reintegros automáticos con proveedores o de tratar una transferencia bancaria como ejecutada, implementar un ciclo explícito de preparación y confirmación con evidencia verificable. Hasta entonces, el operador solo debe confirmar en el sistema después de haber realizado el reintegro real por el medio correspondiente.


## Auditoría de uso posterior del saldo a favor

### Controles del backend verificados

- La venta recibe un identificador concreto de documento de crédito y un importe a aplicar; no acepta un importe aislado sin documento.
- Antes de consumirlo, el backend bloquea la fila del crédito con `FOR UPDATE`, comprueba que pertenezca al mismo cliente, que coincida la moneda y que el documento esté vigente.
- El disponible se calcula como importe original menos aplicaciones netas (aplicaciones menos reversiones). La operación y la aplicación al documento de deuda se confirman dentro de la misma transacción de venta.
- Si se consume el total, el crédito pasa a `consumido`; cuando una devolución posterior revierte una compensación, el servicio restaura el estado `vigente`.
- La devolución de una venta que había utilizado crédito distingue esa parte de los cobros reales: revierte la compensación y no crea un egreso de tesorería.
- Los cambios de producto reutilizan el mismo flujo de devolución y venta, dentro de una transacción. La diferencia positiva se cobra; la diferencia a favor queda como crédito.

### Hallazgo de interfaz

El backend admite aplicar un crédito en una venta ordinaria, pero la pantalla Web de ventas no ofrece todavía una consulta de saldos a favor ni controles para elegir el documento de crédito y el importe. La pantalla permite generar saldo a favor en una devolución y el circuito de cambios lo consume internamente, pero el empleado no puede seleccionar ese saldo en una venta nueva desde la interfaz actual.

Por lo tanto, la capacidad existe parcialmente en backend, pero todavía no está completa como flujo operativo de mostrador. No se debe dar por disponible al usuario hasta implementar:
1. Consulta de créditos vigentes por cliente y moneda, mostrando importe original, importe aplicado, importe disponible, documento de origen y estado.
2. Selector de crédito en la venta, limitado al cliente y moneda de la operación.
3. Cálculo automático del disponible y del saldo restante a cobrar, sin permitir que el usuario envíe un importe mayor al disponible.
4. Actualización de la consulta después de confirmar venta, devolución o cambio.

### Refuerzo de cálculo

Se hizo explícito el cálculo del saldo disponible como una función del backend y se agregaron pruebas unitarias para aplicación parcial, consumo total, reversión, exceso de aplicación y valores negativos. Estas pruebas quedaron agregadas al repositorio, pero no se ejecutaron por falta de una ejecución de CI disponible.


## Implementación de consulta y aplicación de saldo a favor en ventas

Se incorporó el endpoint autenticado `GET /api/v1/sales/customers/{customerId}/credits?cashSessionId={id}`. La consulta valida que la sesión exista y esté abierta, exige el permiso de creación de ventas para la sucursal de esa caja, valida que el cliente esté activo y devuelve únicamente créditos vigentes del mismo cliente y moneda de caja con saldo disponible positivo.

La respuesta incluye documento, fecha, importe original, importe aplicado neto y disponible. El cálculo contempla aplicaciones y reversiones; si detecta importes inconsistentes que exceden el crédito original, falla en lugar de mostrar un saldo negativo.

La pantalla Web de ventas ahora:
- Consulta los créditos cuando hay cliente y sesión de caja seleccionados.
- Permite elegir un documento de crédito e indicar cuánto aplicar, hasta su disponible y hasta el total de la venta.
- Muestra el total estimado, crédito aplicado y saldo restante a cobrar.
- Exige que los medios de pago sumen exactamente el saldo restante; si el crédito cubre toda la venta, no exige un medio de pago.
- Limpia la selección del crédito al cambiar cliente, sesión o sucursal y vuelve a consultar después de confirmar una venta.

La validación definitiva continúa en el backend: vuelve a bloquear el documento de crédito y recalcula su disponible dentro de la transacción de venta. El cálculo que muestra la Web es orientativo; no reemplaza esa validación.

La implementación quedó guardada en la rama del PR. No se pudo verificar compilación ni pruebas automatizadas porque el commit no recibió ejecuciones de workflow.
