-- Reintegros de ventas: conserva el vínculo entre cada devolución y los cobros originales.
-- Permite devolver por los medios originales de una venta con pagos combinados.
-- El saldo a favor se registra como documento credito_cliente en cuenta corriente.
BEGIN;

CREATE TABLE dimension_tech.ventas_devoluciones_pagos (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
    devolucion_id UUID NOT NULL,
    operacion_pago_original_id UUID NOT NULL,
    operacion_pago_reintegro_id UUID NOT NULL,
    importe NUMERIC(18,2) NOT NULL,
    moneda CHAR(3) NOT NULL,
    idempotencia VARCHAR(128) NOT NULL,
    creado_por UUID NOT NULL,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_ventas_devoluciones_pagos_devolucion
        FOREIGN KEY (devolucion_id)
        REFERENCES dimension_tech.ventas_devoluciones(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_ventas_devoluciones_pagos_original
        FOREIGN KEY (operacion_pago_original_id)
        REFERENCES dimension_tech.operaciones_pago(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_ventas_devoluciones_pagos_reintegro
        FOREIGN KEY (operacion_pago_reintegro_id)
        REFERENCES dimension_tech.operaciones_pago(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_ventas_devoluciones_pagos_actor
        FOREIGN KEY (creado_por)
        REFERENCES dimension_tech.usuarios(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT ck_ventas_devoluciones_pagos_importe
        CHECK (importe > 0 AND moneda ~ '^[A-Z]{3}$'),
    CONSTRAINT ck_ventas_devoluciones_pagos_operaciones_distintas
        CHECK (operacion_pago_original_id <> operacion_pago_reintegro_id)
);

CREATE UNIQUE INDEX uq_ventas_devoluciones_pagos_idempotencia
    ON dimension_tech.ventas_devoluciones_pagos(idempotencia);

CREATE UNIQUE INDEX uq_ventas_devoluciones_pagos_reintegro
    ON dimension_tech.ventas_devoluciones_pagos(operacion_pago_reintegro_id);

CREATE INDEX ix_ventas_devoluciones_pagos_devolucion
    ON dimension_tech.ventas_devoluciones_pagos(devolucion_id);

CREATE INDEX ix_ventas_devoluciones_pagos_original
    ON dimension_tech.ventas_devoluciones_pagos(operacion_pago_original_id);

ALTER TABLE dimension_tech.ventas_devoluciones
    ADD CONSTRAINT ck_ventas_devoluciones_tipo_reintegro
    CHECK (tipo_reintegro IN ('MISMO_MEDIO', 'SALDO_FAVOR'));

ALTER TABLE dimension_tech.ventas_devoluciones_detalles
    ADD CONSTRAINT ck_ventas_devoluciones_detalles_cantidad_importe
    CHECK (cantidad > 0 AND importe_reintegrado >= 0);

COMMIT;
