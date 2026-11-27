package ar.com.dimensiontech.gestion.admin;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/**
 * Informes consolidados para Administración. No expone datos personales ni
 * permite consultar sucursales fuera del ámbito administrativo.
 */
@RestController
@RequestMapping("/api/v1/admin/reports")
public class ManagementReportsController {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("America/Argentina/Buenos_Aires");

    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public ManagementReportsController(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @GetMapping
    public ManagementReport summary(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam("from") LocalDate from,
            @RequestParam("to") LocalDate to,
            @RequestParam(value = "branchId", required = false) UUID branchId) {
        AuthService.SessionUser actor = auth.authenticate(bearer(authorization));
        auth.requireAdministrator(actor);

        if (from == null || to == null || to.isBefore(from) || to.isAfter(from.plusDays(366))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El período debe ser válido y no puede superar 367 días");
        }
        if (branchId != null) {
            Integer branchExists = jdbc.queryForObject(
                    "SELECT count(*) FROM dimension_tech.sucursales WHERE id = ?",
                    Integer.class, branchId);
            if (branchExists == null || branchExists == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La sucursal indicada no existe");
            }
        }

        Timestamp start = Timestamp.from(from.atStartOfDay(BUSINESS_ZONE).toInstant());
        Timestamp end = Timestamp.from(to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant());

        OrderTotals orders = jdbc.queryForObject("""
                SELECT count(*) AS ingresadas,
                       count(*) FILTER (WHERE eo.es_final = true) AS cerradas,
                       count(*) FILTER (WHERE eo.es_final = false) AS abiertas,
                       count(*) FILTER (WHERE eo.es_final = false
                           AND o.fecha_prometida IS NOT NULL AND o.fecha_prometida < now()) AS vencidas
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE (?::uuid IS NULL OR o.sucursal_id = ?)
                   AND o.fecha_recepcion >= ? AND o.fecha_recepcion < ?
                """, (rs, row) -> new OrderTotals(
                    rs.getLong("ingresadas"), rs.getLong("cerradas"),
                    rs.getLong("abiertas"), rs.getLong("vencidas")),
                branchId, branchId, start, end);

        SalesTotals sales = jdbc.queryForObject("""
                SELECT count(*) AS operaciones,
                       COALESCE(sum(v.total), 0) AS facturacion,
                       COALESCE(avg(v.total), 0) AS ticket_promedio
                  FROM dimension_tech.ventas v
                 WHERE (?::uuid IS NULL OR v.sucursal_id = ?)
                   AND v.estado = 'CONFIRMADA' AND v.anulada_en IS NULL
                   AND v.confirmado_en >= ? AND v.confirmado_en < ?
                """, (rs, row) -> new SalesTotals(
                    rs.getLong("operaciones"), rs.getBigDecimal("facturacion"),
                    rs.getBigDecimal("ticket_promedio")),
                branchId, branchId, start, end);

        Integer lowStock = jdbc.queryForObject("""
                SELECT count(*) FROM (
                    SELECT ie.producto_id
                      FROM dimension_tech.inventario_existencias ie
                      JOIN dimension_tech.depositos d ON d.id = ie.deposito_id
                      JOIN dimension_tech.productos p ON p.id = ie.producto_id
                     WHERE d.activo = true AND p.controla_stock = true
                       AND (?::uuid IS NULL OR d.sucursal_id = ?)
                     GROUP BY ie.producto_id, p.stock_minimo
                    HAVING sum(ie.cantidad_disponible) <= p.stock_minimo
                ) stock_bajo
                """, Integer.class, branchId, branchId);

        String branchName = branchId == null ? "Todas las sucursales" : jdbc.queryForObject(
                "SELECT nombre FROM dimension_tech.sucursales WHERE id = ?",
                String.class, branchId);
        return new ManagementReport(from, to, branchId, branchName,
                orders == null ? 0 : orders.received(),
                orders == null ? 0 : orders.closed(),
                orders == null ? 0 : orders.open(),
                orders == null ? 0 : orders.overdue(),
                sales == null ? 0 : sales.operations(),
                sales == null ? BigDecimal.ZERO : sales.revenue(),
                sales == null ? BigDecimal.ZERO : sales.averageTicket(),
                lowStock == null ? 0 : lowStock);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    private record OrderTotals(long received, long closed, long open, long overdue) {}
    private record SalesTotals(long operations, BigDecimal revenue, BigDecimal averageTicket) {}

    public record ManagementReport(LocalDate from, LocalDate to, UUID branchId, String branchName,
                                   long ordersReceived, long ordersClosed, long ordersOpen,
                                   long ordersOverdue, long salesCount, BigDecimal salesRevenue,
                                   BigDecimal averageTicket, int lowStockProducts) {}
}
