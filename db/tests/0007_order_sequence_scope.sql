-- Verifica que la secuencia de órdenes sea independiente por sucursal y año.
DO $$
DECLARE
    definition TEXT;
BEGIN
    SELECT pg_get_indexdef('dimension_tech.uq_ordenes_sucursal_anio_secuencia'::regclass)
      INTO definition;

    IF definition NOT ILIKE '%(sucursal_id, anio, secuencia_anual)%' THEN
        RAISE EXCEPTION 'Índice de numeración con alcance incorrecto: %', definition;
    END IF;

    IF to_regclass('dimension_tech.uq_ordenes_anio_secuencia') IS NOT NULL THEN
        RAISE EXCEPTION 'Sigue presente el índice global anterior de numeración';
    END IF;
END $$;

CREATE TEMP TABLE order_sequence_scope_test (
    sucursal_id UUID NOT NULL,
    anio SMALLINT NOT NULL,
    secuencia_anual BIGINT NOT NULL
);
CREATE UNIQUE INDEX order_sequence_scope_test_uq
    ON order_sequence_scope_test (sucursal_id, anio, secuencia_anual);

DO $$
DECLARE
    branch_one UUID := gen_random_uuid();
    branch_two UUID := gen_random_uuid();
BEGIN
    INSERT INTO order_sequence_scope_test VALUES (branch_one, 2026, 1);
    INSERT INTO order_sequence_scope_test VALUES (branch_two, 2026, 1);

    BEGIN
        INSERT INTO order_sequence_scope_test VALUES (branch_one, 2026, 1);
        RAISE EXCEPTION 'Se permitió repetir una secuencia en la misma sucursal y año';
    EXCEPTION WHEN unique_violation THEN
        NULL;
    END;
END $$;
