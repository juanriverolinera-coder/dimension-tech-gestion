-- Huella del contenido de devoluciones para impedir reutilizar una clave con otra operación.
BEGIN;
ALTER TABLE dimension_tech.ventas_devoluciones
  ADD COLUMN payload_hash CHAR(64);
COMMIT;
