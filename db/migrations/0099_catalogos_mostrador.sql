BEGIN;

CREATE TABLE IF NOT EXISTS dimension_tech.clientes_equipos (
    cliente_id UUID NOT NULL REFERENCES dimension_tech.clientes(id),
    equipo_id UUID NOT NULL REFERENCES dimension_tech.equipos(id),
    PRIMARY KEY (cliente_id, equipo_id)
);
CREATE INDEX IF NOT EXISTS idx_clientes_equipos_equipo ON dimension_tech.clientes_equipos(equipo_id);

INSERT INTO dimension_tech.tipos_equipo (codigo, nombre, requiere_imei, estado)
SELECT nombre_tipo.codigo, nombre_tipo.nombre, nombre_tipo.imei, 'ACTIVO'
FROM (VALUES ('CELULAR', 'Celular / Smartphone', true), ('TABLET', 'Tablet', false),
    ('NOTEBOOK', 'Notebook / Laptop', false), ('PC_ESCRITORIO', 'PC de escritorio', false),
    ('CONSOLA', 'Consola', false), ('ACCESORIO_AUDIO', 'Accesorio / Audio', false), ('OTRO', 'Otro', false)
) AS nombre_tipo(codigo, nombre, imei)
WHERE NOT EXISTS (SELECT 1 FROM dimension_tech.tipos_equipo t WHERE t.codigo = nombre_tipo.codigo);

UPDATE dimension_tech.tipos_equipo SET estado = 'ACTIVO'
WHERE codigo IN ('CELULAR','TABLET','NOTEBOOK','PC_ESCRITORIO','CONSOLA','ACCESORIO_AUDIO','OTRO')
  AND upper(estado) NOT IN ('ACTIVO','ACTIVA');

INSERT INTO dimension_tech.estados_orden (codigo, nombre, orden_visual, es_final, activo)
VALUES ('RECIBIDA', 'Recibida', 10, false, true)
ON CONFLICT (codigo) DO UPDATE SET activo = true WHERE NOT estados_orden.activo;

INSERT INTO dimension_tech.medios_pago (codigo, nombre, proveedor, requiere_confirmacion, afecta_caja_fisica, activo)
VALUES ('EFECTIVO','Efectivo',NULL,false,true,true),
       ('TRANSFERENCIA','Transferencia bancaria',NULL,false,false,true),
       ('DEBITO','Tarjeta de débito',NULL,false,false,true),
       ('CREDITO','Tarjeta de crédito',NULL,false,false,true),
       ('MERCADO_PAGO_QR','Mercado Pago / QR','MERCADO_PAGO',true,false,true)
ON CONFLICT (codigo) DO UPDATE SET activo = true WHERE NOT medios_pago.activo;

CREATE OR REPLACE FUNCTION dimension_tech.asegurar_caja_pos_principales(sucursal UUID) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    caja UUID;
    codigo_caja TEXT := 'PRINCIPAL-' || substr(replace(sucursal::text, '-', ''), 1, 14);
BEGIN
    PERFORM 1 FROM dimension_tech.sucursales WHERE id = sucursal FOR UPDATE;
    IF NOT FOUND THEN RETURN; END IF;
    SELECT id INTO caja FROM dimension_tech.cajas WHERE sucursal_id = sucursal AND codigo = codigo_caja LIMIT 1;
    IF caja IS NULL THEN
        INSERT INTO dimension_tech.cajas (sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
        VALUES (sucursal, codigo_caja, 'Caja principal', 'ARS', 'ACTIVA', true, now()) RETURNING id INTO caja;
    ELSE
        UPDATE dimension_tech.cajas SET estado = 'ACTIVA' WHERE id = caja AND upper(estado) <> 'ACTIVA';
    END IF;
    UPDATE dimension_tech.puestos_pos SET activo = true
    WHERE caja_id = caja AND sucursal_id = sucursal AND codigo = 'PRINCIPAL' AND NOT activo;
    IF NOT EXISTS (SELECT 1 FROM dimension_tech.puestos_pos WHERE caja_id = caja AND sucursal_id = sucursal AND codigo = 'PRINCIPAL') THEN
        INSERT INTO dimension_tech.puestos_pos (sucursal_id, caja_id, codigo, nombre, activo)
        VALUES (sucursal, caja, 'PRINCIPAL', 'Puesto POS principal', true);
    END IF;
END;
$$;

SELECT dimension_tech.asegurar_caja_pos_principales(id) FROM dimension_tech.sucursales;

COMMIT;
