package ar.com.dimensiontech.gestion.inventory;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventarioSalonService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final InventarioB2Consultas consultas;

    public InventarioSalonService(JdbcTemplate jdbc, AuthService auth, InventarioB2Consultas consultas) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.consultas = consultas;
    }

    @Transactional
    public Transferencia transferir(SessionUser actor, UUID producto, Solicitud solicitud) {
        auth.requirePermission(actor, "inventario.ajustar", solicitud.sucursalId());
        UUID deposito = DepositoOperativo.resolver(jdbc, solicitud.sucursalId(), solicitud.depositoId());
        var item = consultas.porId(actor, solicitud.sucursalId(), deposito, producto);
        if (item.tipoItem() != TipoItemInventario.PRODUCTO || !Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT permite_venta FROM dimension_tech.depositos WHERE id = ? AND activo AND upper(tipo) <> 'CUARENTENA'
                """, Boolean.class, deposito))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La transferencia al salón requiere un producto de venta y un depósito habilitado");
        }
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> null, "inventory-position:" + deposito + ":" + producto);
        var saldos = jdbc.query("""
                SELECT e.cantidad_disponible, coalesce(s.cantidad, 0)
                  FROM dimension_tech.inventario_existencias e
                  LEFT JOIN dimension_tech.inventario_salon_saldos s USING (producto_id, deposito_id)
                 WHERE e.producto_id = ? AND e.deposito_id = ? FOR UPDATE OF e
                """, (rs, n) -> new Saldo(rs.getBigDecimal(1), rs.getBigDecimal(2)), producto, deposito);
        if (saldos.isEmpty()) throw sinStock();
        var saldo = saldos.getFirst();
        var cantidad = solicitud.cantidad();
        var salon = saldo.salon().add(solicitud.haciaSalon() ? cantidad : cantidad.negate());
        if (salon.signum() < 0 || salon.compareTo(saldo.total()) > 0) throw sinStock();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_salon_saldos (producto_id, deposito_id, cantidad)
                VALUES (?, ?, ?) ON CONFLICT (producto_id, deposito_id) DO UPDATE SET cantidad = excluded.cantidad
                """, producto, deposito, salon);
        UUID movimiento = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_transferencias_internas
                    (id, producto_id, deposito_id, hacia_salon, cantidad, actor_usuario_id)
                VALUES (?, ?, ?, ?, ?, ?)
                """, movimiento, producto, deposito, solicitud.haciaSalon(), cantidad, actor.userId());
        return new Transferencia(movimiento, salon, saldo.total().subtract(salon), saldo.total());
    }

    private static ResponseStatusException sinStock() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "No hay stock disponible suficiente en el origen de la transferencia");
    }

    private record Saldo(BigDecimal total, BigDecimal salon) {}
    public record Solicitud(@NotNull UUID sucursalId, UUID depositoId, @NotNull Boolean haciaSalon,
                            @NotNull @DecimalMin("0.0001") @Digits(integer = 14, fraction = 4) BigDecimal cantidad) {}
    public record Transferencia(UUID movimientoId, BigDecimal stockSalon, BigDecimal stockDeposito, BigDecimal stockDisponible) {}
}
