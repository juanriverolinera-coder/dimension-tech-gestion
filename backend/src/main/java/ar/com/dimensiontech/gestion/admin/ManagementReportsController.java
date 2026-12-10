package ar.com.dimensiontech.gestion.admin;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Informes consolidados de gestión. Las cifras monetarias se mantienen separadas
 * por moneda y las consultas son de solo lectura.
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

        List<CurrencySales> sales = jdbc.query("""
                SELECT v.moneda, count(*) AS operaciones,
                       COALESCE(sum(v.total), 0) AS facturacion,
                       COALESCE(avg(v.total), 0) AS ticket_promedio
                  FROM dimension_tech.ventas v
                 WHERE (?::uuid IS NULL OR v.sucursal_id = ?)
                   AND v.estado = 'CONFIRMADA' AND v.anulada_en IS NULL
                   AND v.confirmado_en >= ? AND v.confirmado_en < ?
                 GROUP BY v.moneda
                 ORDER BY v.moneda
                """, (rs, row) -> new CurrencySales(
                    rs.getString("moneda").trim(), rs.getLong("operaciones"),
                    rs.getBigDecimal("facturacion"), rs.getBigDecimal("ticket_promedio")),
                branchId, branchId, start, end);

        List<CurrencyPurchases> purchases = jdbc.query("""
                SELECT oc.moneda, count(*) AS ordenes,
                       COALESCE(sum(oc.total), 0) AS total_emitido
                  FROM dimension_tech.ordenes_compra oc
                 WHERE (?::uuid IS NULL OR oc.sucursal_id = ?)
                   AND upper(oc.estado) <> 'BORRADOR'
                   AND oc.fecha_emision >= ? AND oc.fecha_emision < ?
                 GROUP BY oc.moneda
                 ORDER BY oc.moneda
                """, (rs, row) -> new CurrencyPurchases(
                    rs.getString("moneda").trim(), rs.getLong("ordenes"),
                    rs.getBigDecimal("total_emitido")),
                branchId, branchId, start, end);

        List<CurrencyTreasury> treasury = jdbc.query("""
                SELECT tm.moneda,
                       COALESCE(sum(tm.importe) FILTER (WHERE tm.sentido = 'ingreso'), 0) AS ingresos,
                       COALESCE(sum(tm.importe) FILTER (WHERE tm.sentido = 'egreso'), 0) AS egresos,
                       COALESCE(sum(CASE WHEN tm.sentido = 'ingreso' THEN tm.importe
                                         WHEN tm.sentido = 'egreso' THEN -tm.importe ELSE 0 END), 0) AS neto,
                       count(*) AS movimientos
                  FROM dimension_tech.tesoreria_movimientos tm
                  JOIN dimension_tech.tesoreria_cuentas tc ON tc.id = tm.cuenta_tesoreria_id
                 WHERE tm.fecha_hora >= ? AND tm.fecha_hora < ?
                   AND (?::uuid IS NULL OR tc.sucursal_id = ?)
                 GROUP BY tm.moneda
                 ORDER BY tm.moneda
                """, (rs, row) -> new CurrencyTreasury(
                    rs.getString("moneda").trim(), rs.getBigDecimal("ingresos"),
                    rs.getBigDecimal("egresos"), rs.getBigDecimal("neto"),
                    rs.getLong("movimientos")),
                start, end, branchId, branchId);

        Integer lowStock = jdbc.queryForObject("""
                SELECT count(*) FROM (
                    SELECT p.id
                      FROM dimension_tech.productos p
                      LEFT JOIN (
                          SELECT ie.producto_id, sum(ie.cantidad_disponible) AS disponible
                            FROM dimension_tech.inventario_existencias ie
                            JOIN dimension_tech.depositos d ON d.id = ie.deposito_id
                           WHERE d.activo = true
                             AND (?::uuid IS NULL OR d.sucursal_id = ?)
                           GROUP BY ie.producto_id
                      ) saldo ON saldo.producto_id = p.id
                     WHERE p.controla_stock = true
                       AND (?::uuid IS NULL OR p.sucursal_id = ? OR saldo.producto_id IS NOT NULL)
                       AND COALESCE(saldo.disponible, 0) <= p.stock_minimo
                ) stock_bajo
                """, Integer.class, branchId, branchId, branchId, branchId);

        String branchName = branchId == null ? "Todas las sucursales" : jdbc.queryForObject(
                "SELECT nombre FROM dimension_tech.sucursales WHERE id = ?",
                String.class, branchId);

        return new ManagementReport(from, to, branchId, branchName,
                orders == null ? 0 : orders.received(),
                orders == null ? 0 : orders.closed(),
                orders == null ? 0 : orders.open(),
                orders == null ? 0 : orders.overdue(),
                sales.stream().mapToLong(CurrencySales::operations).sum(),
                lowStock == null ? 0 : lowStock, sales, purchases, treasury);
    }

    @GetMapping("/rankings")
    public Rankings rankings(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam("from") LocalDate from, @RequestParam("to") LocalDate to,
            @RequestParam(value = "branchId", required = false) UUID branchId) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        if (from == null || to == null || to.isBefore(from) || to.isAfter(from.plusDays(366))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Período inválido");
        }
        if (branchId != null && Integer.valueOf(0).equals(jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.sucursales WHERE id = ?", Integer.class, branchId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sucursal inexistente");
        }
        Timestamp start = Timestamp.from(from.atStartOfDay(BUSINESS_ZONE).toInstant());
        Timestamp end = Timestamp.from(to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant());
        List<RankingRow> consumption = jdbc.query("""
                WITH usage AS (
                    SELECT m.producto_id, sum(m.cantidad) AS units
                    FROM dimension_tech.inventario_movimientos m
                    JOIN dimension_tech.ordenes o ON o.id = m.orden_id
                    WHERE m.tipo_movimiento IN ('consumo_reparacion','consumo_custodia')
                      AND m.confirmado_en >= ? AND m.confirmado_en < ?
                      AND (?::uuid IS NULL OR o.sucursal_id = ?)
                    GROUP BY m.producto_id
                ), stock AS (
                    SELECT e.producto_id, sum(e.cantidad_disponible) AS available
                    FROM dimension_tech.inventario_existencias e
                    JOIN dimension_tech.depositos d ON d.id=e.deposito_id
                    WHERE d.activo AND d.tipo='principal' AND (?::uuid IS NULL OR d.sucursal_id=?)
                    GROUP BY e.producto_id
                )
                SELECT p.sku, p.nombre, COALESCE(u.units,0) AS units,
                       COALESCE(s.available,0) AS available, p.stock_minimo
                FROM dimension_tech.productos p
                LEFT JOIN usage u ON u.producto_id=p.id
                LEFT JOIN stock s ON s.producto_id=p.id
                WHERE p.tipo_producto='repuesto' AND (p.estado='activo' OR u.producto_id IS NOT NULL)
                  AND (?::uuid IS NULL OR p.sucursal_id = ? OR s.producto_id IS NOT NULL OR u.producto_id IS NOT NULL)
                ORDER BY units DESC,p.sku
                """, (rs,n) -> new RankingRow(rs.getString("sku"),rs.getString("nombre"),
                    rs.getBigDecimal("units"),rs.getBigDecimal("available"),rs.getBigDecimal("stock_minimo"),
                    null,null), start,end,branchId,branchId,branchId,branchId,branchId,branchId);
        List<RankingRow> sales = jdbc.query("""
                WITH events AS (
                    SELECT l.producto_id,v.moneda,l.cantidad AS units,l.subtotal AS amount
                    FROM dimension_tech.ventas_detalles l JOIN dimension_tech.ventas v ON v.id=l.venta_id
                    WHERE v.confirmado_en >= ? AND v.confirmado_en < ? AND v.anulada_en IS NULL
                      AND upper(v.estado) IN ('CONFIRMADA','PARCIALMENTE_PAGADA','PAGADA','DEVUELTA_PARCIAL','DEVUELTA_TOTAL')
                      AND (?::uuid IS NULL OR v.sucursal_id=?)
                    UNION ALL
                    SELECT l.producto_id,v.moneda,-dl.cantidad,-dl.importe_reintegrado
                    FROM dimension_tech.ventas_devoluciones_detalles dl
                    JOIN dimension_tech.ventas_devoluciones dv ON dv.id=dl.devolucion_id
                    JOIN dimension_tech.ventas_detalles l ON l.id=dl.venta_detalle_id
                    JOIN dimension_tech.ventas v ON v.id=dv.venta_id
                    WHERE upper(dv.estado)='EJECUTADA' AND v.anulada_en IS NULL
                      AND dv.ejecutada_en >= ? AND dv.ejecutada_en < ?
                      AND (?::uuid IS NULL OR v.sucursal_id=?)
                ), totals AS (
                    SELECT producto_id,moneda,sum(units) AS units,sum(amount) AS amount
                    FROM events GROUP BY producto_id,moneda
                ), stock AS (
                    SELECT e.producto_id,sum(e.cantidad_disponible) AS available
                    FROM dimension_tech.inventario_existencias e JOIN dimension_tech.depositos d ON d.id=e.deposito_id
                    WHERE d.activo AND d.permite_venta AND (?::uuid IS NULL OR d.sucursal_id=?)
                    GROUP BY e.producto_id
                )
                SELECT p.sku,p.nombre,COALESCE(t.units,0) AS units,COALESCE(s.available,0) AS available,
                       p.stock_minimo,t.moneda,COALESCE(t.amount,0) AS amount
                FROM dimension_tech.productos p LEFT JOIN totals t ON t.producto_id=p.id
                LEFT JOIN stock s ON s.producto_id=p.id
                WHERE ((p.tipo_producto='accesorio' AND p.estado='activo') OR t.producto_id IS NOT NULL)
                  AND (?::uuid IS NULL OR p.sucursal_id = ? OR s.producto_id IS NOT NULL OR t.producto_id IS NOT NULL)
                ORDER BY units DESC,p.sku,t.moneda
                """, (rs,n) -> new RankingRow(rs.getString("sku"),rs.getString("nombre"),
                    rs.getBigDecimal("units"),rs.getBigDecimal("available"),rs.getBigDecimal("stock_minimo"),
                    rs.getString("moneda"),rs.getBigDecimal("amount")),
                start,end,branchId,branchId,start,end,branchId,branchId,branchId,branchId,branchId,branchId);
        return new Rankings(consumption,sales, totalsByCurrency(sales));
    }

    public record RankingRow(String sku,String name,BigDecimal units,BigDecimal available,
                             BigDecimal minimum,String currency,BigDecimal amount) {}
    static List<CurrencyRankingTotal> totalsByCurrency(List<RankingRow> sales) {
        java.util.Map<String, BigDecimal> totals = new java.util.LinkedHashMap<>();
        totals.put("ARS", BigDecimal.ZERO);
        totals.put("USD", BigDecimal.ZERO);
        for (RankingRow row : sales) {
            if (row.currency() != null && row.amount() != null) {
                totals.merge(row.currency().trim(), row.amount(), BigDecimal::add);
            }
        }
        return totals.entrySet().stream()
                .map(entry -> new CurrencyRankingTotal(entry.getKey(), entry.getValue())).toList();
    }

    public record CurrencyRankingTotal(String currency, BigDecimal amount) {}
    public record Rankings(List<RankingRow> consumption,List<RankingRow> sales,
                           List<CurrencyRankingTotal> salesTotalsByCurrency) {}

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    private record OrderTotals(long received, long closed, long open, long overdue) {}
    public record CurrencySales(String currency, long operations, BigDecimal revenue, BigDecimal averageTicket) {}
    public record CurrencyPurchases(String currency, long orders, BigDecimal issuedTotal) {}
    public record CurrencyTreasury(String currency, BigDecimal inflows, BigDecimal outflows,
                                   BigDecimal net, long movements) {}
    public record ManagementReport(LocalDate from, LocalDate to, UUID branchId, String branchName,
                                   long ordersReceived, long ordersClosed, long ordersOpen,
                                   long ordersOverdue, long salesCount, int lowStockProducts,
                                   List<CurrencySales> salesByCurrency,
                                   List<CurrencyPurchases> purchasesByCurrency,
                                   List<CurrencyTreasury> treasuryByCurrency) {}
}
