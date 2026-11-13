-- Verifica idempotencia de reservas y tolerancia a claves NULL.
DO $$
DECLARE
    definition TEXT;
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
         WHERE table_schema = 'dimension_tech'
           AND table_name = 'inventario_reservas'
           AND column_name = 'idempotencia'
    ) THEN
        RAISE EXCEPTION 'Falta inventario_reservas.idempotencia';
    END IF;

    SELECT pg_get_indexdef('dimension_tech.uq_inventario_reservas_idempotencia'::regclass)
      INTO definition;
    IF definition NOT ILIKE '%WHERE (idempotencia IS NOT NULL)%' THEN
        RAISE EXCEPTION 'Índice de idempotencia de reservas incorrecto: %', definition;
    END IF;
END $$;

CREATE TEMP TABLE reservation_idempotency_test (
    id UUID PRIMARY KEY,
    idempotencia VARCHAR(128)
);
CREATE UNIQUE INDEX reservation_idempotency_test_uq
    ON reservation_idempotency_test(idempotencia)
    WHERE idempotencia IS NOT NULL;

INSERT INTO reservation_idempotency_test VALUES (gen_random_uuid(), 'reserve-1');
INSERT INTO reservation_idempotency_test VALUES (gen_random_uuid(), NULL);
INSERT INTO reservation_idempotency_test VALUES (gen_random_uuid(), NULL);

DO $$
BEGIN
    BEGIN
        INSERT INTO reservation_idempotency_test VALUES (gen_random_uuid(), 'reserve-1');
        RAISE EXCEPTION 'Se permitió duplicar una clave de reserva';
    EXCEPTION WHEN unique_violation THEN
        NULL;
    END;
END $$;
