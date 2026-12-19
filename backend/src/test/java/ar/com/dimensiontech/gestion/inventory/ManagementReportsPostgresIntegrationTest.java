package ar.com.dimensiontech.gestion.inventory;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.admin.ManagementReportsController;
import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class ManagementReportsPostgresIntegrationTest {
    private static final LocalDate FROM = LocalDate.of(2045, 3, 1);
    private static final LocalDate TO = LocalDate.of(2045, 3, 31);

    @Test
    void onlyAdministratorCanDiscontinueAndReactivateWithoutChangingPastSales() {
        var source = new DriverManagerDataSource(System.getenv("SCHEMA_TEST_DB_URL"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        var jdbc = new JdbcTemplate(source);
        var generator = new SessionTokenGenerator();
        var auth = new AuthService(jdbc, new CredentialEncoder(), generator);
        var catalog = new InventarioB2Consultas(jdbc, auth);
        var inventory = new InventoryService(jdbc, auth);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(transaction -> {
            transaction.setRollbackOnly();
            var f = InventoryServiceFullSchemaIntegrationTest.seed(jdbc);
            UUID id = sales(jdbc, f, new String[][] {{"ARS", "150", "2045-03-11"}});
            var actor = auth.authenticate(session(jdbc, generator, f.userId()).substring(7));
            assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                    () -> catalog.cambiarEstado(actor, f.branchId(), id, true)).getStatusCode());
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles (usuario_id, rol_id, asignado_por, asignado_en)
                    SELECT ?, id, ?, now() FROM dimension_tech.roles WHERE codigo = 'ADMIN_PRINCIPAL'
                    """, f.userId(), f.userId());
            var category = catalog.crearRubro(actor, f.branchId(), "Módulos " + f.tag(), TipoItemInventario.REPUESTO);
            var data = new InventarioB2.Alta(f.branchId(), f.warehouseId(), category.id(), "REP-" + f.tag(),
                    "Módulo a comprar", 0, null);
            var part = inventory.altaRepuesto(actor, new InventarioB2.AltaRepuesto(data, null, null, null, null));
            assertNull(part.movimientoId());
            assertEquals(0, part.stockDisponible().signum());
            var inStock = inventory.altaRepuesto(actor, new InventarioB2.AltaRepuesto(
                    new InventarioB2.Alta(f.branchId(), f.warehouseId(), category.id(), "STK-" + f.tag(),
                            "Módulo en depósito", 3, null), null, null, null, null));
            String movements = "SELECT * FROM dimension_tech.inventario_movimientos WHERE producto_id = ?";
            var initialMovement = jdbc.queryForMap(movements, inStock.itemId());
            catalog.cambiarEstado(actor, f.branchId(), inStock.itemId(), true);
            assertEquals(initialMovement, jdbc.queryForMap(movements, inStock.itemId()));
            assertEquals(3, jdbc.queryForObject("""
                    SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                     WHERE producto_id = ? AND deposito_id = ?
                    """, Integer.class, inStock.itemId(), f.warehouseId()));
            String history = "SELECT * FROM dimension_tech.ventas_detalles WHERE producto_id = ?";
            var before = jdbc.queryForMap(history, id);
            assertTrue(inventory.catalog(actor, f.branchId()).products().stream().anyMatch(item -> item.id().equals(id)));
            catalog.cambiarEstado(actor, f.branchId(), id, true);
            assertTrue(inventory.catalog(actor, f.branchId()).products().stream().noneMatch(item -> item.id().equals(id)));
            assertEquals(before, jdbc.queryForMap(history, id));
            catalog.cambiarEstado(actor, f.branchId(), id, false);
            assertTrue(inventory.catalog(actor, f.branchId()).products().stream().anyMatch(item -> item.id().equals(id)));
            assertEquals(before, jdbc.queryForMap(history, id));
        });
    }

    @Test
    void aggregatesCurrenciesAndPreviousMonthWhileScopingManagerAndStockAlerts() {
        var source = new DriverManagerDataSource(System.getenv("SCHEMA_TEST_DB_URL"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        var jdbc = new JdbcTemplate(source);
        var generator = new SessionTokenGenerator();
        var auth = new AuthService(jdbc, new CredentialEncoder(), generator);
        var reports = new ManagementReportsController(jdbc, auth);

        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(transaction -> {
            transaction.setRollbackOnly();
            var branch = InventoryServiceFullSchemaIntegrationTest.seed(jdbc);
            var other = InventoryServiceFullSchemaIntegrationTest.seed(jdbc);
            String token = session(jdbc, generator, branch.userId());
            String otherToken = session(jdbc, generator, other.userId());
            assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                    () -> reports.summary(otherToken, FROM, TO, other.branchId())).getStatusCode());

            jdbc.update("""
                    UPDATE dimension_tech.puesto_roles pr
                       SET rol_id = (SELECT id FROM dimension_tech.roles WHERE codigo = 'GERENCIA')
                     WHERE pr.puesto_id IN
                        (SELECT puesto_id FROM dimension_tech.usuario_roles WHERE usuario_id = ? AND es_puesto)
                    """, branch.userId());
            jdbc.update("""
                    UPDATE dimension_tech.usuario_roles
                       SET rol_id = (SELECT id FROM dimension_tech.roles WHERE codigo = 'GERENCIA')
                     WHERE usuario_id = ? AND es_puesto
                    """, branch.userId());
            assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                    () -> reports.rankings(token, FROM, TO, other.branchId())).getStatusCode());

            sales(jdbc, branch, new String[][] {
                    {"ARS", "100", "2045-02-11"}, {"ARS", "150", "2045-03-11"}, {"USD", "20", "2045-03-12"},
            });
            sales(jdbc, other, new String[][] {{"ARS", "250", "2045-03-21"}, {"USD", "5", "2045-03-22"}});

            jdbc.update("UPDATE dimension_tech.productos SET stock_minimo = 5 WHERE id = ?", branch.productId());
            jdbc.update("UPDATE dimension_tech.productos SET stock_minimo = 2 WHERE id = ?", other.productId());
            jdbc.update("""
                    UPDATE dimension_tech.inventario_existencias
                      SET cantidad_fisica = 0, cantidad_disponible = 0 WHERE producto_id = ?
                    """, other.productId());

            var visuals = reports.visuals(token, FROM, TO, null);
            assertEquals(2, visuals.revenue().size());
            assertEquals(List.of("ARS", "USD"), visuals.revenue().stream().map(row -> row.currency()).toList());
            assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                    () -> reports.visuals(token, FROM, TO, other.branchId())).getStatusCode());
            var scoped = reports.summary(token, FROM, TO, null);
            assertEquals(branch.branchId(), scoped.branchId());
            assertEquals(2, scoped.salesCount());
            assertEquals(1, scoped.stockAlerts().size());
            assertEquals(branch.warehouseId(), scoped.stockAlerts().getFirst().depotId());
            amount("5", scoped.stockAlerts().getFirst().minimum());
            amount("5", scoped.stockAlerts().getFirst().available());
            amount("0", scoped.stockAlerts().getFirst().suggestedQuantity());

            var ars = scoped.comparison().metrics().stream()
                    .filter(m -> "Facturación".equals(m.metric()) && "ARS".equals(m.currency())).findFirst().orElseThrow();
            amount("50", ars.delta());
            amount("50", ars.percent());
            var usd = scoped.comparison().metrics().stream()
                    .filter(m -> "Facturación".equals(m.metric()) && "USD".equals(m.currency())).findFirst().orElseThrow();
            amount("20", usd.delta());
            assertNull(usd.percent());
            assertEquals(LocalDate.of(2045, 2, 28), scoped.comparison().to());

            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles (usuario_id, rol_id, asignado_por, asignado_en)
                    SELECT ?, id, ?, now() FROM dimension_tech.roles WHERE codigo = 'ADMIN_PRINCIPAL'
                    """, other.userId(), other.userId());
            var dashboard = reports.visuals(otherToken, FROM, TO, null);
            assertEquals(4, dashboard.revenue().size());
            var consolidated = reports.summary(otherToken, FROM, TO, null);
            amount("400", consolidated.salesByCurrency().get(0).revenue());
            amount("25", consolidated.salesByCurrency().get(1).revenue());
            assertEquals("ARS", consolidated.salesByCurrency().get(0).currency());
            assertEquals("USD", consolidated.salesByCurrency().get(1).currency());
            assertEquals(other.warehouseId(), consolidated.stockAlerts().getFirst().depotId());
            amount("2", consolidated.stockAlerts().getFirst().suggestedQuantity());
            var rankings = reports.rankings(token, FROM, TO, branch.branchId());
            amount("150", rankings.salesTotalsByCurrency().get(0).amount());
            amount("20", rankings.salesTotalsByCurrency().get(1).amount());
            assertEquals("ARS", rankings.salesTotalsByCurrency().get(0).currency());
            assertEquals("USD", rankings.salesTotalsByCurrency().get(1).currency());
        });
    }

    private static String session(JdbcTemplate jdbc, SessionTokenGenerator generator, UUID userId) {
        String token = generator.generate();
        jdbc.update("""
                INSERT INTO dimension_tech.sesiones (usuario_id, token_hash, creada_en, expira_en, ultima_actividad_en)
                VALUES (?, ?, now(), now() + interval '30 minutes', now())
                """, userId, generator.digest(token));
        return "Bearer " + token;
    }

    private static UUID sales(JdbcTemplate jdbc, InventoryServiceFullSchemaIntegrationTest.Fixture f, String[][] orders) {
        UUID box = UUID.randomUUID();
        UUID pos = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        UUID accessory = UUID.randomUUID();
        UUID seller = jdbc.queryForObject("SELECT empleado_id FROM dimension_tech.usuarios WHERE id = ?",
                UUID.class, f.userId());
        jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sku, nombre, categoria_id, tipo_producto, unidad_medida, controla_stock,
                     permite_stock_negativo, requiere_numero_serie, stock_minimo, estado, creado_en, actualizado_en)
                SELECT ?, ?, 'Accesorio sintético CI', categoria_id, 'accesorio', 'unidad', true,
                       false, false, 0, 'activo', now(), now()
                  FROM dimension_tech.productos WHERE id = ?
                """, accessory, f.tag(), f.productId());
        jdbc.update("""
                INSERT INTO dimension_tech.cajas
                    (id, sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
                VALUES (?, ?, ?, 'Caja CI', 'ARS', 'ACTIVA', true, now())
                """, box, f.branchId(), f.tag());
        jdbc.update("""
                INSERT INTO dimension_tech.puestos_pos (id, sucursal_id, caja_id, codigo, nombre, activo)
                VALUES (?, ?, ?, ?, 'Puesto CI', true)
                """, pos, f.branchId(), box, f.tag());
        jdbc.update("""
                INSERT INTO dimension_tech.caja_sesiones
                    (id, caja_id, puesto_pos_id, abierta_por, abierta_en, fondo_inicial, moneda, estado)
                VALUES (?, ?, ?, ?, now(), 0, 'ARS', 'ABIERTA')
                """, session, box, pos, f.userId());
        for (int i = 0; i < orders.length; i++) {
            String[] order = orders[i];
            BigDecimal total = new BigDecimal(order[1]);
            UUID saleId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.ventas
                        (id, numero_venta, sucursal_id, caja_id, caja_sesion_id, vendedor_id, estado, moneda,
                         subtotal, descuentos, impuestos, total, confirmado_en, confirmado_por, creado_en)
                    VALUES (?, ?, ?, ?, ?, ?, 'CONFIRMADA', ?, ?, 0, 0, ?, ?::date + interval '12 hours', ?, now())
                    """, saleId, f.tag() + "-" + i, f.branchId(), box, session, seller, order[0], total, total, order[2], f.userId());
            jdbc.update("""
                    INSERT INTO dimension_tech.ventas_detalles
                        (venta_id, producto_id, deposito_id, descripcion_snapshot, sku_snapshot, cantidad,
                         costo_unitario_snapshot, precio_unitario, descuento_unitario, impuesto_unitario, subtotal)
                    VALUES (?, ?, ?, 'Accesorio CI', ?, 1, 0, ?, 0, 0, ?)
                    """, saleId, accessory, f.warehouseId(), f.tag(), total, total);
        }
        return accessory;
    }

    private static void amount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }
}
