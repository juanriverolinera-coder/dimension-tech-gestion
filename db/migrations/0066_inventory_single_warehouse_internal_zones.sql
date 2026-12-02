-- Dimensión Tech — un depósito físico por sucursal con zonas internas.
-- La cuarentena deja de ser un depósito independiente: es una ubicación interna
-- del depósito de la sucursal. Los movimientos históricos no se modifican.
BEGIN;

ALTER TABLE dimension_tech.inventario_ubicaciones
    ADD COLUMN zona VARCHAR(20) NOT NULL DEFAULT 'ALMACENAMIENTO';

ALTER TABLE dimension_tech.inventario_ubicaciones
    ADD CONSTRAINT ck_inventario_ubicacion_zona
    CHECK (zona IN ('ALMACENAMIENTO', 'CUARENTENA'));

DROP INDEX IF EXISTS dimension_tech.uq_inventario_ubicacion_producto_deposito_activo;

CREATE UNIQUE INDEX uq_inventario_ubicacion_producto_deposito_zona_activo
    ON dimension_tech.inventario_ubicaciones (deposito_id, producto_id, zona)
    WHERE estado = 'ACTIVA';

CREATE TABLE dimension_tech.inventario_ubicacion_existencias (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    ubicacion_id UUID NOT NULL REFERENCES dimension_tech.inventario_ubicaciones(id) ON DELETE RESTRICT,
    cantidad_fisica NUMERIC(18,4) NOT NULL DEFAULT 0,
    cantidad_reservada NUMERIC(18,4) NOT NULL DEFAULT 0,
    cantidad_bloqueada NUMERIC(18,4) NOT NULL DEFAULT 0,
    cantidad_disponible NUMERIC(18,4) NOT NULL DEFAULT 0,
    actualizado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_inventario_ubicacion_existencia UNIQUE (ubicacion_id),
    CONSTRAINT ck_inventario_ubicacion_existencia_saldos CHECK (
        cantidad_fisica >= 0 AND cantidad_reservada >= 0
        AND cantidad_bloqueada >= 0 AND cantidad_disponible >= 0
        AND cantidad_reservada + cantidad_bloqueada <= cantidad_fisica
        AND cantidad_disponible = cantidad_fisica - cantidad_reservada - cantidad_bloqueada
    )
);

-- La cuarentena es siempre stock bloqueado: la base de datos impide que
-- una unidad defectuosa vuelva a quedar disponible o pueda reservarse.
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_saldo_ubicacion_cuarentena()
RETURNS trigger
LANGUAGE plpgsql
AS $function$
DECLARE
    v_zona VARCHAR(20);
BEGIN
    SELECT zona INTO v_zona
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = NEW.ubicacion_id;

    IF v_zona = 'CUARENTENA'
       AND (NEW.cantidad_reservada <> 0
            OR NEW.cantidad_bloqueada <> NEW.cantidad_fisica
            OR NEW.cantidad_disponible <> 0) THEN
        RAISE EXCEPTION 'El stock de cuarentena debe permanecer totalmente bloqueado y no disponible'
            USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$function$;

CREATE TRIGGER trg_inventario_ubicacion_cuarentena_bloqueada
BEFORE INSERT OR UPDATE OF cantidad_fisica, cantidad_reservada,
                           cantidad_bloqueada, cantidad_disponible
ON dimension_tech.inventario_ubicacion_existencias
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_saldo_ubicacion_cuarentena();

ALTER TABLE dimension_tech.inventario_devoluciones
    ADD COLUMN deposito_cuarentena_legacy_id UUID REFERENCES dimension_tech.depositos(id) ON DELETE RESTRICT,
    ADD COLUMN ubicacion_cuarentena_id UUID REFERENCES dimension_tech.inventario_ubicaciones(id) ON DELETE RESTRICT;

-- Las ubicaciones QR que ya existían representan el almacenamiento utilizable.
INSERT INTO dimension_tech.inventario_ubicacion_existencias
    (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
     cantidad_disponible, actualizado_en)
SELECT l.id, COALESCE(s.cantidad_fisica, 0), COALESCE(s.cantidad_reservada, 0),
       COALESCE(s.cantidad_bloqueada, 0), COALESCE(s.cantidad_disponible, 0), now()
  FROM dimension_tech.inventario_ubicaciones l
  LEFT JOIN dimension_tech.inventario_existencias s
    ON s.producto_id = l.producto_id AND s.deposito_id = l.deposito_id
 WHERE l.estado = 'ACTIVA' AND l.zona = 'ALMACENAMIENTO'
ON CONFLICT (ubicacion_id) DO NOTHING;

-- Las reservas activas previas deben quedar asociadas al compartimiento de
-- almacenamiento del mismo SKU para que consumo y liberación actualicen ambos saldos.
UPDATE dimension_tech.inventario_reservas r
   SET ubicacion_id = l.id
  FROM dimension_tech.inventario_ubicaciones l
 WHERE r.ubicacion_id IS NULL
   AND r.estado = 'activa'
   AND l.producto_id = r.producto_id
   AND l.deposito_id = r.deposito_id
   AND l.estado = 'ACTIVA'
   AND l.zona = 'ALMACENAMIENTO';

DO $mig$
BEGIN
    IF EXISTS (
        SELECT 1 FROM dimension_tech.inventario_reservas
         WHERE estado = 'activa' AND ubicacion_id IS NULL
    ) THEN
        RAISE EXCEPTION 'Hay reservas activas sin compartimiento de almacenamiento asignable; se requiere conciliación antes de migrar';
    END IF;
END $mig$;

-- Consolida los saldos de los antiguos depósitos CUARENTENA dentro del único
-- depósito activo de cada sucursal. Si la sucursal tiene una configuración
-- ambigua, la migración falla en lugar de elegir un depósito arbitrariamente.
DO $$
DECLARE
    q RECORD;
    main_depot UUID;
    main_count INTEGER;
    location_id UUID;
    actor_id UUID;
    active_return_quantity NUMERIC(18,4);
    existing_stock RECORD;
BEGIN
    IF EXISTS (
        SELECT 1
          FROM dimension_tech.inventario_devoluciones r
          JOIN dimension_tech.depositos qd ON qd.id = r.deposito_cuarentena_id
          LEFT JOIN dimension_tech.inventario_existencias s
            ON s.producto_id = r.producto_id AND s.deposito_id = r.deposito_cuarentena_id
         WHERE upper(qd.tipo) = 'CUARENTENA'
           AND r.estado IN ('cuarentena', 'evaluacion')
         GROUP BY r.deposito_cuarentena_id, r.producto_id, s.cantidad_fisica
        HAVING sum(r.cantidad) > COALESCE(s.cantidad_fisica, 0)
    ) THEN
        RAISE EXCEPTION 'Hay devoluciones activas en cuarentena que superan el saldo físico legacy; se requiere conciliación antes de migrar';
    END IF;

    FOR q IN
        SELECT d.id AS quarantine_depot_id, d.sucursal_id, s.producto_id,
               s.cantidad_fisica, s.cantidad_reservada, s.cantidad_bloqueada
          FROM dimension_tech.depositos d
          JOIN dimension_tech.inventario_existencias s ON s.deposito_id = d.id
         WHERE upper(d.tipo) = 'CUARENTENA'
           AND (s.cantidad_fisica <> 0 OR s.cantidad_reservada <> 0 OR s.cantidad_bloqueada <> 0)
         ORDER BY d.sucursal_id, s.producto_id
    LOOP
        IF q.cantidad_reservada <> 0 THEN
            RAISE EXCEPTION 'El depósito de cuarentena % contiene reservas activas para producto %; se requiere conciliación antes de migrar',
                q.quarantine_depot_id, q.producto_id;
        END IF;
        IF q.cantidad_bloqueada <> q.cantidad_fisica THEN
            RAISE EXCEPTION 'El saldo de cuarentena del producto % en depósito % no está bloqueado en su totalidad; se requiere conciliación antes de migrar',
                q.producto_id, q.quarantine_depot_id;
        END IF;

        SELECT COALESCE(sum(cantidad), 0)
          INTO active_return_quantity
          FROM dimension_tech.inventario_devoluciones
         WHERE producto_id = q.producto_id
           AND deposito_cuarentena_id = q.quarantine_depot_id
           AND tipo_devolucion IN ('cliente', 'proveedor')
           AND estado IN ('cuarentena', 'evaluacion');
        IF active_return_quantity <> q.cantidad_fisica THEN
            RAISE EXCEPTION 'El saldo físico de cuarentena del producto % no coincide con las devoluciones activas; se requiere conciliación antes de migrar',
                q.producto_id;
        END IF;

        SELECT count(*)
          INTO main_count
          FROM dimension_tech.depositos
         WHERE sucursal_id = q.sucursal_id
           AND activo = true
           AND upper(tipo) <> 'CUARENTENA';
        SELECT id
          INTO main_depot
          FROM dimension_tech.depositos
         WHERE sucursal_id = q.sucursal_id
           AND activo = true
           AND upper(tipo) <> 'CUARENTENA'
         ORDER BY id
         LIMIT 1;

        IF main_count <> 1 THEN
            RAISE EXCEPTION 'La sucursal % debe tener exactamente un depósito activo no-CUARENTENA; encontrados: %',
                q.sucursal_id, main_count;
        END IF;

        SELECT creado_por
          INTO actor_id
          FROM dimension_tech.inventario_devoluciones
         WHERE producto_id = q.producto_id
           AND deposito_cuarentena_id = q.quarantine_depot_id
           AND tipo_devolucion IN ('cliente', 'proveedor')
         ORDER BY creado_en, id
         LIMIT 1;

        IF actor_id IS NULL THEN
            SELECT creada_por
              INTO actor_id
              FROM dimension_tech.inventario_ubicaciones
             WHERE deposito_id = main_depot AND estado = 'ACTIVA'
             ORDER BY creada_en, id
             LIMIT 1;
        END IF;

        IF actor_id IS NULL THEN
            RAISE EXCEPTION 'No se encontró usuario de auditoría para crear ubicación de cuarentena del producto % en sucursal %',
                q.producto_id, q.sucursal_id;
        END IF;

        SELECT id INTO location_id
          FROM dimension_tech.inventario_ubicaciones
         WHERE deposito_id = main_depot AND producto_id = q.producto_id
           AND zona = 'CUARENTENA' AND estado = 'ACTIVA'
         FOR UPDATE;

        IF location_id IS NULL THEN
            location_id := gen_random_uuid();
            INSERT INTO dimension_tech.inventario_ubicaciones
                (id, deposito_id, codigo, nombre, producto_id, qr_token, estado,
                 creada_por, creada_en, actualizada_en, zona)
            VALUES
                (location_id, main_depot,
                 'Q-' || left(replace(q.producto_id::text, '-', ''), 20),
                 'Cuarentena · ' || q.producto_id::text,
                 q.producto_id, gen_random_uuid(), 'ACTIVA',
                 actor_id, now(), now(), 'CUARENTENA');
            INSERT INTO dimension_tech.inventario_ubicaciones_historial
                (ubicacion_id, producto_anterior_id, producto_nuevo_id, actor_usuario_id, motivo, ocurrido_en)
            VALUES (location_id, NULL, q.producto_id, actor_id,
                    'Consolidación de cuarentena al depósito único de sucursal', now());
        END IF;

        INSERT INTO dimension_tech.inventario_ubicacion_existencias
            (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
             cantidad_disponible, actualizado_en)
        VALUES
            (location_id, q.cantidad_fisica, 0, q.cantidad_fisica, 0, now())
        ON CONFLICT (ubicacion_id) DO UPDATE
            SET cantidad_fisica = dimension_tech.inventario_ubicacion_existencias.cantidad_fisica
                                  + EXCLUDED.cantidad_fisica,
                cantidad_bloqueada = dimension_tech.inventario_ubicacion_existencias.cantidad_bloqueada
                                     + EXCLUDED.cantidad_bloqueada,
                cantidad_disponible = 0,
                actualizado_en = now(),
                version = dimension_tech.inventario_ubicacion_existencias.version + 1;

        INSERT INTO dimension_tech.inventario_existencias
            (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
             cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
        VALUES
            (gen_random_uuid(), q.producto_id, main_depot, q.cantidad_fisica, 0,
             q.cantidad_fisica, 0, now(), 0)
        ON CONFLICT (producto_id, deposito_id) DO UPDATE
            SET cantidad_fisica = dimension_tech.inventario_existencias.cantidad_fisica
                                  + EXCLUDED.cantidad_fisica,
                cantidad_bloqueada = dimension_tech.inventario_existencias.cantidad_bloqueada
                                     + EXCLUDED.cantidad_bloqueada,
                cantidad_disponible = dimension_tech.inventario_existencias.cantidad_disponible,
                actualizado_en = now(),
                version = dimension_tech.inventario_existencias.version + 1;

        UPDATE dimension_tech.inventario_devoluciones
           SET deposito_cuarentena_legacy_id = deposito_cuarentena_id,
               deposito_cuarentena_id = main_depot,
               ubicacion_cuarentena_id = location_id
         WHERE producto_id = q.producto_id
           AND deposito_cuarentena_id = q.quarantine_depot_id
           AND tipo_devolucion IN ('cliente', 'proveedor')
           AND estado IN ('cuarentena', 'evaluacion');

        UPDATE dimension_tech.inventario_existencias
           SET cantidad_fisica = 0, cantidad_reservada = 0, cantidad_bloqueada = 0,
               cantidad_disponible = 0, actualizado_en = now(), version = version + 1
         WHERE producto_id = q.producto_id AND deposito_id = q.quarantine_depot_id;
    END LOOP;
END $$;

-- Los depósitos históricos se conservan para las FK y movimientos antiguos,
-- pero dejan de ofrecerse como depósitos operativos.
UPDATE dimension_tech.depositos
   SET activo = false
 WHERE upper(tipo) = 'CUARENTENA';

CREATE INDEX ix_inventario_ubicacion_existencias_ubicacion
    ON dimension_tech.inventario_ubicacion_existencias (ubicacion_id);

-- A partir de esta migración, cada sucursal tiene como máximo un depósito operativo.
DO $mig$
BEGIN
    IF EXISTS (
        SELECT 1
          FROM dimension_tech.depositos
         WHERE activo = true AND upper(tipo) <> 'CUARENTENA'
         GROUP BY sucursal_id
        HAVING count(*) > 1
    ) THEN
        RAISE EXCEPTION 'Hay sucursales con más de un depósito operativo activo; se requiere conciliación antes de cerrar el depósito único';
    END IF;
END $mig$;

CREATE UNIQUE INDEX uq_depositos_operativo_unico_por_sucursal
    ON dimension_tech.depositos (sucursal_id)
    WHERE activo = true AND upper(tipo) <> 'CUARENTENA';

-- Impide que los saldos asignados a compartimientos superen el saldo global
-- del mismo SKU y depósito. Se difiere al COMMIT para permitir movimientos
-- transaccionales que actualizan resumen y ubicaciones en la misma operación.
CREATE OR REPLACE FUNCTION dimension_tech.fn_validar_saldos_ubicacion_inventario()
RETURNS trigger
LANGUAGE plpgsql
AS $func$
DECLARE
    v_location_id UUID;
    v_product_id UUID;
    v_warehouse_id UUID;
    v_location_physical NUMERIC(18,4);
    v_location_reserved NUMERIC(18,4);
    v_location_blocked NUMERIC(18,4);
    v_location_available NUMERIC(18,4);
    v_global_physical NUMERIC(18,4);
    v_global_reserved NUMERIC(18,4);
    v_global_blocked NUMERIC(18,4);
    v_global_available NUMERIC(18,4);
BEGIN
    v_location_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.ubicacion_id ELSE NEW.ubicacion_id END;

    SELECT producto_id, deposito_id
      INTO v_product_id, v_warehouse_id
      FROM dimension_tech.inventario_ubicaciones
     WHERE id = v_location_id;

    IF NOT FOUND THEN
        RETURN NULL;
    END IF;

    SELECT COALESCE(sum(cantidad_fisica), 0),
           COALESCE(sum(cantidad_reservada), 0),
           COALESCE(sum(cantidad_bloqueada), 0),
           COALESCE(sum(cantidad_disponible), 0)
      INTO v_location_physical, v_location_reserved,
           v_location_blocked, v_location_available
      FROM dimension_tech.inventario_ubicacion_existencias le
      JOIN dimension_tech.inventario_ubicaciones l ON l.id = le.ubicacion_id
     WHERE l.producto_id = v_product_id AND l.deposito_id = v_warehouse_id
       AND l.estado = 'ACTIVA';

    SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada, cantidad_disponible
      INTO v_global_physical, v_global_reserved, v_global_blocked, v_global_available
      FROM dimension_tech.inventario_existencias
     WHERE producto_id = v_product_id AND deposito_id = v_warehouse_id;

    IF NOT FOUND THEN
        IF v_location_physical > 0 OR v_location_reserved > 0
           OR v_location_blocked > 0 OR v_location_available > 0 THEN
            RAISE EXCEPTION 'Hay saldo en ubicaciones sin saldo global para producto % y depósito %',
                v_product_id, v_warehouse_id;
        END IF;
        RETURN NULL;
    END IF;

    IF v_location_physical > v_global_physical
       OR v_location_reserved > v_global_reserved
       OR v_location_blocked > v_global_blocked
       OR v_location_available > v_global_available THEN
        RAISE EXCEPTION 'Los saldos por compartimiento superan el saldo global del producto % en depósito %',
            v_product_id, v_warehouse_id;
    END IF;
    RETURN NULL;
END;
$func$;

CREATE CONSTRAINT TRIGGER ct_inventario_ubicacion_saldos_conciliados
AFTER INSERT OR UPDATE OR DELETE ON dimension_tech.inventario_ubicacion_existencias
DEFERRABLE INITIALLY DEFERRED
FOR EACH ROW
EXECUTE FUNCTION dimension_tech.fn_validar_saldos_ubicacion_inventario();

COMMIT;
