BEGIN;

INSERT INTO dimension_tech.personas
    (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento, estado, creado_en, actualizado_en)
VALUES ('9e7d53af-41b5-46a4-a54a-7cd173b93591', 'Consumidor', 'Final', 'OTRO', 'SISTEMA-CF', 'AR', 'ACTIVO', now(), now())
ON CONFLICT (id) DO NOTHING;

INSERT INTO dimension_tech.clientes
    (id, persona_id, codigo_cliente, origen_alta, categoria, limite_credito, moneda_credito, plazo_credito_dias,
     requiere_aprobacion_credito, estado, creado_en, actualizado_en)
VALUES ('55944170-816c-4b52-9616-935c5baf784d', '9e7d53af-41b5-46a4-a54a-7cd173b93591', 'SISTEMA-CF',
        'MOSTRADOR', 'PARTICULAR', 0, 'ARS', 0, true, 'ACTIVO', now(), now())
ON CONFLICT (id) DO NOTHING;

CREATE INDEX IF NOT EXISTS ix_ventas_sucursal_fecha_confirmacion
    ON dimension_tech.ventas (sucursal_id, confirmado_en DESC, id) WHERE confirmado_en IS NOT NULL;

COMMIT;
