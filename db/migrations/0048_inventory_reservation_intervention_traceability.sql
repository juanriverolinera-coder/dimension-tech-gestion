-- Link repair-part reservations and stock movements to the exact workshop intervention.
-- Existing reservations remain valid with intervention_id = NULL.
BEGIN;

ALTER TABLE dimension_tech.orden_intervenciones
    ADD CONSTRAINT uq_orden_intervenciones_id_orden UNIQUE (id, orden_id);

ALTER TABLE dimension_tech.inventario_reservas
    ADD COLUMN intervention_id UUID;

ALTER TABLE dimension_tech.inventario_reservas
    ADD CONSTRAINT fk_inventario_reserva_intervencion_orden
    FOREIGN KEY (intervencion_id, orden_id)
    REFERENCES dimension_tech.orden_intervenciones (id, orden_id);

CREATE INDEX ix_inventario_reservas_intervencion
    ON dimension_tech.inventario_reservas (intervencion_id)
    WHERE intervention_id IS NOT NULL;

ALTER TABLE dimension_tech.inventario_movimientos
    ADD COLUMN intervencion_id UUID;

ALTER TABLE dimension_tech.inventario_movimientos
    ADD CONSTRAINT fk_inventario_movimiento_intervencion_orden
    FOREIGN KEY (intervencion_id, orden_id)
    REFERENCES dimension_tech.orden_intervenciones (id, orden_id);

CREATE INDEX ix_inventario_movimientos_intervencion
    ON dimension_tech.inventario_movimientos (intervencion_id)
    WHERE intervencion_id IS NOT NULL;

COMMIT;
