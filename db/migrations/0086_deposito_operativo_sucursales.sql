BEGIN;

CREATE FUNCTION dimension_tech.asegurar_deposito_operativo(sucursal UUID) RETURNS void
LANGUAGE sql
AS $$
    INSERT INTO dimension_tech.depositos (sucursal_id, codigo, nombre, tipo, permite_venta, activo)
    SELECT s.id, 'PRINCIPAL', 'Depósito principal', 'PRINCIPAL', true, true
      FROM dimension_tech.sucursales s
     WHERE s.id = sucursal AND NOT EXISTS (
        SELECT 1 FROM dimension_tech.depositos d
         WHERE d.sucursal_id = s.id AND d.activo AND upper(d.tipo) <> 'CUARENTENA'
     )
    ON CONFLICT (sucursal_id) WHERE activo AND upper(tipo) <> 'CUARENTENA' DO NOTHING;
$$;

SELECT dimension_tech.asegurar_deposito_operativo(id)
  FROM dimension_tech.sucursales;

COMMIT;
