DO $$
BEGIN
  IF NOT EXISTS (
    SELECT 1 FROM information_schema.columns
     WHERE table_schema='dimension_tech'
       AND table_name='ventas_devoluciones'
       AND column_name='payload_hash'
       AND character_maximum_length=64
  ) THEN RAISE EXCEPTION 'Falta la huella del contenido de devolución'; END IF;
END $$;
