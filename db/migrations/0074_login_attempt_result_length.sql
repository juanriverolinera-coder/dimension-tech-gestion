-- Los resultados de autenticación incluyen estados descriptivos de hasta 26 caracteres.
-- El tamaño original de 16 caracteres truncaba el registro de credenciales temporales vencidas.
BEGIN;

ALTER TABLE dimension_tech.intentos_acceso
    ALTER COLUMN resultado TYPE VARCHAR(32);

COMMIT;
