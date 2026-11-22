-- Integridad de notas de crédito de proveedores.
BEGIN;

DO $$
BEGIN
    IF to_regclass('dimension_tech.proveedor_notas_credito') IS NULL THEN
        RAISE EXCEPTION 'Falta proveedor_notas_credito';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'fk_proveedor_nota_credito_devolucion_proveedor'
           AND conrelid = 'dimension_tech.proveedor_notas_credito'::regclass
    ) THEN
        RAISE EXCEPTION 'Falta vínculo de nota de crédito con devolución/proveedor';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'fk_proveedor_nota_credito_factura_proveedor'
           AND conrelid = 'dimension_tech.proveedor_notas_credito'::regclass
    ) THEN
        RAISE EXCEPTION 'Falta vínculo de nota de crédito con factura/proveedor';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'ck_proveedor_nota_credito_validacion'
           AND conrelid = 'dimension_tech.proveedor_notas_credito'::regclass
    ) THEN
        RAISE EXCEPTION 'Falta integridad del documento contable de la nota';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
         WHERE schemaname = 'dimension_tech'
           AND indexname = 'uq_proveedor_nota_credito_comprobante'
    ) THEN
        RAISE EXCEPTION 'Falta unicidad del comprobante por proveedor';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'uq_proveedor_devolucion_id_proveedor'
           AND conrelid = 'dimension_tech.proveedor_devoluciones'::regclass
    ) THEN
        RAISE EXCEPTION 'Falta clave compuesta de devolución/proveedor';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint
         WHERE conname = 'uq_proveedor_factura_id_proveedor'
           AND conrelid = 'dimension_tech.proveedor_facturas'::regclass
    ) THEN
        RAISE EXCEPTION 'Falta clave compuesta de factura/proveedor';
    END IF;
END $$;

ROLLBACK;
