BEGIN;

ALTER TABLE dimension_tech.orden_condiciones_fisicas
    ADD COLUMN IF NOT EXISTS punto_x SMALLINT,
    ADD COLUMN IF NOT EXISTS punto_y SMALLINT;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
        WHERE conrelid = 'dimension_tech.orden_condiciones_fisicas'::regclass AND conname = 'ck_orden_condicion_punto') THEN
        ALTER TABLE dimension_tech.orden_condiciones_fisicas
            ADD CONSTRAINT ck_orden_condicion_punto CHECK (
                (punto_x IS NULL AND punto_y IS NULL)
                OR (punto_x IS NOT NULL AND punto_y IS NOT NULL
                    AND punto_x BETWEEN 0 AND 1000 AND punto_y BETWEEN 0 AND 1000)
            );
    END IF;
END $$;

ALTER TABLE dimension_tech.orden_recepciones
    ADD COLUMN IF NOT EXISTS esquema_equipo VARCHAR(12) CHECK (esquema_equipo IN ('MOVIL', 'NOTEBOOK'));

ALTER TABLE dimension_tech.orden_archivos
    ADD COLUMN IF NOT EXISTS es_inicial BOOLEAN NOT NULL DEFAULT false;

COMMIT;
