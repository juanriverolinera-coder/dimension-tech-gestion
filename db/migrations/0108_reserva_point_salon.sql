BEGIN;

-- El salón es una porción del disponible. Al liberar se repone sólo lo que
-- salió de él, aunque haya habido otras ventas o transferencias entretanto.
ALTER TABLE dimension_tech.inventario_reservas
    ADD COLUMN IF NOT EXISTS cantidad_salon NUMERIC(18,4) NOT NULL DEFAULT 0
        CHECK (cantidad_salon >= 0 AND cantidad_salon <= cantidad);

COMMIT;
