-- Nota de crédito de proveedor vinculada a una devolución confirmada y a una factura validada.
-- La nota no mueve tesorería: genera un documento crédito y reduce la deuda documental.
BEGIN;

ALTER TABLE dimension_tech.proveedor_devoluciones
    ADD CONSTRAINT uq_proveedor_devolucion_id_proveedor UNIQUE (id, proveedor_id);

ALTER TABLE dimension_tech.proveedor_facturas
    ADD CONSTRAINT uq_proveedor_factura_id_proveedor UNIQUE (id, proveedor_id);

CREATE TABLE dimension_tech.proveedor_notas_credito (
    id UUID PRIMARY KEY,
    proveedor_id UUID NOT NULL REFERENCES dimension_tech.proveedores(id) ON DELETE RESTRICT,
    proveedor_devolucion_id UUID NOT NULL REFERENCES dimension_tech.proveedor_devoluciones(id) ON DELETE RESTRICT,
    proveedor_factura_id UUID NOT NULL REFERENCES dimension_tech.proveedor_facturas(id) ON DELETE RESTRICT,
    tipo_comprobante VARCHAR(16) NOT NULL DEFAULT 'NOTA_CREDITO',
    punto_venta INTEGER,
    numero_comprobante VARCHAR(32) NOT NULL,
    fecha_emision DATE NOT NULL,
    moneda CHAR(3) NOT NULL,
    importe_total NUMERIC(18,2) NOT NULL,
    archivo_id UUID REFERENCES dimension_tech.archivos(id) ON DELETE RESTRICT,
    estado VARCHAR(16) NOT NULL,
    documento_cc_id UUID UNIQUE REFERENCES dimension_tech.documentos_cuenta_corriente(id) ON DELETE RESTRICT,
    idempotencia VARCHAR(128) NOT NULL UNIQUE,
    payload_hash CHAR(64) NOT NULL,
    creado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    creado_en TIMESTAMPTZ NOT NULL,
    validado_por UUID REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    validado_en TIMESTAMPTZ,
    CONSTRAINT fk_proveedor_nota_credito_devolucion_proveedor
        FOREIGN KEY (proveedor_devolucion_id, proveedor_id)
        REFERENCES dimension_tech.proveedor_devoluciones(id, proveedor_id) ON DELETE RESTRICT,
    CONSTRAINT fk_proveedor_nota_credito_factura_proveedor
        FOREIGN KEY (proveedor_factura_id, proveedor_id)
        REFERENCES dimension_tech.proveedor_facturas(id, proveedor_id) ON DELETE RESTRICT,
    CONSTRAINT ck_proveedor_nota_credito_tipo
        CHECK (tipo_comprobante = 'NOTA_CREDITO'),
    CONSTRAINT ck_proveedor_nota_credito_numero
        CHECK (NULLIF(btrim(numero_comprobante), '') IS NOT NULL),
    CONSTRAINT ck_proveedor_nota_credito_punto_venta
        CHECK (punto_venta IS NULL OR punto_venta BETWEEN 0 AND 99999),
    CONSTRAINT ck_proveedor_nota_credito_importe
        CHECK (importe_total > 0),
    CONSTRAINT ck_proveedor_nota_credito_estado
        CHECK (estado IN ('PENDIENTE', 'VALIDADA', 'ANULADA')),
    CONSTRAINT ck_proveedor_nota_credito_validacion
        CHECK ((estado = 'VALIDADA' AND documento_cc_id IS NOT NULL
                AND validado_por IS NOT NULL AND validado_en IS NOT NULL)
            OR (estado <> 'VALIDADA' AND documento_cc_id IS NULL
                AND validado_por IS NULL AND validado_en IS NULL)),
    CONSTRAINT ck_proveedor_nota_credito_hash
        CHECK (payload_hash ~ '^[0-9a-f]{64}$')
);

CREATE UNIQUE INDEX uq_proveedor_nota_credito_comprobante
    ON dimension_tech.proveedor_notas_credito
       (proveedor_id, tipo_comprobante, COALESCE(punto_venta, 0), numero_comprobante);

CREATE INDEX ix_proveedor_notas_credito_factura_estado
    ON dimension_tech.proveedor_notas_credito (proveedor_factura_id, estado);

CREATE INDEX ix_proveedor_notas_credito_devolucion
    ON dimension_tech.proveedor_notas_credito (proveedor_devolucion_id, creado_en DESC);

COMMIT;
