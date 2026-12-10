BEGIN;

CREATE TABLE dimension_tech.recepcion_cliente_equipos (
    sucursal_id UUID NOT NULL REFERENCES dimension_tech.sucursales(id),
    cliente_id UUID NOT NULL REFERENCES dimension_tech.clientes(id),
    equipo_id UUID NOT NULL REFERENCES dimension_tech.equipos(id),
    creado_por UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (sucursal_id, cliente_id, equipo_id)
);

CREATE INDEX ix_ordenes_recepcion_cliente
    ON dimension_tech.ordenes (sucursal_id, cliente_id, fecha_recepcion DESC);

COMMIT;
