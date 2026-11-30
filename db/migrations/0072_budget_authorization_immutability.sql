-- Dimensión Tech — congelar versiones de presupuesto y sus renglones después de una respuesta.
-- Una nueva versión sigue permitida; una versión respondida no se edita ni se elimina.
BEGIN;

CREATE OR REPLACE FUNCTION dimension_tech.fn_proteger_presupuesto_version_autorizada()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
  IF EXISTS (
    SELECT 1
      FROM dimension_tech.autorizaciones_presupuesto ap
     WHERE ap.presupuesto_version_id = OLD.id
  ) THEN
    RAISE EXCEPTION 'La versión de presupuesto ya tiene una respuesta y es inmutable'
      USING ERRCODE = '55000';
  END IF;

  IF TG_OP = 'DELETE' THEN
    RETURN OLD;
  END IF;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_presupuesto_version_autorizada_inmutable
  ON dimension_tech.presupuesto_versiones;

CREATE TRIGGER trg_presupuesto_version_autorizada_inmutable
BEFORE UPDATE OR DELETE ON dimension_tech.presupuesto_versiones
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_proteger_presupuesto_version_autorizada();


CREATE OR REPLACE FUNCTION dimension_tech.fn_proteger_detalle_presupuesto_autorizado()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
  -- Serializa la edición de renglones con la inserción de una respuesta.
  -- En UPDATE se bloquean ambas versiones en orden estable para evitar deadlocks.
  IF TG_OP = 'INSERT' THEN
    PERFORM 1
      FROM dimension_tech.presupuesto_versiones
     WHERE id = NEW.presupuesto_version_id
     FOR UPDATE;
  ELSIF TG_OP = 'DELETE' THEN
    PERFORM 1
      FROM dimension_tech.presupuesto_versiones
     WHERE id = OLD.presupuesto_version_id
     FOR UPDATE;
  ELSE
    PERFORM 1
      FROM dimension_tech.presupuesto_versiones
     WHERE id IN (OLD.presupuesto_version_id, NEW.presupuesto_version_id)
     ORDER BY id
     FOR UPDATE;
  END IF;

  IF TG_OP IN ('UPDATE', 'DELETE') AND EXISTS (
    SELECT 1
      FROM dimension_tech.autorizaciones_presupuesto ap
     WHERE ap.presupuesto_version_id = OLD.presupuesto_version_id
  ) THEN
    RAISE EXCEPTION 'El renglón pertenece a una versión de presupuesto respondida'
      USING ERRCODE = '55000';
  END IF;

  IF TG_OP IN ('INSERT', 'UPDATE') AND EXISTS (
    SELECT 1
      FROM dimension_tech.autorizaciones_presupuesto ap
     WHERE ap.presupuesto_version_id = NEW.presupuesto_version_id
  ) THEN
    RAISE EXCEPTION 'No se pueden agregar o mover renglones a una versión de presupuesto respondida'
      USING ERRCODE = '55000';
  END IF;

  IF TG_OP = 'DELETE' THEN
    RETURN OLD;
  END IF;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_detalle_presupuesto_autorizado_inmutable
  ON dimension_tech.presupuesto_detalles;

CREATE TRIGGER trg_detalle_presupuesto_autorizado_inmutable
BEFORE INSERT OR UPDATE OR DELETE ON dimension_tech.presupuesto_detalles
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_proteger_detalle_presupuesto_autorizado();


CREATE OR REPLACE FUNCTION dimension_tech.fn_bloquear_version_antes_autorizacion()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
  -- La respuesta y cualquier edición de versión se serializan sobre la misma fila.
  PERFORM 1
    FROM dimension_tech.presupuesto_versiones
   WHERE id = NEW.presupuesto_version_id
   FOR UPDATE;
  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_autorizacion_presupuesto_bloquear_version
  ON dimension_tech.autorizaciones_presupuesto;

CREATE TRIGGER trg_autorizacion_presupuesto_bloquear_version
BEFORE INSERT ON dimension_tech.autorizaciones_presupuesto
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_bloquear_version_antes_autorizacion();


CREATE OR REPLACE FUNCTION dimension_tech.fn_presupuesto_autorizacion_append_only()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
  RAISE EXCEPTION 'Las respuestas de autorización de presupuesto son históricas y no se modifican'
    USING ERRCODE = '55000';
END;
$function$;

DROP TRIGGER IF EXISTS trg_autorizacion_presupuesto_append_only
  ON dimension_tech.autorizaciones_presupuesto;

CREATE TRIGGER trg_autorizacion_presupuesto_append_only
BEFORE UPDATE OR DELETE ON dimension_tech.autorizaciones_presupuesto
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_presupuesto_autorizacion_append_only();


CREATE OR REPLACE FUNCTION dimension_tech.fn_rechazar_truncate_presupuesto()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
  RAISE EXCEPTION 'TRUNCATE no está permitido sobre el historial de presupuestos'
    USING ERRCODE = '55000';
END;
$function$;

DROP TRIGGER IF EXISTS trg_presupuesto_versiones_no_truncate
  ON dimension_tech.presupuesto_versiones;
CREATE TRIGGER trg_presupuesto_versiones_no_truncate
BEFORE TRUNCATE ON dimension_tech.presupuesto_versiones
FOR EACH STATEMENT
EXECUTE FUNCTION dimension_tech.fn_rechazar_truncate_presupuesto();

DROP TRIGGER IF EXISTS trg_presupuesto_detalles_no_truncate
  ON dimension_tech.presupuesto_detalles;
CREATE TRIGGER trg_presupuesto_detalles_no_truncate
BEFORE TRUNCATE ON dimension_tech.presupuesto_detalles
FOR EACH STATEMENT
EXECUTE FUNCTION dimension_tech.fn_rechazar_truncate_presupuesto();

DROP TRIGGER IF EXISTS trg_autorizaciones_presupuesto_no_truncate
  ON dimension_tech.autorizaciones_presupuesto;
CREATE TRIGGER trg_autorizaciones_presupuesto_no_truncate
BEFORE TRUNCATE ON dimension_tech.autorizaciones_presupuesto
FOR EACH STATEMENT
EXECUTE FUNCTION dimension_tech.fn_rechazar_truncate_presupuesto();

COMMIT;
