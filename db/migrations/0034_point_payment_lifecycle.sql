-- Vincula cobros Point pendientes con la venta y sesión de caja que esperan su resultado.
-- No crea ventas ni movimientos financieros; agrega integridad para el flujo de confirmación.
BEGIN;

ALTER TABLE dimension_tech.operaciones_pago
    ADD COLUMN venta_id UUID REFERENCES dimension_tech.ventas(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    ADD COLUMN caja_sesion_id UUID REFERENCES dimension_tech.caja_sesiones(id) ON UPDATE RESTRICT ON DELETE RESTRICT;

ALTER TABLE dimension_tech.terminal_operaciones
    ADD COLUMN venta_id UUID REFERENCES dimension_tech.ventas(id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    ADD COLUMN caja_sesion_id UUID REFERENCES dimension_tech.caja_sesiones(id) ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE INDEX ix_operaciones_pago_caja_pendientes
    ON dimension_tech.operaciones_pago(caja_sesion_id, estado)
    WHERE caja_sesion_id IS NOT NULL;

CREATE INDEX ix_operaciones_pago_venta
    ON dimension_tech.operaciones_pago(venta_id)
    WHERE venta_id IS NOT NULL;

CREATE INDEX ix_terminal_operaciones_venta
    ON dimension_tech.terminal_operaciones(venta_id)
    WHERE venta_id IS NOT NULL;

-- No se puede cerrar una caja mientras exista un cobro externo pendiente o incierto.
CREATE OR REPLACE FUNCTION dimension_tech.fn_bloquear_cierre_caja_con_cobros_pendientes()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
    IF NEW.estado = 'CERRADA' AND OLD.estado IS DISTINCT FROM NEW.estado
       AND EXISTS (
           SELECT 1
             FROM dimension_tech.operaciones_pago op
            WHERE op.caja_sesion_id = OLD.id
              AND op.proveedor = 'MERCADO_PAGO'
              AND op.estado IN ('PENDIENTE_CONFIRMACION', 'RESULTADO_INCIERTO')
       ) THEN
        RAISE EXCEPTION 'No se puede cerrar la caja: hay cobros Mercado Pago pendientes de resolución'
            USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_caja_no_cerrar_con_cobros_point_pendientes
BEFORE UPDATE OF estado ON dimension_tech.caja_sesiones
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_bloquear_cierre_caja_con_cobros_pendientes();

COMMIT;
