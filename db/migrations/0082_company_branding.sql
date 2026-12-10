BEGIN;

CREATE TABLE dimension_tech.company_branding (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    commercial_name VARCHAR(120) NOT NULL,
    slogan VARCHAR(160) NOT NULL,
    receipt_footer VARCHAR(1000) NOT NULL,
    dark_logo VARCHAR(64),
    light_logo VARCHAR(64)
);

INSERT INTO dimension_tech.company_branding (id, commercial_name, slogan, receipt_footer)
VALUES (1, 'DIMENSIÓN TECH', 'TECNOLOGÍA SIN LÍMITES', '');

COMMIT;
