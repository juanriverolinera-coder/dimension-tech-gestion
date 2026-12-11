BEGIN;

CREATE TABLE dimension_tech.inventario_salon_saldos (
    producto_id UUID NOT NULL,
    deposito_id UUID NOT NULL,
    cantidad NUMERIC(18,4) NOT NULL CHECK (cantidad >= 0),
    PRIMARY KEY (producto_id, deposito_id),
    FOREIGN KEY (producto_id, deposito_id) REFERENCES dimension_tech.inventario_existencias(producto_id, deposito_id)
);

CREATE TABLE dimension_tech.inventario_transferencias_internas (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    producto_id UUID NOT NULL REFERENCES dimension_tech.productos(id),
    deposito_id UUID NOT NULL REFERENCES dimension_tech.depositos(id),
    hacia_salon BOOLEAN NOT NULL,
    cantidad NUMERIC(18,4) NOT NULL CHECK (cantidad > 0),
    actor_usuario_id UUID NOT NULL REFERENCES dimension_tech.usuarios(id),
    ocurrido_en TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- El salón contiene únicamente stock disponible. Ajustes, reservas y cuarentena
-- consumen primero el remanente del depósito y reducen el saldo del salón si hace falta.
CREATE FUNCTION dimension_tech.limitar_salon_al_disponible() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    UPDATE dimension_tech.inventario_salon_saldos
       SET cantidad = NEW.cantidad_disponible
     WHERE producto_id = NEW.producto_id AND deposito_id = NEW.deposito_id
       AND cantidad > NEW.cantidad_disponible;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tr_inventario_salon_disponible
AFTER UPDATE OF cantidad_disponible ON dimension_tech.inventario_existencias
FOR EACH ROW WHEN (NEW.cantidad_disponible < OLD.cantidad_disponible)
EXECUTE FUNCTION dimension_tech.limitar_salon_al_disponible();

COMMIT;
