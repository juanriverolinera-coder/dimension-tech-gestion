-- Reversión administrativa de notas de crédito ya validadas, sin borrar el documento original.
BEGIN;

ALTER TABLE dimension_tech.proveedor_notas_credito
    DROP CONSTRAINT ck_proveedor_nota_credito_estado,
    DROP CONSTRAINT ck_proveedor_nota_credito_validacion;

ALTER TABLE dimension_tech.proveedor_notas_credito
    ADD COLUMN reversa_documento_cc_id UUID UNIQUE
        REFERENCES dimension_tech.documentos_cuenta_corriente(id) ON DELETE RESTRICT,
    ADD COLUMN reversada_por UUID REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    ADD COLUMN reversada_en TIMESTAMPTZ,
    ADD COLUMN reversa_idempotencia VARCHAR(128) UNIQUE;

ALTER TABLE dimension_tech.proveedor_notas_credito
    ADD CONSTRAINT ck_proveedor_nota_credito_estado
        CHECK (estado IN ('PENDIENTE', 'VALIDADA', 'REVERSADA', 'ANULADA')),
    ADD CONSTRAINT ck_proveedor_nota_credito_validacion
        CHECK (
            (estado = 'PENDIENTE' AND documento_cc_id IS NULL
                AND validado_por IS NULL AND validado_en IS NULL
                AND reversa_documento_cc_id IS NULL AND reversada_por IS NULL
                AND reversada_en IS NULL AND reversa_idempotencia IS NULL)
            OR
            (estado = 'ANULADA' AND documento_cc_id IS NULL
                AND validado_por IS NULL AND validado_en IS NULL
                AND reversa_documento_cc_id IS NULL AND reversada_por IS NULL
                AND reversada_en IS NULL AND reversa_idempotencia IS NULL)
            OR
            (estado = 'VALIDADA' AND documento_cc_id IS NOT NULL
                AND validado_por IS NOT NULL AND validado_en IS NOT NULL
                AND reversa_documento_cc_id IS NULL AND reversada_por IS NULL
                AND reversada_en IS NULL AND reversa_idempotencia IS NULL)
            OR
            (estado = 'REVERSADA' AND documento_cc_id IS NOT NULL
                AND validado_por IS NOT NULL AND validado_en IS NOT NULL
                AND reversa_documento_cc_id IS NOT NULL AND reversada_por IS NOT NULL
                AND reversada_en IS NOT NULL AND reversa_idempotencia IS NOT NULL)
        );

CREATE INDEX ix_proveedor_notas_credito_reversadas
    ON dimension_tech.proveedor_notas_credito (proveedor_factura_id, reversada_en DESC)
    WHERE estado = 'REVERSADA';

COMMIT;
