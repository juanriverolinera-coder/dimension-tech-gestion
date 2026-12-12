package ar.com.dimensiontech.gestion.inventory;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest(properties = {
        "spring.datasource.url=${SCHEMA_TEST_DB_URL}",
        "spring.datasource.username=${SCHEMA_TEST_DB_USER:postgres}",
        "spring.datasource.password=${SCHEMA_TEST_DB_PASSWORD:postgres}"
})
@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
@Transactional
class InventarioB2IntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired InventoryService inventory;
    @Autowired InventarioItemRepository items;
    @Autowired InventarioExistenciaRepository balances;
    @Autowired InventarioMovimientoRepository movements;

    @Test
    void altasPorTipoYFlujoDeCuarentenaConSaldoYAuditoria() {
        var fixture = InventoryServiceFullSchemaIntegrationTest.seed(jdbc);
        var actor = new SessionUser(UUID.randomUUID(), fixture.userId(), "inventario@example.invalid", false);
        UUID category = jdbc.queryForObject("SELECT categoria_id FROM dimension_tech.productos WHERE id = ?",
                UUID.class, fixture.productId());
        var part = new InventarioB2.AltaRepuesto(
                new InventarioB2.Alta(fixture.branchId(), fixture.warehouseId(), category, null, "Pantalla", 5, "REM-1"),
                "Marca", "Modelo", "OLED", "A-3");
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> inventory.altaRepuesto(actor, part)).getStatusCode().value());
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles (id, usuario_id, rol_id, asignado_por, asignado_en)
                SELECT ?, ?, id, ?, now() FROM dimension_tech.roles WHERE codigo = 'ADMIN_PRINCIPAL'
                """, UUID.randomUUID(), actor.userId(), actor.userId());

        var repuesto = inventory.altaRepuesto(actor, part);
        var producto = inventory.altaProducto(actor, new InventarioB2.AltaProducto(
                new InventarioB2.Alta(fixture.branchId(), fixture.warehouseId(), category, null, "Funda", 3, null),
                "Protección", "BARRA-CI"));
        assertTrue(repuesto.sku().matches("[A-Z]{3}-[0-9]{3,}"));
        assertTrue(producto.sku().matches("PRO-[0-9]{3,}"));
        var manual = new InventarioB2.AltaProducto(
                new InventarioB2.Alta(fixture.branchId(), fixture.warehouseId(), category,
                        "ci-" + fixture.tag(), "Con SKU manual", 1, null), null, null);
        assertEquals(("ci-" + fixture.tag()).toUpperCase(java.util.Locale.ROOT), inventory.altaProducto(actor, manual).sku());
        assertEquals("Ya existe un ítem con ese SKU", assertThrows(ResponseStatusException.class,
                () -> inventory.altaProducto(actor, manual)).getReason());
        assertEquals("OLED", items.findBySucursalIdAndTipoItem(fixture.branchId(), TipoItemInventario.REPUESTO)
                .stream().filter(item -> item.getId().equals(repuesto.itemId())).findFirst().orElseThrow()
                .getCalidadRepuesto());
        assertEquals("BARRA-CI", items.findBySucursalIdAndTipoItem(fixture.branchId(), TipoItemInventario.PRODUCTO)
                .stream().filter(item -> item.getId().equals(producto.itemId())).findFirst().orElseThrow()
                .getCodigoBarrasFabricante());
        assertEquals("accesorio", jdbc.queryForObject("SELECT tipo_producto FROM dimension_tech.productos WHERE id = ?",
                String.class, producto.itemId()));
        assertTrue(items.findBySucursalIdAndTipoItem(UUID.randomUUID(), TipoItemInventario.REPUESTO)
                .stream().noneMatch(item -> item.getId().equals(repuesto.itemId())));

        UUID branch = fixture.branchId();
        UUID warehouse = fixture.warehouseId();
        UUID item = repuesto.itemId();
        var quarantine = inventory.enviarACuarentena(actor, branch, item, 2, "Piezas por inspeccionar", "ORD-1");
        assertSaldo(quarantine, 3, 2);
        assertTrue(items.findConStockCuarentena(branch).stream().anyMatch(row -> row.getId().equals(item)));
        var pending = balances.findConStockCuarentena(branch).getFirst();
        assertEquals(warehouse, pending.getDepositoId());
        assertEquals(2, pending.getStockCuarentena());
        assertEquals(0, pending.getStockDisponible().compareTo(BigDecimal.valueOf(3)));
        assertSaldo(inventory.registrarDevolucionCliente(actor, branch, item,
                1, "Devolución pendiente de revisión", "REM-2"), 3, 3);
        assertSaldo(inventory.resolverCuarentena(actor, branch, item, 2, true, "Inspección aprobada"), 5, 1);
        assertSaldo(inventory.resolverCuarentena(actor, branch, warehouse, item, 1, false, "Defecto confirmado"), 5, 0);
        assertEquals(0, inventory.getStock(actor, item, warehouse).physical().compareTo(BigDecimal.valueOf(5)));
        assertTrue(items.findConStockCuarentena(branch).stream().noneMatch(row -> row.getId().equals(item)));

        assertEquals("No hay suficiente stock disponible", assertThrows(ResponseStatusException.class,
                () -> inventory.enviarACuarentena(actor, branch, warehouse, item, 6, "Sin saldo", null)).getReason());
        assertEquals("No hay suficiente stock en cuarentena", assertThrows(ResponseStatusException.class,
                () -> inventory.resolverCuarentena(actor, branch, warehouse, item, 1, true, "Sin saldo")).getReason());

        var ledger = movements.findBySucursalIdAndItemIdAndTipoMovimientoIsNotNullOrderByCreadoEnAscIdAsc(branch, item);
        // All writes in this test share one PostgreSQL transaction timestamp.
        assertEquals(List.of("BAJA_RMA", "DEVOLUCION_CLIENTE", "ENVIO_CUARENTENA", "INGRESO", "REINGRESO_APROBADO"),
                ledger.stream().map(row -> row.getTipoMovimiento().name()).sorted().toList());
        assertTrue(ledger.stream().allMatch(row -> actor.userId().equals(row.getUsuarioId())));
        assertTrue(ledger.stream().anyMatch(row -> "REM-2".equals(row.getReferenciaExterna())));
    }

    private void assertSaldo(InventarioB2.Saldo saldo, int disponible, int cuarentena) {
        assertEquals(0, saldo.stockDisponible().compareTo(BigDecimal.valueOf(disponible)));
        assertEquals(cuarentena, saldo.stockCuarentena());
    }
}
