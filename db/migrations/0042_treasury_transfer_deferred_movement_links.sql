-- A treasury transfer and its two ledger movements form a cyclic reference:
-- the transfer stores both movement IDs, while each movement points back to the transfer.
-- Defer the transfer -> movement FKs until transaction commit so the service can
-- persist all three rows atomically without weakening referential integrity.
ALTER TABLE dimension_tech.transferencias_tesoreria
    DROP CONSTRAINT IF EXISTS fk_transferencias_tesorer_movimiento_salida_id_422,
    DROP CONSTRAINT IF EXISTS fk_transferencias_tesorer_movimiento_entrada_id_423;

ALTER TABLE dimension_tech.transferencias_tesoreria
    ADD CONSTRAINT fk_transferencias_tesorer_movimiento_salida_id_422
        FOREIGN KEY (movimiento_salida_id)
        REFERENCES dimension_tech.tesoreria_movimientos(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT
        DEFERRABLE INITIALLY DEFERRED,
    ADD CONSTRAINT fk_transferencias_tesorer_movimiento_entrada_id_423
        FOREIGN KEY (movimiento_entrada_id)
        REFERENCES dimension_tech.tesoreria_movimientos(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT
        DEFERRABLE INITIALLY DEFERRED;
