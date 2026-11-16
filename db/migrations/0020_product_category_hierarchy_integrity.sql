-- Dimensión Tech — impedir ciclos en la jerarquía de categorías de productos.
-- La mutación del árbol se serializa por advisory lock transaccional para evitar
-- que dos escrituras concurrentes creen un ciclo entre sí.
BEGIN;

CREATE OR REPLACE FUNCTION dimension_tech.fn_rechazar_ciclo_categoria_producto()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
BEGIN
  IF NEW.categoria_padre_id IS NULL THEN
    RETURN NEW;
  END IF;

  PERFORM pg_advisory_xact_lock(
    hashtextextended('dimension_tech.categorias_productos.hierarchy', 0)
  );

  IF NEW.categoria_padre_id = NEW.id THEN
    RAISE EXCEPTION 'Una categoría no puede ser su propia categoría padre'
      USING ERRCODE = '23514';
  END IF;

  IF EXISTS (
    WITH RECURSIVE ancestros(id, categoria_padre_id) AS (
      SELECT c.id, c.categoria_padre_id
        FROM dimension_tech.categorias_productos c
       WHERE c.id = NEW.categoria_padre_id
      UNION
      SELECT c.id, c.categoria_padre_id
        FROM dimension_tech.categorias_productos c
        JOIN ancestros a ON c.id = a.categoria_padre_id
    )
    SELECT 1
      FROM ancestros
     WHERE id = NEW.id
  ) THEN
    RAISE EXCEPTION 'La operación crearía un ciclo en categorias_productos'
      USING ERRCODE = '23514';
  END IF;

  RETURN NEW;
END;
$function$;

DROP TRIGGER IF EXISTS trg_categorias_productos_rechazar_ciclo
  ON dimension_tech.categorias_productos;

CREATE TRIGGER trg_categorias_productos_rechazar_ciclo
BEFORE INSERT OR UPDATE OF categoria_padre_id
ON dimension_tech.categorias_productos
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_rechazar_ciclo_categoria_producto();

COMMIT;
