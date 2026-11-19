BEGIN;

CREATE TABLE IF NOT EXISTS dimension_tech.comprobantes_fiscales_relaciones (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    comprobante_nuevo_id UUID NOT NULL
        REFERENCES dimension_tech.comprobantes_fiscales(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    comprobante_original_id UUID NOT NULL
        REFERENCES dimension_tech.comprobantes_fiscales(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    tipo_comprobante_original INTEGER NOT NULL CHECK (tipo_comprobante_original > 0),
    punto_venta_original INTEGER NOT NULL CHECK (punto_venta_original BETWEEN 1 AND 99998),
    numero_original BIGINT NOT NULL CHECK (numero_original BETWEEN 1 AND 99999999),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_comprobante_fiscal_relacion_no_self
        CHECK (comprobante_nuevo_id <> comprobante_original_id),
    CONSTRAINT uq_comprobante_fiscal_relacion
        UNIQUE (comprobante_nuevo_id, comprobante_original_id)
);

CREATE INDEX IF NOT EXISTS ix_comprobantes_fiscales_relacion_original
    ON dimension_tech.comprobantes_fiscales_relaciones (comprobante_original_id);

CREATE OR REPLACE FUNCTION dimension_tech.validar_relacion_comprobante_fiscal()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    nuevo RECORD;
    original RECORD;
BEGIN
    SELECT cf.id, cf.configuracion_fiscal_id, cf.tipo_comprobante::integer AS tipo,
           cf.estado
      INTO nuevo
      FROM dimension_tech.comprobantes_fiscales cf
     WHERE cf.id = NEW.comprobante_nuevo_id;

    SELECT cf.id, cf.configuracion_fiscal_id, cf.tipo_comprobante::integer AS tipo,
           cf.numero_comprobante, cf.estado, pv.numero_punto_venta
      INTO original
      FROM dimension_tech.comprobantes_fiscales cf
      JOIN dimension_tech.puntos_venta_fiscales pv ON pv.id = cf.punto_venta_fiscal_id
     WHERE cf.id = NEW.comprobante_original_id;

    IF nuevo.id IS NULL OR original.id IS NULL
       OR nuevo.configuracion_fiscal_id <> original.configuracion_fiscal_id
       OR original.estado <> 'AUTORIZADO'
       OR original.tipo <> NEW.tipo_comprobante_original
       OR original.numero_comprobante <> NEW.numero_original
       OR original.numero_punto_venta <> NEW.punto_venta_original THEN
        RAISE EXCEPTION 'El comprobante original asociado no está autorizado o sus coordenadas no coinciden';
    END IF;

    IF NOT (
        (nuevo.tipo IN (2,3) AND original.tipo IN (1,2,3,4,5,34,39,60,63)) OR
        (nuevo.tipo IN (7,8) AND original.tipo IN (6,7,8,9,10,35,40,61,64)) OR
        (nuevo.tipo IN (12,13) AND original.tipo IN (11,12,13,15))
    ) THEN
        RAISE EXCEPTION 'El tipo de comprobante original no es compatible con la nota';
    END IF;
    RETURN NEW;
END $$;

DROP TRIGGER IF EXISTS trg_validar_relacion_comprobante_fiscal
    ON dimension_tech.comprobantes_fiscales_relaciones;
CREATE TRIGGER trg_validar_relacion_comprobante_fiscal
    BEFORE INSERT OR UPDATE ON dimension_tech.comprobantes_fiscales_relaciones
    FOR EACH ROW EXECUTE FUNCTION dimension_tech.validar_relacion_comprobante_fiscal();

CREATE OR REPLACE FUNCTION dimension_tech.exigir_relacion_en_nota_fiscal()
RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    voucher_type INTEGER;
    relation_count INTEGER;
BEGIN
    SELECT tipo_comprobante::integer INTO voucher_type
      FROM dimension_tech.comprobantes_fiscales WHERE id = NEW.id;
    IF voucher_type IN (2,3,7,8,12,13) THEN
        SELECT count(*) INTO relation_count
          FROM dimension_tech.comprobantes_fiscales_relaciones
         WHERE comprobante_nuevo_id = NEW.id;
        IF relation_count < 1 THEN
            RAISE EXCEPTION 'La nota de crédito/débito requiere al menos un comprobante original asociado';
        END IF;
    END IF;
    RETURN NULL;
END $$;

DROP TRIGGER IF EXISTS trg_exigir_relacion_en_nota_fiscal
    ON dimension_tech.comprobantes_fiscales;
CREATE CONSTRAINT TRIGGER trg_exigir_relacion_en_nota_fiscal
    AFTER INSERT OR UPDATE ON dimension_tech.comprobantes_fiscales
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION dimension_tech.exigir_relacion_en_nota_fiscal();

COMMIT;
