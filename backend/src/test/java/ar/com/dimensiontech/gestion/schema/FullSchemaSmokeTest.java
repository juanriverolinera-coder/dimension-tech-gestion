package ar.com.dimensiontech.gestion.schema;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Smoke test against a second database populated with the real ordered migrations.
 * Business-service tests use an isolated schema; this test checks compatibility
 * with the complete PostgreSQL schema without allowing test fixtures to drop it.
 */
class FullSchemaSmokeTest {

    @Test
    void completePostgresMigrationsExposeBackendTablesAndIntegrityControls() throws Exception {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        String user = System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres");

        try (Connection connection = DriverManager.getConnection(url, user, password)) {
            for (String table : List.of(
                    "usuarios", "empleados", "ordenes", "clientes", "equipos",
                    "inventario_existencias", "inventario_reservas", "inventario_movimientos",
                    "presupuestos", "presupuesto_versiones", "ordenes_compra",
                    "compras_recepciones", "cajas", "caja_sesiones", "tesoreria_movimientos",
                    "ventas", "ventas_detalles", "ventas_devoluciones", "ventas_devoluciones_detalles",
                    "ventas_devoluciones_pagos", "ventas_devoluciones_origenes",
                    "ventas_cambios", "ventas_cambios_detalles",
                    "documentos_compensaciones", "documentos_compensaciones_reversas",
                    "operaciones_pago", "documentos_cuenta_corriente",
                    "proveedores", "proveedor_contactos", "proveedor_facturas",
                    "proveedor_pagos", "proveedor_pagos_aplicaciones", "tesoreria_cuentas",
                    "conciliaciones_bancarias", "conciliaciones_bancarias_detalles", "secuencias_fiscales",
                    "arca_recuperaciones")) {
                assertTrue(tableExists(connection, table), "Falta tabla dimension_tech." + table);
            }

            for (String[] column : List.of(
                    new String[]{"usuarios", "debe_cambiar_credencial"},
                    new String[]{"usuarios", "credencial_temporal_hasta"},
                    new String[]{"inventario_reservas", "idempotencia"},
                    new String[]{"inventario_movimientos", "reserva_id"},
                    new String[]{"compras_recepciones", "idempotencia"},
                    new String[]{"compras_recepciones", "payload_hash"},
                    new String[]{"tesoreria_movimientos", "idempotencia"},
                    new String[]{"ventas", "idempotencia"},
                    new String[]{"ventas", "payload_hash"},
                    new String[]{"ventas_cambios", "payload_hash"},
                    new String[]{"documentos_compensaciones", "idempotencia"},
                    new String[]{"caja_movimientos", "medio_pago_id"},
                    new String[]{"proveedor_facturas", "estado_validacion"},
                    new String[]{"proveedor_facturas", "fecha_vencimiento"},
                    new String[]{"proveedor_pagos", "operacion_pago_id"},
                    new String[]{"proveedor_pagos_aplicaciones", "importe_aplicado"},
                    new String[]{"proveedor_pagos_aplicaciones", "idempotencia"},
                    new String[]{"proveedor_pagos_aplicaciones", "payload_hash"},
                    new String[]{"proveedor_pagos_aplicaciones", "cuenta_corriente_aplicacion_id"},
                    new String[]{"proveedor_facturas", "idempotencia"},
                    new String[]{"proveedor_facturas", "payload_hash"},
                    new String[]{"proveedor_pagos", "idempotencia"},
                    new String[]{"proveedor_pagos", "payload_hash"},
                    new String[]{"conciliaciones_bancarias", "idempotencia"},
                    new String[]{"conciliaciones_bancarias", "saldo_final_libro"},
                    new String[]{"conciliaciones_bancarias_detalles", "movimiento_tesoreria_id"},
                    new String[]{"conciliaciones_bancarias_detalles", "clave_externa"},
                    new String[]{"comprobantes_fiscales", "clave_idempotencia"},
                    new String[]{"comprobantes_fiscales", "hash_solicitud"},
                    new String[]{"comprobantes_fiscales", "ultimo_estado_arca"},
                    new String[]{"solicitudes_fiscales", "clave_idempotencia"},
                    new String[]{"solicitudes_fiscales", "hash_solicitud"},
                    new String[]{"solicitudes_fiscales", "correlacion_id"},
                    new String[]{"arca_recuperaciones", "lease_token"},
                    new String[]{"arca_recuperaciones", "lease_hasta"},
                    new String[]{"arca_recuperaciones", "intentos"},
                    new String[]{"arca_recuperaciones", "proximo_intento_en"})) {
                assertTrue(columnExists(connection, column[0], column[1]),
                        "Falta columna dimension_tech." + column[0] + "." + column[1]);
            }

            for (String constraint : List.of(
                    "fk_proveedor_facturas_proveedor_id_172",
                    "fk_proveedor_facturas_orden_compra_id_173",
                    "fk_proveedor_facturas_recepcion_id_174",
                    "fk_proveedor_pagos_proveedor_id_177",
                    "fk_proveedor_pagos_operacion_pago_id_178",
                    "fk_proveedor_pagos_aplica_proveedor_pago_id_181",
                    "fk_proveedor_pagos_aplica_proveedor_factura_id_182",
                    "ck_proveedores_codigo_no_vacio",
                    "ck_proveedor_factura_importes",
                    "ck_proveedor_factura_identificador",
                    "ck_proveedor_pago_importe",
                    "ck_proveedor_pago_aplicacion_importe",
                    "fk_proveedor_pago_aplicacion_cc",
                    "conciliaciones_bancarias_cuenta_tesoreria_id_fkey",
                    "conciliaciones_bancarias_detalles_conciliacion_id_fkey",
                    "conciliaciones_bancarias_detalles_movimiento_tesoreria_id_fkey",
                    "fk_caja_movimientos_medio_pago",
                    "fk_inventario_movimientos_reserva_id",
                    "ck_movimiento_inventario_tipo_sentido_origen",
                    "ck_reserva_inventario_estado",
                    "ck_reserva_inventario_liberacion",
                    "ck_inventario_devoluciones_tipo_origen",
                    "ck_ventas_devoluciones_tipo_reintegro",
                    "ck_ventas_devoluciones_detalles_cantidad_importe",
                    "ck_documentos_compensaciones_importe",
                    "ck_ventas_cambios_balance",
                    "ck_ventas_cambios_detalles_tipo",
                    "ck_arca_recuperacion_lease_pair",
                    "ck_solicitudes_compra_detalles_cantidades",
                    "ck_ordenes_compra_importes_no_negativos",
                    "ck_ordenes_compra_detalles_importes_cantidades",
                    "ck_compras_recepciones_detalles_cantidades_costos",
                    "ck_proveedor_facturas_importes_no_negativos",
                    "ck_ventas_importes_no_negativos",
                    "ck_ventas_detalles_importes_cantidades",
                    "ck_promociones_valor_usos_moneda",
                    "ck_ventas_devoluciones_detalles_cantidad_importe",
                    "ck_caja_sesiones_fondo_inicial_no_negativo",
                    "ck_caja_cierres_diferencia_requiere_motivo",
                    "ck_gastos_importe_positivo",
                    "ck_tipos_cambio_tasa_override",
                    "ck_puntos_venta_fiscales_numero_positivo",
                    "ck_comprobantes_fiscales_importes_tipo_cambio",
                    "ck_comprobantes_fiscales_detalles_cantidad_importes",
                    "ck_solicitudes_fiscales_numero_intento_positivo",
                    "ck_archivos_tamano_no_negativo",
                    "ck_copias_seguridad_tamano_no_negativo",
                    "ck_pruebas_restauracion_tiempos_no_negativos",
                    "ck_ventas_descuentos_importe_motivo")) {
                assertTrue(constraintExists(connection, constraint),
                        "Falta constraint " + constraint);
            }

            for (String index : List.of(
                    "uq_inventario_movimientos_idempotencia",
                    "uq_inventario_reservas_idempotencia",
                    "uq_compras_recepciones_idempotencia",
                    "uq_tesoreria_movimientos_idempotencia",
                    "uq_ventas_idempotencia",
                    "uq_proveedores_codigo",
                    "uq_proveedor_factura_idempotencia",
                    "uq_proveedor_pago_idempotencia",
                    "uq_proveedor_factura_comprobante",
                    "uq_proveedor_pago_aplicacion_idempotencia",
                    "uq_proveedor_pago_aplicacion_cc",
                    "uq_proveedor_pago_aplicacion_reversa",
                    "uq_conciliacion_bancaria_idempotencia",
                    "uq_conciliacion_detalle_clave_externa",
                    "uq_conciliacion_detalle_movimiento",
                    "ix_caja_movimientos_sesion_medio",
                    "uq_caja_cierres_detalle_medio",
                    "uq_ventas_devoluciones_pagos_idempotencia",
                    "uq_ventas_devoluciones_pagos_reintegro",
                    "uq_ventas_devoluciones_origenes_idempotencia",
                    "uq_documentos_compensaciones_idempotencia",
                    "uq_documentos_compensaciones_reversas_idempotencia",
                    "uq_ventas_cambios_idempotencia",
                    "uq_comprobante_fiscal_idempotencia",
                    "uq_comprobante_fiscal_numero",
                    "uq_secuencia_fiscal_contexto",
                    "uq_solicitud_fiscal_intento",
                    "ix_arca_recuperaciones_pendientes")) {
                assertTrue(indexExists(connection, index), "Falta índice " + index);
            }
        }
    }

    private boolean tableExists(Connection connection, String table) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT EXISTS (
                    SELECT 1 FROM information_schema.tables
                     WHERE table_schema = 'dimension_tech' AND table_name = ?
                )
                """)) {
            statement.setString(1, table);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getBoolean(1);
            }
        }
    }

    private boolean columnExists(Connection connection, String table, String column) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT EXISTS (
                    SELECT 1 FROM information_schema.columns
                     WHERE table_schema = 'dimension_tech' AND table_name = ? AND column_name = ?
                )
                """)) {
            statement.setString(1, table);
            statement.setString(2, column);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getBoolean(1);
            }
        }
    }

    private boolean constraintExists(Connection connection, String constraint) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT EXISTS (
                    SELECT 1 FROM pg_constraint c
                    JOIN pg_namespace n ON n.oid = c.connamespace
                     WHERE n.nspname = 'dimension_tech' AND c.conname = ?
                )
                """)) {
            statement.setString(1, constraint);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getBoolean(1);
            }
        }
    }

    private boolean indexExists(Connection connection, String index) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT EXISTS (
                    SELECT 1 FROM pg_indexes
                     WHERE schemaname = 'dimension_tech' AND indexname = ?
                )
                """)) {
            statement.setString(1, index);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getBoolean(1);
            }
        }
    }
}
