-- Evidencia documental y fotográfica asociada a una orden de reparación.
BEGIN;

CREATE TABLE dimension_tech.orden_archivos (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  orden_id UUID NOT NULL REFERENCES dimension_tech.ordenes(id) ON DELETE RESTRICT,
  archivo_id UUID NOT NULL REFERENCES dimension_tech.archivos(id) ON DELETE RESTRICT,
  categoria VARCHAR(24) NOT NULL,
  descripcion VARCHAR(180),
  asociado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON DELETE RESTRICT,
  asociado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT uq_orden_archivos_orden_archivo UNIQUE (orden_id, archivo_id),
  CONSTRAINT ck_orden_archivos_categoria CHECK (categoria IN ('FOTO', 'DOCUMENTO', 'FIRMA'))
);

CREATE INDEX ix_orden_archivos_orden_fecha
  ON dimension_tech.orden_archivos (orden_id, asociado_en DESC);

COMMIT;
