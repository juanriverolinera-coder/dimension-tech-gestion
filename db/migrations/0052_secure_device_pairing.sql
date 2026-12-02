-- DIMENSION TECH — enrolamiento seguro de equipos mediante código de Administración
BEGIN;

CREATE TABLE IF NOT EXISTS dimension_tech.dispositivo_vinculaciones (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    codigo_hash BYTEA NOT NULL UNIQUE,
    sucursal_id UUID NOT NULL REFERENCES dimension_tech.sucursales(id) ON DELETE RESTRICT,
    puesto_codigo VARCHAR(40) NOT NULL,
    creado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    vence_en TIMESTAMPTZ NOT NULL,
    consumido_en TIMESTAMPTZ,
    consumido_por UUID REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
    revocado_en TIMESTAMPTZ,
    CONSTRAINT ck_dispositivo_vinculacion_consumo
      CHECK ((consumido_en IS NULL AND consumido_por IS NULL)
          OR (consumido_en IS NOT NULL AND consumido_por IS NOT NULL))
);

CREATE INDEX IF NOT EXISTS idx_dispositivo_vinculaciones_pendientes
    ON dimension_tech.dispositivo_vinculaciones(sucursal_id, puesto_codigo, vence_en)
    WHERE consumido_en IS NULL AND revocado_en IS NULL;

-- Las sesiones operativas anteriores no tenían identidad de equipo.
-- Se revocan para que la regla de asignación por dispositivo sea efectiva al actualizar.
UPDATE dimension_tech.sesiones s
   SET revocada_en = now(), motivo_revocacion = 'REQUIERE_VINCULACION_DISPOSITIVO'
  FROM dimension_tech.usuarios u
 WHERE u.id = s.usuario_id
   AND u.empleado_id IS NOT NULL
   AND s.dispositivo_id IS NULL
   AND s.revocada_en IS NULL;

COMMIT;
