-- Sessions use physical terminal IDs, not per-user device access IDs.
BEGIN;
ALTER TABLE dimension_tech.sesiones DROP CONSTRAINT fk_sesiones_dispositivo_id_324;
-- Revoke legacy sessions before converting their historical device references.
UPDATE dimension_tech.sesiones
SET revocada_en = COALESCE(revocada_en, now()),
    motivo_revocacion = COALESCE(motivo_revocacion, 'REQUIERE_VINCULACION_DISPOSITIVO')
WHERE dispositivo_id IS NOT NULL;
UPDATE dimension_tech.sesiones s
SET dispositivo_id = d.terminal_id
FROM dimension_tech.dispositivos_acceso d
WHERE s.dispositivo_id = d.id;
ALTER TABLE dimension_tech.sesiones
ADD CONSTRAINT fk_sesiones_terminal_id FOREIGN KEY (dispositivo_id)
REFERENCES dimension_tech.dispositivos_terminales(id) ON UPDATE RESTRICT ON DELETE RESTRICT;
COMMIT;
