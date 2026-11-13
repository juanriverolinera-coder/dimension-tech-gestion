-- DIMENSION TECH — versionado histórico de tarifas y snapshots de presupuestos
-- PostgreSQL 16. Aplicar después de 0001 y 0002.
-- La migración conserva cualquier catálogo/detalle existente; no inventa importes.

BEGIN;

CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TEMPORARY TABLE _tarifa_version_map (
  tarifa_id UUID PRIMARY KEY,
  tarifa_version_id UUID NOT NULL UNIQUE
) ON COMMIT DROP;

CREATE TABLE dimension_tech.tarifas_versiones (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  tarifa_id UUID NOT NULL REFERENCES dimension_tech.tarifas(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
  moneda CHAR(3) NOT NULL,
  formula_tipo VARCHAR(24) NOT NULL,
  formula_config JSONB NOT NULL DEFAULT '{}'::jsonb,
  vigente_desde TIMESTAMPTZ NOT NULL,
  vigente_hasta TIMESTAMPTZ,
  creada_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
  creada_en TIMESTAMPTZ NOT NULL DEFAULT now(),
  motivo TEXT,
  CONSTRAINT ck_tarifas_versiones_vigencia
    CHECK (vigente_hasta IS NULL OR vigente_hasta > vigente_desde)
);

-- Para catálogos ya poblados, conserva los valores y fechas originales.
-- DATE se interpreta a medianoche de Argentina; no se cargan valores monetarios nuevos.
WITH nuevas_versiones AS (
  INSERT INTO dimension_tech.tarifas_versiones
    (tarifa_id, moneda, formula_tipo, formula_config, vigente_desde, vigente_hasta, creada_por, creada_en, motivo)
  SELECT
    t.id, t.moneda, t.formula_tipo, t.formula_config,
    (t.vigente_desde::timestamp AT TIME ZONE 'America/Argentina/Buenos_Aires'),
    CASE WHEN t.vigente_hasta IS NULL THEN NULL
      ELSE ((t.vigente_hasta + 1)::timestamp AT TIME ZONE 'America/Argentina/Buenos_Aires') END,
    t.creada_por, t.creada_en, 'Migración del esquema tarifario anterior'
  FROM dimension_tech.tarifas t
  RETURNING tarifa_id, id
)
INSERT INTO _tarifa_version_map (tarifa_id, tarifa_version_id)
SELECT tarifa_id, id FROM nuevas_versiones;

-- Las líneas tarifarias pasan a pertenecer a una versión concreta.
-- Primero se retira la FK anterior: PostgreSQL valida las referencias inmediatamente.
ALTER TABLE dimension_tech.tarifas_detalles
  DROP CONSTRAINT fk_tarifas_detalles_tarifa_id_415;

UPDATE dimension_tech.tarifas_detalles d
SET tarifa_id = m.tarifa_version_id
FROM _tarifa_version_map m
WHERE d.tarifa_id = m.tarifa_id;
ALTER TABLE dimension_tech.tarifas_detalles
  RENAME COLUMN tarifa_id TO tarifa_version_id;
ALTER TABLE dimension_tech.tarifas_detalles
  DROP COLUMN vigente_desde,
  DROP COLUMN vigente_hasta;
ALTER TABLE dimension_tech.tarifas_detalles
  ADD CONSTRAINT fk_tarifas_detalles_version
  FOREIGN KEY (tarifa_version_id) REFERENCES dimension_tech.tarifas_versiones(id)
  ON UPDATE RESTRICT ON DELETE RESTRICT;

-- Cada presupuesto conserva la versión exacta que originó sus importes.
ALTER TABLE dimension_tech.presupuesto_versiones
  DROP CONSTRAINT fk_presupuesto_versiones_tarifa_id_59;

UPDATE dimension_tech.presupuesto_versiones pv
SET tarifa_id = m.tarifa_version_id
FROM _tarifa_version_map m
WHERE pv.tarifa_id = m.tarifa_id;
ALTER TABLE dimension_tech.presupuesto_versiones
  RENAME COLUMN tarifa_id TO tarifa_version_id;
ALTER TABLE dimension_tech.presupuesto_versiones
  ADD CONSTRAINT fk_presupuesto_versiones_tarifa_version
  FOREIGN KEY (tarifa_version_id) REFERENCES dimension_tech.tarifas_versiones(id)
  ON UPDATE RESTRICT ON DELETE RESTRICT;

-- El detalle apunta al renglón exacto, no solo a la modalidad.
-- Se deja NULL para conceptos que no provienen de una tarifa de mano de obra.
ALTER TABLE dimension_tech.presupuesto_detalles
  ADD COLUMN tarifa_detalle_id UUID;
ALTER TABLE dimension_tech.presupuesto_detalles
  DROP CONSTRAINT fk_presupuesto_detalles_tarifa_id_63;
ALTER TABLE dimension_tech.presupuesto_detalles
  DROP COLUMN tarifa_id;
ALTER TABLE dimension_tech.presupuesto_detalles
  ADD CONSTRAINT fk_presupuesto_detalles_tarifa_detalle
  FOREIGN KEY (tarifa_detalle_id) REFERENCES dimension_tech.tarifas_detalles(id)
  ON UPDATE RESTRICT ON DELETE RESTRICT;

-- El catálogo queda estable: una fila por modalidad. Las vigencias y fórmulas
-- viven en tarifas_versiones.
ALTER TABLE dimension_tech.tarifas
  DROP COLUMN moneda,
  DROP COLUMN formula_tipo,
  DROP COLUMN formula_config,
  DROP COLUMN vigente_desde,
  DROP COLUMN vigente_hasta;

ALTER TABLE dimension_tech.tarifas_versiones
  ADD CONSTRAINT ex_tarifas_versiones_sin_superposicion
  EXCLUDE USING gist (
    tarifa_id WITH =,
    tstzrange(vigente_desde, COALESCE(vigente_hasta, 'infinity'::timestamptz), '[)') WITH &&
  );

CREATE INDEX ix_tarifas_versiones_busqueda_vigencia
  ON dimension_tech.tarifas_versiones (tarifa_id, vigente_desde DESC);

CREATE UNIQUE INDEX uq_tarifas_detalles_version_ambito
  ON dimension_tech.tarifas_detalles (
    tarifa_version_id,
    codigo_trabajo,
    COALESCE(tipo_equipo_id, '00000000-0000-0000-0000-000000000000'::uuid),
    COALESCE(marca_id, '00000000-0000-0000-0000-000000000000'::uuid),
    COALESCE(modelo_id, '00000000-0000-0000-0000-000000000000'::uuid)
  );

CREATE INDEX ix_presupuesto_detalles_tarifa_detalle
  ON dimension_tech.presupuesto_detalles (tarifa_detalle_id)
  WHERE tarifa_detalle_id IS NOT NULL;

-- Los presupuestos históricos mantienen descripción, precio, subtotal y snapshot JSON
-- originales. La migración no recalcula importes ni modifica autorizaciones.

COMMIT;
