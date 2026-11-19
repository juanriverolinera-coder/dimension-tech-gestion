package ar.com.dimensiontech.gestion.inventory;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.cash.CashService;
import ar.com.dimensiontech.gestion.sales.SalesService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import java.util.List;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Runs the real InventoryService against the database populated by all ordered
 * PostgreSQL migrations. Fixtures are synthetic and the entire scenario rolls back.
 */
class InventoryServiceFullSchemaIntegrationTest {

    @Test
    void reservationPartialConsumptionReleaseAndIdempotencyMatchMigratedSchema() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        String user = System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres");

        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        AuthService auth = new AuthService(jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        InventoryService inventory = new InventoryService(jdbc, auth);
        CashService cash = new CashService(jdbc, auth);
        SalesService sales = new SalesService(jdbc, auth);

        transaction.executeWithoutResult(status -> {
            Fixture f = seed(jdbc);
            AuthService.SessionUser actor = new AuthService.SessionUser(
                    UUID.randomUUID(), f.userId(), "inventory-ci@example.invalid", false);

            InventoryService.ReserveCommand reserveCommand = new InventoryService.ReserveCommand(
                    f.productId(), f.warehouseId(), f.orderId(), new BigDecimal("3.0000"),
                    null, "full-schema-reserve-" + f.tag());
            InventoryService.Reservation reservation = inventory.reserve(actor, reserveCommand);
            InventoryService.Reservation replay = inventory.reserve(actor, reserveCommand);
            assertEquals(reservation.id(), replay.id());
            assertEquals("activa", reservation.state());

            InventoryService.Stock reserved = inventory.getStock(actor, f.productId(), f.warehouseId());
            assertEquals(new BigDecimal("5.0000"), reserved.physical());
            assertEquals(new BigDecimal("3.0000"), reserved.reserved());
            assertEquals(new BigDecimal("2.0000"), reserved.available());

            InventoryService.Movement partial = inventory.consumeReservation(
                    actor, reservation.id(), new BigDecimal("1.0000"), "full-schema-consume-" + f.tag());
            InventoryService.Movement partialReplay = inventory.consumeReservation(
                    actor, reservation.id(), new BigDecimal("1.0000"), "full-schema-consume-" + f.tag());
            assertEquals(partial.id(), partialReplay.id());
            assertEquals(new BigDecimal("1.0000"), partial.quantity());

            assertThrows(ResponseStatusException.class, () -> inventory.consumeReservation(
                    actor, reservation.id(), new BigDecimal("2.0000"), "full-schema-consume-" + f.tag()));

            InventoryService.Stock afterPartial = inventory.getStock(actor, f.productId(), f.warehouseId());
            assertEquals(new BigDecimal("4.0000"), afterPartial.physical());
            assertEquals(new BigDecimal("2.0000"), afterPartial.reserved());
            assertEquals(new BigDecimal("2.0000"), afterPartial.available());

            String movementType = jdbc.queryForObject("""
                    SELECT tipo_movimiento FROM dimension_tech.inventario_movimientos
                     WHERE id = ?
                    """, String.class, partial.id());
            UUID linkedReservation = jdbc.queryForObject("""
                    SELECT reserva_id FROM dimension_tech.inventario_movimientos
                     WHERE id = ?
                    """, UUID.class, partial.id());
            assertEquals("consumo_reparacion", movementType);
            assertEquals(reservation.id(), linkedReservation);

            inventory.releaseReservation(actor, reservation.id(), "Remanente no requerido en prueba");
            InventoryService.Stock afterRelease = inventory.getStock(actor, f.productId(), f.warehouseId());
            assertEquals(new BigDecimal("4.0000"), afterRelease.physical());
            assertEquals(new BigDecimal("0.0000"), afterRelease.reserved());
            assertEquals(new BigDecimal("4.0000"), afterRelease.available());
            String reservationState = jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.inventario_reservas WHERE id = ?
                    """, String.class, reservation.id());
            assertEquals("liberada", reservationState);

            InventoryService.Reservation fullReservation = inventory.reserve(actor,
                    new InventoryService.ReserveCommand(f.productId(), f.warehouseId(), f.orderId(),
                            new BigDecimal("1.0000"), null, "full-schema-reserve-full-" + f.tag()));
            InventoryService.Movement full = inventory.consumeReservation(
                    actor, fullReservation.id(), "full-schema-consume-full-" + f.tag());
            assertEquals(new BigDecimal("1.0000"), full.quantity());
            String consumedState = jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.inventario_reservas WHERE id = ?
                    """, String.class, fullReservation.id());
            assertEquals("consumida", consumedState);

            InventoryService.Movement adjustment = inventory.adjust(actor,
                    new InventoryService.AdjustmentCommand(f.productId(), f.warehouseId(),
                            new BigDecimal("1.0000"), "entrada", "Ajuste sintético de prueba",
                            "full-schema-adjust-" + f.tag()));
            String adjustmentType = jdbc.queryForObject("""
                    SELECT tipo_movimiento FROM dimension_tech.inventario_movimientos
                     WHERE id = ?
                    """, String.class, adjustment.id());
            assertEquals("ajuste", adjustmentType);

            assertThrows(ResponseStatusException.class, () -> inventory.adjust(actor,
                    new InventoryService.AdjustmentCommand(f.productId(), f.warehouseId(),
                            new BigDecimal("99.0000"), "salida", "No permitir stock negativo",
                            "full-schema-negative-" + f.tag())));

            // E2E: venta real sobre el stock ya validado, con cobro y movimiento de tesorería/caja.
            UUID boxId = UUID.randomUUID();
            UUID posId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.cajas
                        (id, sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
                    VALUES (?, ?, ?, 'Caja venta E2E', 'ARS', 'ACTIVA', true, now())
                    """, boxId, f.branchId(), "E2E-CASH-" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.puestos_pos
                        (id, sucursal_id, caja_id, codigo, nombre, activo)
                    VALUES (?, ?, ?, ?, 'POS venta E2E', true)
                    """, posId, f.branchId(), boxId, "E2E-POS-" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.medios_pago
                        (id, codigo, nombre, requiere_confirmacion, afecta_caja_fisica, activo)
                    VALUES (?, 'EFECTIVO', 'Efectivo', false, true, true)
                    ON CONFLICT (codigo) DO NOTHING
                    """, UUID.randomUUID());
            UUID cashMethod = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.medios_pago WHERE codigo = 'EFECTIVO' AND activo = true
                    """, UUID.class);
            CashService.CashSession session = cash.openSession(actor,
                    new CashService.OpenSession(boxId, posId, new BigDecimal("100.00")));
            SalesService.CreateSale saleCommand = new SalesService.CreateSale(
                    session.id(), f.warehouseId(), f.customerId(), null,
                    "e2e-sale-" + f.tag(),
                    List.of(new SalesService.SaleLineInput(f.productId(), new BigDecimal("1.0000"))),
                    List.of(new SalesService.PaymentAllocationInput(cashMethod, new BigDecimal("25000.00"))));
            SalesService.Sale sale = sales.createCashSale(actor, saleCommand);
            assertEquals("CONFIRMADA", sale.state());
            assertEquals(new BigDecimal("25000.00"), sale.total());
            assertEquals(sale.id(), sales.createCashSale(actor, saleCommand).id(),
                    "El replay idempotente no debe duplicar venta ni movimientos");
            assertThrows(ResponseStatusException.class, () -> sales.createCashSale(actor,
                    new SalesService.CreateSale(session.id(), f.warehouseId(), f.customerId(), null,
                            "e2e-sale-" + f.tag(),
                            List.of(new SalesService.SaleLineInput(f.productId(), new BigDecimal("2.0000"))),
                            List.of(new SalesService.PaymentAllocationInput(cashMethod, new BigDecimal("50000.00"))))));
            InventoryService.Stock afterSale = inventory.getStock(actor, f.productId(), f.warehouseId());
            assertEquals(new BigDecimal("3.0000"), afterSale.physical());
            assertEquals(new BigDecimal("3.0000"), afterSale.available());
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.inventario_movimientos
                     WHERE referencia = ? AND tipo_movimiento = 'venta'
                    """, Integer.class, sale.id().toString()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.operaciones_pago
                     WHERE referencia_interna = ? AND tipo_operacion = 'COBRO_VENTA'
                    """, Integer.class, sale.number()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.caja_movimientos
                     WHERE caja_sesion_id = ? AND tipo_movimiento = 'VENTA_PAGO'
                    """, Integer.class, session.id()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos tm
                      JOIN dimension_tech.operaciones_pago op ON op.id = tm.operacion_pago_id
                     WHERE op.tipo_operacion = 'COBRO_VENTA' AND op.referencia_interna = ?
                    """, Integer.class, sale.number()));
            BigDecimal paymentTotal = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(importe), 0) FROM dimension_tech.operaciones_pago
                     WHERE tipo_operacion = 'COBRO_VENTA' AND referencia_interna = ?
                    """, BigDecimal.class, sale.number());
            BigDecimal treasuryTotal = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(tm.importe), 0)
                      FROM dimension_tech.tesoreria_movimientos tm
                      JOIN dimension_tech.operaciones_pago op ON op.id = tm.operacion_pago_id
                     WHERE op.tipo_operacion = 'COBRO_VENTA' AND op.referencia_interna = ?
                    """, BigDecimal.class, sale.number());
            BigDecimal cashTotal = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(tm.importe), 0)
                      FROM dimension_tech.caja_movimientos cm
                      JOIN dimension_tech.tesoreria_movimientos tm ON tm.id = cm.tesoreria_movimiento_id
                     WHERE cm.caja_sesion_id = ? AND cm.tipo_movimiento = 'VENTA_PAGO'
                    """, BigDecimal.class, session.id());
            BigDecimal stockSaleQuantity = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(cantidad), 0) FROM dimension_tech.inventario_movimientos
                     WHERE referencia = ? AND tipo_movimiento = 'venta'
                    """, BigDecimal.class, sale.id().toString());
            assertEquals(0, new BigDecimal("25000.00").compareTo(paymentTotal));
            assertEquals(0, paymentTotal.compareTo(treasuryTotal),
                    "El total cobrado debe coincidir con los ingresos de tesorería");
            assertEquals(0, paymentTotal.compareTo(cashTotal),
                    "El total cobrado debe coincidir con los movimientos de caja");
            assertEquals(0, new BigDecimal("1.0000").compareTo(stockSaleQuantity),
                    "La venta debe generar exactamente el egreso de stock vendido");
            CashService.CashSession closedSession = cash.closeSession(actor, session.id(),
                    new CashService.CloseSession(new BigDecimal("25100.00"), null));
            assertEquals("CERRADA", closedSession.state());
            assertEquals(0, new BigDecimal("25100.00").compareTo(closedSession.theoreticalCash()));

            status.setRollbackOnly();
        });
    }

    private Fixture seed(JdbcTemplate jdbc) {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID organization = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID role = UUID.randomUUID();
        UUID customerPerson = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID deviceType = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        UUID model = UUID.randomUUID();
        UUID equipment = UUID.randomUUID();
        UUID orderState = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        UUID category = UUID.randomUUID();
        UUID product = UUID.randomUUID();
        UUID warehouse = UUID.randomUUID();
        UUID stock = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones
                    (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                """, organization, "Organización sintética " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales
                    (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                     estado, creada_en, actualizada_en)
                VALUES (?, ?, ?, ?, 'principal', 'AR', 'America/Argentina/Buenos_Aires',
                        'activa', now(), now())
                """, branch, organization, "CI-" + tag, "Sucursal sintética " + tag);

        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento,
                     pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Usuario', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                """, person, tag, "U-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios
                    (id, persona_id, email_login, hash_credencial, estado,
                     mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, 'HASH-SINTETICO-NO-ES-UNA-CREDENCIAL',
                        'activo', false, now(), now())
                """, user, person, "inventory-" + tag + "@example.invalid");
        UUID employee = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.empleados
                    (id, persona_id, legajo, fecha_ingreso, estado_laboral, creado_en)
                VALUES (?, ?, ?, CURRENT_DATE, 'ACTIVO', now())
                """, employee, person, "E2E-" + tag);
        jdbc.update("UPDATE dimension_tech.usuarios SET empleado_id = ? WHERE id = ?", employee, user);

        jdbc.update("""
                INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                VALUES (?, ?, 'Rol sintético inventario', 1, true)
                """, role, "CI_INVENTORY_" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, NULL, ?, now())
                """, UUID.randomUUID(), user, role, user);

        for (String code : new String[] {
                "inventario.ver", "inventario.reservar", "inventario.consumir",
                "inventario.liberar", "inventario.ajustar", "ventas.crear", "caja.abrir", "caja.cerrar"
        }) {
            UUID permission = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.permisos (id, codigo, modulo, accion, recurso)
                    VALUES (?, ?, 'INVENTARIO', 'GESTIONAR', 'STOCK')
                    ON CONFLICT (codigo) DO NOTHING
                    """, permission, code);
            UUID permissionId = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.permisos WHERE codigo = ?
                    """, UUID.class, code);
            jdbc.update("""
                    INSERT INTO dimension_tech.rol_permisos
                        (id, rol_id, permiso_id, alcance, creado_en)
                    VALUES (?, ?, ?, 'GLOBAL', now())
                    """, UUID.randomUUID(), role, permissionId);
        }

        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento,
                     pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Cliente', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                """, customerPerson, tag, "C-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.clientes
                    (id, persona_id, codigo_cliente, origen_alta, categoria,
                     limite_credito, moneda_credito, plazo_credito_dias,
                     requiere_aprobacion_credito, estado, creado_en, actualizado_en)
                VALUES (?, ?, ?, 'manual', 'particular', 0, 'ARS', 0, false,
                        'activo', now(), now())
                """, customer, customerPerson, "CLI-" + tag);

        jdbc.update("""
                INSERT INTO dimension_tech.tipos_equipo (id, codigo, nombre, requiere_imei, estado)
                VALUES (?, ?, 'Teléfono sintético', false, 'activo')
                """, deviceType, "CI-CEL-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.marcas (id, nombre, estado, creado_en)
                VALUES (?, ?, 'activa', now())
                """, brand, "Marca sintética " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.modelos (id, marca_id, nombre, estado, creado_en)
                VALUES (?, ?, ?, 'activo', now())
                """, model, brand, "Modelo sintético " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.equipos
                    (id, tipo_equipo_id, marca_id, modelo_id, creado_en, actualizado_en)
                VALUES (?, ?, ?, ?, now(), now())
                """, equipment, deviceType, brand, model);

        jdbc.update("""
                INSERT INTO dimension_tech.estados_orden
                    (id, codigo, nombre, orden_visual, es_final, activo)
                VALUES (?, ?, 'Recibida CI', 1, false, true)
                """, orderState, "CI-RECIBIDA-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes
                    (id, numero_orden, secuencia_anual, anio, sucursal_id,
                     cliente_id, equipo_id, estado_orden_id, prioridad, canal_ingreso,
                     fecha_recepcion, creado_por, creado_en, actualizado_en)
                VALUES (?, ?, 1, 2099, ?, ?, ?, ?, 'normal', 'mostrador',
                        now(), ?, now(), now())
                """, order, "CI-OT-" + tag, branch, customer, equipment, orderState, user);

        jdbc.update("""
                INSERT INTO dimension_tech.categorias_productos
                    (id, codigo, nombre, orden_visual, activa, creado_en)
                VALUES (?, ?, 'Repuestos sintéticos CI', 1, true, now())
                """, category, "CI-CAT-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida,
                     controla_stock, permite_stock_negativo, requiere_numero_serie,
                     costo_referencia_actual, moneda_costo_referencia, precio_venta_actual,
                     moneda_precio_venta, stock_minimo, stock_objetivo, estado, creado_en, actualizado_en)
                VALUES (?, ?, 'Módulo sintético CI', ?, 'repuesto', 'unidad',
                        true, false, false, 1000, 'ARS', 25000, 'ARS', 0, 5, 'activo', now(), now())
                """, product, "CI-SKU-" + tag, category);
        jdbc.update("""
                INSERT INTO dimension_tech.depositos
                    (id, sucursal_id, codigo, nombre, tipo, permite_venta, activo)
                VALUES (?, ?, ?, 'Depósito sintético CI', 'principal', true, true)
                """, warehouse, branch, "CI-DEP-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_existencias
                    (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, ?, 5, 0, 0, 5, now(), 1)
                """, stock, product, warehouse);

        return new Fixture(tag, user, branch, customer, order, product, warehouse);
    }

    private record Fixture(String tag, UUID userId, UUID branchId, UUID customerId, UUID orderId, UUID productId, UUID warehouseId) {}
}
