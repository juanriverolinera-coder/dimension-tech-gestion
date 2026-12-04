# Reversiones de pagos a proveedores

## Estado actual

La confirmación de un pago a proveedor registra un egreso real en `tesoreria_movimientos`, vinculado a una `operaciones_pago` de tipo `PAGO_PROVEEDOR`. La confirmación representa un pago que el administrador ya ejecutó y verificó fuera del sistema; la aplicación no inicia una transferencia bancaria.

La reversión de una aplicación de pago es exclusivamente contable: deshace la imputación contra una factura y restaura su saldo. No modifica el pago confirmado, no acredita dinero en el banco y no debe crear movimientos de tesorería.

Actualmente no existe una operación específica para registrar la devolución bancaria real de un pago a proveedor. Por eso, el sistema no debe tratar la reversión de una aplicación como si fuera un reintegro de fondos.

## Regla de negocio para una futura reversión bancaria

Una devolución bancaria real debe ser una operación distinta, confirmada por un administrador después de verificar el abono en el extracto o comprobante bancario.

La operación deberá:

1. Referenciar el pago original confirmado y su movimiento de tesorería de egreso.
2. Registrar la referencia externa y fecha de la devolución efectivamente recibida.
3. Acreditar un movimiento nuevo de tipo `reversa_pago_proveedor`, sentido `ingreso`, en la misma cuenta y moneda del egreso original.
4. Vincular el nuevo movimiento con el original mediante `movimiento_reversa_id`; nunca editar ni borrar el movimiento original.
5. Exigir clave idempotente, bloqueo transaccional del pago y unicidad de la reversión para evitar dobles acreditaciones.
6. Conservar la trazabilidad de la operación original y la reversa, con usuario, fecha, referencia externa y auditoría.
7. No generar una reversión bancaria mientras queden aplicaciones contables netas vigentes del pago. Primero deben revertirse esas imputaciones mediante el circuito de reversión de aplicaciones.
8. No permitir una devolución superior al egreso original. La primera versión deberá ser de reversión total; las devoluciones parciales requieren un modelo separado de importes acumulados y múltiples comprobantes.

## Efecto contable y de conciliación

- La reversión de imputación restaura el saldo de la factura, pero no cambia el saldo bancario.
- La devolución bancaria real genera un ingreso bancario y aumenta el saldo del libro.
- Una nota de crédito de proveedor reduce la deuda, pero no genera movimientos de tesorería.
- Una nota de crédito reversada deja de reducir la deuda, pero tampoco genera movimientos bancarios.
- La conciliación debe mostrar tanto el egreso original como el ingreso de devolución como movimientos independientes. Si el egreso ya fue conciliado, su vínculo histórico permanece intacto; el nuevo ingreso se concilia en el extracto donde efectivamente aparece.

## Decisión de implementación

No se debe agregar un botón genérico de “anular pago” que cree un ingreso automáticamente. La futura acción debe llamarse, por ejemplo, “Registrar devolución bancaria verificada” y exigir la referencia del abono real. Hasta implementar y probar ese flujo, el pago confirmado se conserva como tal y solo pueden revertirse sus aplicaciones contables.
