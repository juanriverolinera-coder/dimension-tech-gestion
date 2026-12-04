# Notas de crédito de proveedores

## Flujo

1. La devolución al proveedor debe estar en estado `CONFIRMADA`, con constancia de recepción registrada.
2. Administración registra la nota de crédito real recibida del proveedor: factura a acreditar, número, fecha, moneda e importe.
3. El registro queda en estado `PENDIENTE`; no cambia la cuenta corriente.
4. Administración valida la nota. El backend bloquea la devolución, la nota y la factura, comprueba proveedor y moneda, y verifica que el importe no supere el saldo pendiente.
5. En la misma transacción se crea un documento `credito_proveedor` relacionado con la deuda de la factura y la nota pasa a `VALIDADA`.
6. La cuenta corriente muestra por separado pagos y créditos; el saldo se calcula como total de factura menos pagos netos y notas de crédito validadas.

## Controles

- El número de comprobante no puede repetirse para el mismo proveedor, tipo y punto de venta.
- La creación es idempotente y conserva hash de la solicitud.
- La nota debe pertenecer al mismo proveedor que la devolución y la factura.
- La moneda debe coincidir con la factura.
- Solo Administración puede registrar y validar notas.
- La validación serializa operaciones sobre la devolución y la factura para evitar superar el saldo por concurrencia.
- La nota de crédito no genera un movimiento de tesorería: no representa dinero recibido ni pagado.
- La aplicación de pagos calcula el saldo disponible descontando pagos netos y créditos validados; las notas pendientes o reversadas no reducen la deuda. Al validar/revertir créditos y aplicar/revertir pagos, se actualiza el estado del documento de deuda.
- No se altera el historial de pagos ni se borra la deuda original; el crédito queda como documento separado relacionado con ella.

## Alcance actual

- Cada nota de crédito se vincula a una devolución y se aplica a una única factura validada.
- El importe se carga desde el comprobante real recibido; no se estima a partir del costo del inventario devuelto.
- El archivo adjunto es opcional en el contrato, pero la interfaz actual todavía no ofrece carga de archivos.
- La reversión administrativa de una nota validada está disponible para Administración: crea un documento `debito_proveedor` vinculado al crédito original, conserva la nota y registra usuario, fecha y clave idempotente. El saldo vuelve a incorporar el importe de la nota reversada.
- Antes de reversar se comprueba que pagos y otros créditos no superen el total de la factura; si existen aplicaciones posteriores incompatibles, la reversión se bloquea para evitar una deuda incoherente.
- La distribución de una nota entre varias facturas queda para una etapa posterior.
- La nota no se genera automáticamente al despachar ni al confirmar la devolución: debe existir el comprobante emitido por el proveedor.
