-- DIMENSION TECH — idempotencia y unicidad de operaciones de pago/tesorería
-- PostgreSQL 16. Aplicar después de 0003.
-- No cambia importes ni crea movimientos; establece barreras contra duplicados.

BEGIN;

-- Correlación interna única y deduplicación de transacciones externas.
CREATE UNIQUE INDEX uq_operaciones_pago_referencia_interna
  ON dimension_tech.operaciones_pago (referencia_interna);

CREATE UNIQUE INDEX uq_operaciones_pago_id_externo
  ON dimension_tech.operaciones_pago
    (proveedor, COALESCE(cuenta_proveedor_ref, ''), ambiente, id_externo)
  WHERE id_externo IS NOT NULL;

CREATE UNIQUE INDEX uq_operaciones_pago_idempotencia
  ON dimension_tech.operaciones_pago
    (proveedor, COALESCE(cuenta_proveedor_ref, ''), ambiente, clave_idempotencia)
  WHERE clave_idempotencia IS NOT NULL;

-- Una order Point no debe duplicarse dentro de una integración/ambiente.
CREATE UNIQUE INDEX uq_terminal_operaciones_idempotencia
  ON dimension_tech.terminal_operaciones
    (integracion_terminal_id, ambiente, clave_idempotencia);

CREATE UNIQUE INDEX uq_terminal_operaciones_order_externa
  ON dimension_tech.terminal_operaciones
    (integracion_terminal_id, ambiente, orden_externa_id)
  WHERE orden_externa_id IS NOT NULL;

-- El mismo webhook no se procesa como un evento distinto por reintentos del proveedor.
CREATE UNIQUE INDEX uq_webhook_eventos_deduplicacion
  ON dimension_tech.webhook_eventos
    (proveedor, COALESCE(cuenta_proveedor_ref, ''), tipo_evento, id_evento_externo);

-- Una aplicación y un movimiento originales admiten como máximo una reversa directa.
CREATE UNIQUE INDEX uq_pagos_aplicaciones_reversa
  ON dimension_tech.pagos_aplicaciones (reversa_de_id)
  WHERE reversa_de_id IS NOT NULL;

CREATE UNIQUE INDEX uq_tesoreria_movimientos_reversa
  ON dimension_tech.tesoreria_movimientos (movimiento_reversa_id)
  WHERE movimiento_reversa_id IS NOT NULL;

-- Un cobro ordinario no puede generar dos ingresos brutos principales.
-- Comisiones, retenciones, devoluciones y contracargos son movimientos separados.
CREATE UNIQUE INDEX uq_tesoreria_un_ingreso_bruto_por_operacion
  ON dimension_tech.tesoreria_movimientos (operacion_pago_id)
  WHERE operacion_pago_id IS NOT NULL
    AND tipo_movimiento = 'ingreso_bruto'
    AND sentido = 'ingreso';

CREATE INDEX ix_pagos_aplicaciones_documento_fecha
  ON dimension_tech.pagos_aplicaciones (documento_cuenta_corriente_id, aplicado_en);

CREATE INDEX ix_pagos_aplicaciones_operacion_fecha
  ON dimension_tech.pagos_aplicaciones (operacion_pago_id, aplicado_en);

CREATE INDEX ix_tesoreria_movimientos_cuenta_fecha
  ON dimension_tech.tesoreria_movimientos (cuenta_tesoreria_id, fecha_hora DESC);

CREATE INDEX ix_tesoreria_movimientos_operacion
  ON dimension_tech.tesoreria_movimientos (operacion_pago_id)
  WHERE operacion_pago_id IS NOT NULL;

CREATE INDEX ix_operaciones_pago_estado_fecha
  ON dimension_tech.operaciones_pago (estado, iniciado_en DESC);

CREATE INDEX ix_webhook_eventos_pendientes
  ON dimension_tech.webhook_eventos (recibido_en)
  WHERE procesado_en IS NULL AND estado_procesamiento IN ('recibido','validado','error');

COMMIT;
