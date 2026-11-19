-- Structural regression checks for bank statement reconciliation.
DO $$
DECLARE
    table_count INTEGER;
    fk_count INTEGER;
    check_count INTEGER;
BEGIN
    SELECT count(*) INTO table_count
      FROM information_schema.tables
     WHERE table_schema = 'dimension_tech'
       AND table_name IN ('conciliaciones_bancarias', 'conciliaciones_bancarias_detalles')
       AND table_type = 'BASE TABLE';
    IF table_count <> 2 THEN
        RAISE EXCEPTION 'Expected both bank reconciliation tables, found %', table_count;
    END IF;

    SELECT count(*) INTO fk_count
      FROM pg_constraint c
      JOIN pg_class t ON t.oid = c.conrelid
      JOIN pg_namespace n ON n.oid = t.relnamespace
     WHERE n.nspname = 'dimension_tech'
       AND t.relname IN ('conciliaciones_bancarias', 'conciliaciones_bancarias_detalles')
       AND c.contype = 'f';
    IF fk_count < 5 THEN
        RAISE EXCEPTION 'Expected at least 5 reconciliation foreign keys, found %', fk_count;
    END IF;

    SELECT count(*) INTO check_count
      FROM pg_constraint c
      JOIN pg_class t ON t.oid = c.conrelid
      JOIN pg_namespace n ON n.oid = t.relnamespace
     WHERE n.nspname = 'dimension_tech'
       AND t.relname IN ('conciliaciones_bancarias', 'conciliaciones_bancarias_detalles')
       AND c.contype = 'c';
    IF check_count < 5 THEN
        RAISE EXCEPTION 'Expected at least 5 reconciliation check constraints, found %', check_count;
    END IF;

    IF to_regclass('dimension_tech.uq_conciliacion_bancaria_idempotencia') IS NULL
       OR to_regclass('dimension_tech.uq_conciliacion_detalle_clave_externa') IS NULL
       OR to_regclass('dimension_tech.uq_conciliacion_detalle_movimiento') IS NULL THEN
        RAISE EXCEPTION 'Required reconciliation uniqueness indexes are missing';
    END IF;
END $$;
