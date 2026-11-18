BEGIN;

DO $$
DECLARE
    event_uuid UUID;
    claimed_uuid UUID;
    attempts_count INTEGER;
BEGIN
    INSERT INTO dimension_tech.webhook_eventos
        (proveedor, cuenta_proveedor_ref, id_evento_externo, tipo_evento,
         recurso_externo_id, firma_valida, recibido_en, estado_procesamiento, intentos)
    VALUES ('MERCADO_PAGO', 'ci-worker-account', 'ci-' || gen_random_uuid()::text,
            'payment.created', 'ci-order-123', TRUE, now(), 'recibido', 0)
    RETURNING id INTO event_uuid;

    WITH candidatos AS (
        SELECT id
          FROM dimension_tech.webhook_eventos
         WHERE id = event_uuid
           AND firma_valida = TRUE
           AND procesado_en IS NULL
           AND estado_procesamiento IN ('recibido', 'reintento')
           AND (proximo_intento_en IS NULL OR proximo_intento_en <= now())
           AND (bloqueado_hasta IS NULL OR bloqueado_hasta <= now())
         ORDER BY recibido_en
         LIMIT 1
         FOR UPDATE SKIP LOCKED
    )
    UPDATE dimension_tech.webhook_eventos evento
       SET estado_procesamiento = 'procesando',
           intentos = evento.intentos + 1,
           ultimo_intento_en = now(),
           bloqueado_hasta = now() + (120 * interval '1 second'),
           worker_id = 'ci-worker-a',
           actualizado_en = now()
      FROM candidatos
     WHERE evento.id = candidatos.id
    RETURNING evento.id, evento.intentos INTO claimed_uuid, attempts_count;

    IF claimed_uuid IS DISTINCT FROM event_uuid OR attempts_count <> 1 THEN
        RAISE EXCEPTION 'El worker no pudo reclamar el evento inicial';
    END IF;

    -- Simula una caída del proceso: vence el lease mientras el evento sigue procesando.
    UPDATE dimension_tech.webhook_eventos
       SET bloqueado_hasta = now() - interval '1 second'
     WHERE id = event_uuid;

    WITH candidatos AS (
        SELECT id
          FROM dimension_tech.webhook_eventos
         WHERE id = event_uuid
           AND firma_valida = TRUE
           AND procesado_en IS NULL
           AND (
               estado_procesamiento IN ('recibido', 'reintento')
               OR (estado_procesamiento = 'procesando'
                   AND bloqueado_hasta IS NOT NULL
                   AND bloqueado_hasta <= now())
           )
           AND (proximo_intento_en IS NULL OR proximo_intento_en <= now())
           AND (bloqueado_hasta IS NULL OR bloqueado_hasta <= now())
         ORDER BY COALESCE(proximo_intento_en, recibido_en), recibido_en
         LIMIT 1
         FOR UPDATE SKIP LOCKED
    )
    UPDATE dimension_tech.webhook_eventos evento
       SET estado_procesamiento = 'procesando',
           intentos = evento.intentos + 1,
           ultimo_intento_en = now(),
           bloqueado_hasta = now() + (120 * interval '1 second'),
           worker_id = 'ci-worker-b',
           actualizado_en = now()
      FROM candidatos
     WHERE evento.id = candidatos.id
    RETURNING evento.id, evento.intentos INTO claimed_uuid, attempts_count;

    IF claimed_uuid IS DISTINCT FROM event_uuid OR attempts_count <> 2 THEN
        RAISE EXCEPTION 'No se recuperó el evento con lease vencido';
    END IF;

    UPDATE dimension_tech.webhook_eventos
       SET estado_procesamiento = 'procesado',
           procesado_en = now(),
           bloqueado_hasta = NULL,
           worker_id = NULL,
           actualizado_en = now()
     WHERE id = event_uuid AND worker_id = 'ci-worker-b';

    IF NOT EXISTS (
        SELECT 1 FROM dimension_tech.webhook_eventos
         WHERE id = event_uuid
           AND estado_procesamiento = 'procesado'
           AND procesado_en IS NOT NULL
           AND intentos = 2
    ) THEN
        RAISE EXCEPTION 'No se pudo finalizar el evento recuperado';
    END IF;
END $$;

ROLLBACK;
