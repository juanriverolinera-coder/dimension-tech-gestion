-- DIMENSION TECH — integridad de jerarquía de categorías.
-- Fixtures sintéticos; todo el escenario termina en ROLLBACK.
BEGIN;

DO $$
DECLARE
  v_root_a UUID := '30000000-0000-4000-8000-000000000001';
  v_root_b UUID := '30000000-0000-4000-8000-000000000002';
  v_child UUID := '30000000-0000-4000-8000-000000000003';
  v_self UUID := '30000000-0000-4000-8000-000000000004';
  v_cycle_rejected BOOLEAN := FALSE;
  v_self_rejected BOOLEAN := FALSE;
BEGIN
  INSERT INTO dimension_tech.categorias_productos
    (id, categoria_padre_id, codigo, nombre, orden_visual, activa, creado_en)
  VALUES
    (v_root_a, NULL, 'CI-CAT-ROOT-A', 'Raíz A CI', 1, TRUE, now()),
    (v_root_b, NULL, 'CI-CAT-ROOT-B', 'Raíz B CI', 2, TRUE, now()),
    (v_child, v_root_a, 'CI-CAT-CHILD', 'Hija CI', 3, TRUE, now());

  -- Un cambio de padre que no forma un ciclo debe seguir permitido.
  UPDATE dimension_tech.categorias_productos
     SET categoria_padre_id = v_root_b
   WHERE id = v_child;

  IF NOT EXISTS (
    SELECT 1
      FROM dimension_tech.categorias_productos
     WHERE id = v_child AND categoria_padre_id = v_root_b
  ) THEN
    RAISE EXCEPTION 'Se rechazó o no se aplicó un cambio de padre válido';
  END IF;

  -- B -> hija -> B formaría un ciclo.
  BEGIN
    UPDATE dimension_tech.categorias_productos
       SET categoria_padre_id = v_child
     WHERE id = v_root_b;
  EXCEPTION WHEN check_violation THEN
    v_cycle_rejected := TRUE;
  END;

  IF NOT v_cycle_rejected THEN
    RAISE EXCEPTION 'Se permitió crear un ciclo en la jerarquía de categorías';
  END IF;

  -- También debe rechazarse una categoría que se referencia a sí misma.
  BEGIN
    INSERT INTO dimension_tech.categorias_productos
      (id, categoria_padre_id, codigo, nombre, orden_visual, activa, creado_en)
    VALUES
      (v_self, v_self, 'CI-CAT-SELF', 'Auto referencia CI', 4, TRUE, now());
  EXCEPTION WHEN check_violation THEN
    v_self_rejected := TRUE;
  END;

  IF NOT v_self_rejected THEN
    RAISE EXCEPTION 'Se permitió una categoría con auto referencia';
  END IF;
END $$;

ROLLBACK;
