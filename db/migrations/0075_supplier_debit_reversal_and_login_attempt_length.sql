-- Extend supplier current-account documents with auditable debit reversals.
-- Also widen login attempt result codes to retain the full authentication state.
BEGIN;

ALTER TABLE dimension_tech.documentos_cuenta_corriente
    DROP CONSTRAINT ck_documento_cc_tercero_y_origen;

ALTER TABLE dimension_tech.documentos_cuenta_corriente
    ADD CONSTRAINT ck_documento_cc_tercero_y_origen CHECK (
        (
        (
            tipo IN ('deuda_cliente', 'credito_cliente')
            AND cliente_id IS NOT NULL
            AND proveedor_id IS NULL
            AND proveedor_factura_id IS NULL
            AND num_nonnulls(venta_id, orden_id, documento_relacionado_id) = 1
        )
        OR
        (
            tipo IN ('deuda_proveedor', 'credito_proveedor', 'debito_proveedor')
            AND proveedor_id IS NOT NULL
            AND cliente_id IS NULL
            AND venta_id IS NULL
            AND orden_id IS NULL
            AND num_nonnulls(proveedor_factura_id, documento_relacionado_id) = 1
        )
        )
        AND importe_original > 0
    );

ALTER TABLE dimension_tech.intentos_acceso
    ALTER COLUMN resultado TYPE VARCHAR(32);

COMMIT;
