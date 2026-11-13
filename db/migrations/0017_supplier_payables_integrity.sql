-- Dimensión Tech — integridad de proveedores y cuentas por pagar.
-- Se aplica sobre una base vacía después de 0001..0016.
BEGIN;

ALTER TABLE dimension_tech.proveedores
  ADD CONSTRAINT ck_proveedores_codigo_no_vacio CHECK (length(btrim(codigo_proveedor)) > 0);

CREATE UNIQUE INDEX uq_proveedores_codigo
  ON dimension_tech.proveedores (codigo_proveedor);

ALTER TABLE dimension_tech.proveedor_facturas
  ADD COLUMN idempotencia VARCHAR(128),
  ADD COLUMN payload_hash CHAR(64);

CREATE UNIQUE INDEX uq_proveedor_factura_idempotencia
  ON dimension_tech.proveedor_facturas (idempotencia)
  WHERE idempotencia IS NOT NULL;

ALTER TABLE dimension_tech.proveedor_facturas
  ADD CONSTRAINT ck_proveedor_factura_importes
  CHECK (neto >= 0 AND impuestos >= 0 AND total > 0
         AND total = neto + impuestos
         AND (fecha_vencimiento IS NULL OR fecha_vencimiento >= fecha_emision));

ALTER TABLE dimension_tech.proveedor_facturas
  ADD CONSTRAINT ck_proveedor_factura_identificador
  CHECK ((punto_venta IS NULL OR punto_venta BETWEEN 0 AND 99999)
         AND (numero_comprobante IS NULL OR length(btrim(numero_comprobante)) > 0));

-- Un mismo comprobante fiscal no puede cargarse dos veces al mismo proveedor.
-- Los documentos internos sin número quedan fuera del índice.
CREATE UNIQUE INDEX uq_proveedor_factura_comprobante
  ON dimension_tech.proveedor_facturas
     (proveedor_id, tipo_comprobante, COALESCE(punto_venta, 0), numero_comprobante)
  WHERE numero_comprobante IS NOT NULL;

CREATE INDEX ix_proveedor_facturas_vencimiento
  ON dimension_tech.proveedor_facturas (proveedor_id, fecha_vencimiento, estado_validacion);

CREATE INDEX ix_proveedor_facturas_recepcion
  ON dimension_tech.proveedor_facturas (recepcion_id)
  WHERE recepcion_id IS NOT NULL;

ALTER TABLE dimension_tech.proveedor_pagos
  ADD COLUMN idempotencia VARCHAR(128),
  ADD COLUMN payload_hash CHAR(64);

CREATE UNIQUE INDEX uq_proveedor_pago_idempotencia
  ON dimension_tech.proveedor_pagos (idempotencia)
  WHERE idempotencia IS NOT NULL;

ALTER TABLE dimension_tech.proveedor_pagos
  ADD CONSTRAINT ck_proveedor_pago_importe CHECK (importe > 0);

CREATE INDEX ix_proveedor_pagos_proveedor_estado
  ON dimension_tech.proveedor_pagos (proveedor_id, estado, fecha_programada);

ALTER TABLE dimension_tech.proveedor_pagos_aplicaciones
  ADD CONSTRAINT ck_proveedor_pago_aplicacion_importe CHECK (importe_aplicado > 0);

ALTER TABLE dimension_tech.proveedor_pagos_aplicaciones
  ADD COLUMN idempotencia VARCHAR(128),
  ADD COLUMN payload_hash CHAR(64);

CREATE UNIQUE INDEX uq_proveedor_pago_aplicacion_idempotencia
  ON dimension_tech.proveedor_pagos_aplicaciones (idempotencia)
  WHERE idempotencia IS NOT NULL;

ALTER TABLE dimension_tech.proveedor_pagos_aplicaciones
  ADD COLUMN cuenta_corriente_aplicacion_id UUID;

ALTER TABLE dimension_tech.proveedor_pagos_aplicaciones
  ADD CONSTRAINT fk_proveedor_pago_aplicacion_cc
  FOREIGN KEY (cuenta_corriente_aplicacion_id)
  REFERENCES dimension_tech.pagos_aplicaciones (id)
  ON UPDATE RESTRICT ON DELETE RESTRICT;

CREATE UNIQUE INDEX uq_proveedor_pago_aplicacion_cc
  ON dimension_tech.proveedor_pagos_aplicaciones (cuenta_corriente_aplicacion_id)
  WHERE cuenta_corriente_aplicacion_id IS NOT NULL;

CREATE UNIQUE INDEX uq_proveedor_pago_aplicacion_reversa
  ON dimension_tech.proveedor_pagos_aplicaciones (reversa_de_id)
  WHERE reversa_de_id IS NOT NULL;

CREATE INDEX ix_proveedor_pago_aplicaciones_factura
  ON dimension_tech.proveedor_pagos_aplicaciones (proveedor_factura_id)
  WHERE reversa_de_id IS NULL;

CREATE INDEX ix_proveedor_pago_aplicaciones_pago
  ON dimension_tech.proveedor_pagos_aplicaciones (proveedor_pago_id)
  WHERE reversa_de_id IS NULL;

CREATE INDEX ix_documentos_cc_proveedor_estado
  ON dimension_tech.documentos_cuenta_corriente (proveedor_id, estado, fecha_vencimiento)
  WHERE proveedor_id IS NOT NULL;

COMMIT;
