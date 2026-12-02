BEGIN;

CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_asignacion_laboral_sin_solapamiento()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    IF TG_OP = 'UPDATE' AND NEW.empleado_id IS DISTINCT FROM OLD.empleado_id THEN
        RAISE EXCEPTION 'La asignación laboral no puede cambiar de empleado'
            USING ERRCODE = '23514';
    END IF;

    IF NEW.vigente_desde IS NULL
       OR (NEW.vigente_hasta IS NOT NULL AND NEW.vigente_hasta < NEW.vigente_desde) THEN
        RAISE EXCEPTION 'El intervalo de vigencia laboral no es válido'
            USING ERRCODE = '23514';
    END IF;

    PERFORM 1
      FROM dimension_tech.empleados e
     WHERE e.id = NEW.empleado_id
     FOR UPDATE;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.asignaciones_laborales a
         WHERE a.empleado_id = NEW.empleado_id
           AND a.id IS DISTINCT FROM NEW.id
           AND a.vigente_desde <= COALESCE(NEW.vigente_hasta, 'infinity'::date)
           AND NEW.vigente_desde <= COALESCE(a.vigente_hasta, 'infinity'::date)
    ) THEN
        RAISE EXCEPTION 'Un empleado no puede tener asignaciones laborales con períodos superpuestos'
            USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_asignaciones_laborales_sin_solapamiento
    ON dimension_tech.asignaciones_laborales;

CREATE TRIGGER trg_asignaciones_laborales_sin_solapamiento
BEFORE INSERT OR UPDATE OF empleado_id, vigente_desde, vigente_hasta
ON dimension_tech.asignaciones_laborales
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_asignacion_laboral_sin_solapamiento();

COMMIT;
