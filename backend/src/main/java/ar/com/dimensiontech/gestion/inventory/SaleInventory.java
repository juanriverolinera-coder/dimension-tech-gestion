package ar.com.dimensiontech.gestion.inventory;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Stock de mostrador. Todas las operaciones participan en la transacción de la venta. */
public final class SaleInventory {
    private SaleInventory() {}
    public static final class InventoryConflict extends ResponseStatusException {
        public InventoryConflict(String reason) { super(HttpStatus.CONFLICT, reason); }
    }

    public enum Action { SELL, RESERVE }
    public record Source(UUID locationId, BigDecimal floorQuantity) {}

    public static Source take(JdbcTemplate jdbc, UUID product, UUID warehouse, BigDecimal quantity, Action action) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, "inventory-position:" + warehouse + ":" + product);
        var available = jdbc.query("""
                SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ? FOR UPDATE
                """, (rs, n) -> rs.getBigDecimal(1), product, warehouse);
        if (available.isEmpty() || available.getFirst().compareTo(quantity) < 0) {
            throw new InventoryConflict("Stock disponible insuficiente para completar la venta");
        }
        UUID location = jdbc.query("""
                SELECT id FROM dimension_tech.inventario_ubicaciones
                 WHERE producto_id = ? AND deposito_id = ? AND estado = 'ACTIVA'
                   AND zona = 'ALMACENAMIENTO' FOR SHARE
                """, (rs, n) -> rs.getObject(1, UUID.class), product, warehouse).stream().findFirst().orElse(null);

        // Descontar primero el salón. El trigger de 0088 sólo limita el saldo al disponible global.
        BigDecimal floor = jdbc.query("""
                SELECT cantidad FROM dimension_tech.inventario_salon_saldos
                 WHERE producto_id = ? AND deposito_id = ? FOR UPDATE
                """, (rs, n) -> rs.getBigDecimal(1), product, warehouse)
                .stream().findFirst().orElse(BigDecimal.ZERO).min(quantity);
        if (floor.signum() > 0) {
            jdbc.update("""
                    UPDATE dimension_tech.inventario_salon_saldos SET cantidad = cantidad - ?
                     WHERE producto_id = ? AND deposito_id = ?
                    """, floor, product, warehouse);
        }
        BigDecimal sold = action == Action.SELL ? quantity : BigDecimal.ZERO;
        BigDecimal reserved = action == Action.RESERVE ? quantity : BigDecimal.ZERO;
        changeLocation(jdbc, location, sold.negate(), reserved);
        jdbc.update("""
                UPDATE dimension_tech.inventario_existencias
                   SET cantidad_fisica = cantidad_fisica - ?, cantidad_reservada = cantidad_reservada + ?,
                       cantidad_disponible = cantidad_disponible - ?, actualizado_en = now(), version = version + 1
                 WHERE producto_id = ? AND deposito_id = ?
                """, sold, reserved, quantity, product, warehouse);
        return new Source(location, floor);
    }

    public static void consume(JdbcTemplate jdbc, UUID location, BigDecimal quantity) {
        changeLocation(jdbc, location, quantity.negate(), quantity.negate());
    }

    public static void release(JdbcTemplate jdbc, UUID location, UUID product, UUID warehouse,
                               BigDecimal quantity, BigDecimal floorQuantity) {
        changeLocation(jdbc, location, BigDecimal.ZERO, quantity.negate());
        if (floorQuantity.signum() > 0) {
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_salon_saldos AS s (producto_id, deposito_id, cantidad)
                    VALUES (?, ?, ?) ON CONFLICT (producto_id, deposito_id)
                    DO UPDATE SET cantidad = s.cantidad + excluded.cantidad
                    """, product, warehouse, floorQuantity.min(quantity));
        }
    }

    private static void changeLocation(JdbcTemplate jdbc, UUID location, BigDecimal physical, BigDecimal reserved) {
        if (location == null) return; // Producto sin compartimiento o reserva anterior al seguimiento por ubicación.
        BigDecimal available = physical.subtract(reserved);
        int changed = jdbc.update("""
                UPDATE dimension_tech.inventario_ubicacion_existencias
                   SET cantidad_fisica = cantidad_fisica + ?, cantidad_reservada = cantidad_reservada + ?,
                       cantidad_disponible = cantidad_disponible + ?, actualizado_en = now(), version = version + 1
                 WHERE ubicacion_id = ? AND cantidad_disponible + ? >= 0 AND cantidad_reservada + ? >= 0
                """, physical, reserved, available, location, available, reserved);
        if (changed != 1) {
            throw new InventoryConflict(
                    "El saldo de la ubicación no alcanza. Revisá el stock de Salón de Ventas y del depósito.");
        }
    }
}
