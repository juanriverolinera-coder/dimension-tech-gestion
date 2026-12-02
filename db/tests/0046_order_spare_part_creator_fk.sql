-- Verifica la referencia histórica del creador de una necesidad de repuestos.
BEGIN;

DO $test$
DECLARE
    v_definition TEXT;
    v_delete_action "char";
    v_update_action "char";
    v_validated BOOLEAN;
    v_index_valid BOOLEAN;
BEGIN
    SELECT pg_get_constraintdef(c.oid), c.confdeltype, c.confupdtype, c.convalidated
      INTO v_definition, v_delete_action, v_update_action, v_validated
      FROM pg_constraint c
     WHERE c.conrelid = 'dimension_tech.orden_repuestos'::regclass
       AND c.conname = 'fk_orden_repuestos_creado_por'
       AND c.contype = 'f';

    IF NOT FOUND OR v_validated IS DISTINCT FROM TRUE THEN
        RAISE EXCEPTION 'Falta la FK validada de orden_repuestos.creado_por';
    END IF;

    IF v_delete_action <> 'r' OR v_update_action <> 'r'
       OR v_definition NOT ILIKE '%FOREIGN KEY (creado_por) REFERENCES dimension_tech.usuarios(id)%' THEN
        RAISE EXCEPTION 'La FK del creador debe apuntar a usuarios y restringir UPDATE/DELETE: %', v_definition;
    END IF;

    SELECT i.indisvalid
      INTO v_index_valid
      FROM pg_index i
      JOIN pg_class idx ON idx.oid = i.indexrelid
      JOIN pg_namespace n ON n.oid = idx.relnamespace
     WHERE n.nspname = 'dimension_tech'
       AND idx.relname = 'ix_orden_repuestos_creado_por';

    IF v_index_valid IS DISTINCT FROM TRUE THEN
        RAISE EXCEPTION 'Falta el índice válido para orden_repuestos.creado_por';
    END IF;

    IF EXISTS (
        SELECT 1
          FROM dimension_tech.orden_repuestos r
          LEFT JOIN dimension_tech.usuarios u ON u.id = r.creado_por
         WHERE u.id IS NULL
    ) THEN
        RAISE EXCEPTION 'Hay necesidades de repuestos con creador huérfano';
    END IF;
END;
$test$;

ROLLBACK;

SELECT 'OK: creador de necesidad de repuestos vinculado a usuario histórico' AS migration_test;
