DO $$
DECLARE
    deferred_links integer;
BEGIN
    SELECT count(*)
      INTO deferred_links
      FROM pg_constraint
     WHERE conrelid = 'dimension_tech.transferencias_tesoreria'::regclass
       AND conname IN (
           'fk_transferencias_tesorer_movimiento_salida_id_422',
           'fk_transferencias_tesorer_movimiento_entrada_id_423'
       )
       AND contype = 'f'
       AND condeferrable = true
       AND condeferred = true;

    IF deferred_links <> 2 THEN
        RAISE EXCEPTION 'Las dos referencias cíclicas de transferencia deben ser DEFERRABLE INITIALLY DEFERRED';
    END IF;
END $$;
