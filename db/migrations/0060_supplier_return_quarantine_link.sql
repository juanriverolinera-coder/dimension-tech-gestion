-- Vincula documentos de devolución al proveedor con los productos aceptados que pasaron a cuarentena.
BEGIN;

ALTER TABLE dimension_tech.inventario_devoluciones
    ADD CONSTRAINT uq_inventario_devolucion_id_receipt_detail
    UNIQUE (id, recepcion_compra_detalle_id);

ALTER TABLE dimension_tech.proveedor_devoluciones_detalles
    ADD COLUMN inventario_devolucion_id UUID;

ALTER TABLE dimension_tech.proveedor_devoluciones_detalles
    ADD CONSTRAINT fk_proveedor_devolucion_detalle_cuarentena
    FOREIGN KEY (inventario_devolucion_id, recepcion_detalle_id)
    REFERENCES dimension_tech.inventario_devoluciones (id, recepcion_compra_detalle_id)
    ON DELETE RESTRICT;

CREATE UNIQUE INDEX uq_proveedor_devolucion_detalle_cuarentena
    ON dimension_tech.proveedor_devoluciones_detalles (inventario_devolucion_id)
    WHERE inventario_devolucion_id IS NOT NULL;

COMMIT;
