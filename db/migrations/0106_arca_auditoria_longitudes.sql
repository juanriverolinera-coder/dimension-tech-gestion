BEGIN;

ALTER TABLE dimension_tech.arca_configuracion_auditoria
    ALTER COLUMN evento TYPE VARCHAR(120),
    ALTER COLUMN resultado TYPE VARCHAR(120);

COMMIT;
