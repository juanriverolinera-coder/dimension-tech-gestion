package ar.com.dimensiontech.gestion.admin;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.ExceptionHandler;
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

    public record Shortage(UUID branchId, String branch, UUID warehouseId, String warehouse,
                           UUID productId, String sku, String productName, UUID orderId, String orderNumber,
                           String equipment, UUID requestId, String requestState, BigDecimal required,
                           BigDecimal available, BigDecimal incoming, BigDecimal missing) {}

    @GetMapping("/shortages")
    public List<Shortage> shortages(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(value = "branchId", required = false) UUID branchId) {
        var actor = auth.authenticate(bearer(authorization));
        auth.requireAdministrator(actor);
        UUID scope = auth.managementReportBranch(actor, branchId);
        // El faltante de taller ya excluye reservas. Asignar el disponible una sola vez,
        // por antigüedad de la solicitud, antes de calcular la reposición del mínimo.
        return jdbc.query("""
                WITH warehouses AS (
                    SELECT d.id, d.nombre, d.sucursal_id, s.nombre AS sucursal, upper(d.tipo) = 'PRINCIPAL' AS principal
                      FROM dimension_tech.depositos d
                      JOIN dimension_tech.sucursales s ON s.id = d.sucursal_id
                     WHERE d.activo AND upper(s.estado) IN ('ACTIVA','ACTIVO')
                       AND (?::uuid IS NULL OR s.id = ?)
                ), inbound AS (
                    SELECT c.sucursal_id, c.solicitud_compra_id, l.producto_id,
                           sum(greatest(0, l.cantidad_pedida - l.cantidad_cancelada - coalesce((
                               SELECT sum(rd.cantidad_recibida) FROM dimension_tech.compras_recepciones_detalles rd
                                WHERE rd.orden_compra_detalle_id = l.id), 0))) AS pendiente
                      FROM dimension_tech.ordenes_compra c
                      JOIN dimension_tech.ordenes_compra_detalles l ON l.orden_compra_id = c.id
                     WHERE c.estado NOT IN ('CANCELADA','ANULADA','RECIBIDA')
                       AND EXISTS (SELECT 1 FROM warehouses w WHERE w.sucursal_id = c.sucursal_id)
                     GROUP BY c.sucursal_id, c.solicitud_compra_id, l.producto_id
                ), demand AS (
                    SELECT r.producto_id, r.deposito_id, o.id AS orden_id, o.numero_orden,
                           concat_ws(' ', b.nombre, coalesce(m.nombre, e.fabricante_modelo_texto)) AS equipo,
                           sc.id AS solicitud, sc.estado, r.cantidad_requerida AS requerida,
                           r.cantidad_faltante AS necesidad, coalesce(i.pendiente, 0) AS en_camino, r.creado_en, r.id
                      FROM dimension_tech.orden_repuestos r
                      JOIN warehouses w ON w.id = r.deposito_id AND w.sucursal_id = r.sucursal_id
                      JOIN dimension_tech.ordenes o ON o.id = r.orden_id AND o.sucursal_id = w.sucursal_id
                      JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                      JOIN dimension_tech.equipos e ON e.id = o.equipo_id
                      JOIN dimension_tech.marcas b ON b.id = e.marca_id
                      LEFT JOIN dimension_tech.modelos m ON m.id = e.modelo_id
                      LEFT JOIN dimension_tech.solicitudes_compra sc ON sc.id = r.solicitud_compra_id
                      LEFT JOIN inbound i ON i.solicitud_compra_id = sc.id AND i.producto_id = r.producto_id
                     WHERE NOT eo.es_final AND r.cantidad_faltante > 0 AND r.estado <> 'CANCELADO'
                    UNION ALL
                    SELECT p.id, w.id, NULL, NULL, NULL, NULL, NULL, p.stock_minimo, p.stock_minimo,
                           coalesce(i.pendiente, 0), NULL, NULL
                      FROM dimension_tech.productos p
                      JOIN warehouses w ON (p.sucursal_id = w.sucursal_id OR p.sucursal_id IS NULL)
                      LEFT JOIN dimension_tech.inventario_existencias x ON x.producto_id = p.id AND x.deposito_id = w.id
                      LEFT JOIN inbound i ON i.sucursal_id = w.sucursal_id AND i.producto_id = p.id
                                         AND i.solicitud_compra_id IS NULL AND w.principal
                     WHERE p.stock_minimo > coalesce(x.cantidad_disponible, 0)
                       AND (x.producto_id IS NOT NULL OR (w.principal AND p.sucursal_id IS NOT NULL))
                ), allocation AS (
                    SELECT d.*, coalesce(x.cantidad_disponible, 0) AS disponible,
                           coalesce(sum(greatest(0, necesidad - en_camino)) OVER (
                               PARTITION BY d.producto_id, d.deposito_id ORDER BY d.creado_en NULLS LAST, d.id
                               ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING), 0) AS anterior
                      FROM demand d
                      LEFT JOIN dimension_tech.inventario_existencias x
                        ON x.producto_id = d.producto_id AND x.deposito_id = d.deposito_id
                )
                SELECT w.sucursal_id, w.sucursal, w.id, w.nombre, p.id, p.sku, p.nombre,
                       a.orden_id, a.numero_orden, a.equipo, a.solicitud, a.estado, a.requerida,
                       a.disponible, a.en_camino, greatest(0, a.necesidad - a.en_camino - greatest(0, a.disponible - a.anterior))
                  FROM allocation a
                  JOIN warehouses w ON w.id = a.deposito_id
                  JOIN dimension_tech.productos p ON p.id = a.producto_id
                 WHERE p.controla_stock AND lower(p.estado) = 'activo'
                   AND (p.sucursal_id IS NULL OR p.sucursal_id = w.sucursal_id)
                   AND a.necesidad > greatest(0, a.disponible - a.anterior)
                 ORDER BY a.creado_en NULLS LAST, w.sucursal, p.sku, w.nombre, a.id
                """, (rs, n) -> new Shortage(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getObject(3, UUID.class), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6),
                rs.getString(7), rs.getObject(8, UUID.class), rs.getString(9), rs.getString(10),
                rs.getObject(11, UUID.class), rs.getString(12), rs.getBigDecimal(13), rs.getBigDecimal(14),
                rs.getBigDecimal(15), rs.getBigDecimal(16)), scope, scope);
    }


    @GetMapping
    public ManagementReport summary(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(value = "branchId", required = false) UUID branchId) {
        branchId = auth.managementReportBranch(auth.authenticate(bearer(authorization)), branchId);
        Period current = checkedPeriod(from, to);
        String branchName = branchName(branchId);
        Totals totals = totals(current, branchId);
        Period previous = current.previous();
        Totals prior = totals(previous, branchId);
        List<StockAlert> alerts = stockAlerts(current, branchId);
        int lowStock = (int) alerts.stream().map(StockAlert::sku).distinct().count();

        return new ManagementReport(from, to, branchId, branchName,
                totals.orders().received(), totals.orders().closed(), totals.orders().open(), totals.orders().overdue(),
                totals.sales().stream().mapToLong(CurrencySales::operations).sum(), lowStock,
                totals.sales(), totals.purchases(), totals.treasury(), comparison(previous, totals, prior), alerts);
    }

    @GetMapping("/visuals")
    public DashboardVisuals visuals(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID branchId) {
        UUID scope = auth.managementReportBranch(auth.authenticate(bearer(authorization)), branchId);
        Period period = checkedPeriod(from, to);
        var revenue = jdbc.query("""
                SELECT (confirmado_en AT TIME ZONE 'America/Argentina/Buenos_Aires')::date AS dia, moneda, sum(total)
                  FROM dimension_tech.ventas
                 WHERE (?::uuid IS NULL OR sucursal_id = ?) AND confirmado_en >= ? AND confirmado_en < ?
                   AND anulada_en IS NULL
                   AND upper(estado) IN ('CONFIRMADA','PARCIALMENTE_PAGADA','PAGADA','DEVUELTA_PARCIAL','DEVUELTA_TOTAL')
                 GROUP BY 1, 2 ORDER BY 1, 2
                """, (rs, n) -> new RevenueDay(rs.getObject(1, LocalDate.class), rs.getString(2).trim(), rs.getBigDecimal(3)),
                scope, scope, period.start(), period.end());
        var states = jdbc.query("""
                SELECT e.nombre, count(*)
                  FROM dimension_tech.ordenes o JOIN dimension_tech.estados_orden e ON e.id = o.estado_orden_id
                 WHERE (?::uuid IS NULL OR o.sucursal_id = ?) AND o.fecha_recepcion >= ? AND o.fecha_recepcion < ?
                 GROUP BY e.id, e.nombre ORDER BY count(*) DESC, e.nombre
                """, (rs, n) -> new CountRow(rs.getString(1), rs.getLong(2)), scope, scope, period.start(), period.end());
        var branches = jdbc.query("""
                SELECT s.nombre, count(*)
                  FROM dimension_tech.ordenes o JOIN dimension_tech.sucursales s ON s.id = o.sucursal_id
                 WHERE (?::uuid IS NULL OR o.sucursal_id = ?) AND o.fecha_recepcion >= ? AND o.fecha_recepcion < ?
                 GROUP BY s.id, s.nombre ORDER BY count(*) DESC, s.nombre LIMIT 12
                """, (rs, n) -> new CountRow(rs.getString(1), rs.getLong(2)), scope, scope, period.start(), period.end());
        var technicians = jdbc.query("""
                SELECT concat_ws(' ', p.nombres, p.apellidos), count(DISTINCT i.id)
                  FROM dimension_tech.orden_intervenciones i
                  JOIN dimension_tech.ordenes o ON o.id = i.orden_id
                  JOIN dimension_tech.intervencion_participantes ip ON ip.intervencion_id = i.id
                  JOIN dimension_tech.empleados e ON e.id = ip.empleado_id
                  JOIN dimension_tech.personas p ON p.id = e.persona_id
                 WHERE (?::uuid IS NULL OR o.sucursal_id = ?) AND i.completada_en >= ? AND i.completada_en < ?
                   AND ip.asignado_en <= i.completada_en
                   AND (ip.desasignado_en IS NULL OR ip.desasignado_en >= i.completada_en)
                 GROUP BY e.id, p.nombres, p.apellidos ORDER BY count(DISTINCT i.id) DESC, 1 LIMIT 12
                """, (rs, n) -> new CountRow(rs.getString(1), rs.getLong(2)), scope, scope, period.start(), period.end());
        var balances = jdbc.query("""
                SELECT upper(c.tipo), c.moneda,
                       coalesce(sum(CASE m.sentido WHEN 'ingreso' THEN m.importe WHEN 'egreso' THEN -m.importe ELSE 0 END), 0)
                  FROM dimension_tech.tesoreria_cuentas c
                  LEFT JOIN dimension_tech.tesoreria_movimientos m ON m.cuenta_tesoreria_id = c.id AND m.moneda = c.moneda
                 WHERE c.activa AND (?::uuid IS NULL OR c.sucursal_id = ?)
                 GROUP BY 1, 2 ORDER BY 1, 2
                """, (rs, n) -> new BalanceRow(rs.getString(1), rs.getString(2).trim(), rs.getBigDecimal(3)), scope, scope);
        Long active = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden e ON e.id = o.estado_orden_id
                 WHERE NOT e.es_final AND (?::uuid IS NULL OR o.sucursal_id = ?)
                """, Long.class, scope, scope);
        Long delivered = jdbc.queryForObject("""
                SELECT count(DISTINCT h.orden_id) FROM dimension_tech.orden_estados_historial h
                  JOIN dimension_tech.ordenes o ON o.id = h.orden_id
                  JOIN dimension_tech.estados_orden e ON e.id = h.estado_nuevo_id
                 WHERE upper(e.codigo) = 'ENTREGADA' AND h.ocurrido_en >= ? AND h.ocurrido_en < ?
                   AND (?::uuid IS NULL OR o.sucursal_id = ?)
                """, Long.class, period.start(), period.end(), scope, scope);
        return new DashboardVisuals(revenue, states, branches, technicians, balances, active, delivered);
    }

    public record RevenueDay(LocalDate day, String currency, BigDecimal amount) {}
    public record CountRow(String label, long count) {}
    public record BalanceRow(String kind, String currency, BigDecimal amount) {}
    public record DashboardVisuals(List<RevenueDay> revenue, List<CountRow> states, List<CountRow> branches,
                                   List<CountRow> technicians, List<BalanceRow> balances, long ordersActive, long ordersDelivered) {}

    private Totals totals(Period period, UUID branchId) {
        Timestamp start = period.start();
        Timestamp end = period.end();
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
                   AND upper(v.estado) IN ('CONFIRMADA','PARCIALMENTE_PAGADA','PAGADA','DEVUELTA_PARCIAL','DEVUELTA_TOTAL')
                   AND v.anulada_en IS NULL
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

        return new Totals(orders, sales, purchases, treasury);
    }

    private String branchName(UUID branchId) {
        if (branchId == null) return "Todas las sucursales";
        return jdbc.query("SELECT nombre FROM dimension_tech.sucursales WHERE id = ?",
                        (rs, row) -> rs.getString("nombre"), branchId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "La sucursal indicada no existe"));
    }

    @GetMapping("/rankings")
    public Rankings rankings(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam("from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam("to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(value = "branchId", required = false) UUID branchId) {
        branchId = auth.managementReportBranch(auth.authenticate(bearer(authorization)), branchId);
        Period current = checkedPeriod(from, to);
        branchName(branchId);
        RankingData rankings = rankingData(current, branchId);
        Period previous = current.previous();
        RankingData prior = rankingData(previous, branchId);
        List<MetricChange> changes = new ArrayList<>();
        changes.add(change("Repuestos consumidos", null, units(rankings.consumption()), units(prior.consumption())));
        addCurrencyChanges(changes, "Ventas netas", totalsByCurrency(rankings.sales()), totalsByCurrency(prior.sales()),
                CurrencyRankingTotal::currency, CurrencyRankingTotal::amount);
        return new Rankings(rankings.consumption(), rankings.sales(), totalsByCurrency(rankings.sales()),
                new Comparison(previous.from(), previous.to(), changes));
    }

    private RankingData rankingData(Period period, UUID branchId) {
        Timestamp start = period.start();
        Timestamp end = period.end();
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
                    WHERE d.activo AND upper(d.tipo)='PRINCIPAL' AND (?::uuid IS NULL OR d.sucursal_id=?)
                    GROUP BY e.producto_id
                )
                SELECT p.sku, p.nombre, COALESCE(u.units,0) AS units,
                       COALESCE(s.available,0) AS available, p.stock_minimo
                FROM dimension_tech.productos p
                LEFT JOIN usage u ON u.producto_id=p.id
                LEFT JOIN stock s ON s.producto_id=p.id
                WHERE p.tipo_item='REPUESTO' AND (p.estado='activo' OR u.producto_id IS NOT NULL)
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
                WHERE ((p.tipo_item='PRODUCTO' AND p.estado='activo') OR t.producto_id IS NOT NULL)
                  AND (?::uuid IS NULL OR p.sucursal_id = ? OR s.producto_id IS NOT NULL OR t.producto_id IS NOT NULL)
                ORDER BY units DESC,p.sku,t.moneda
                """, (rs,n) -> new RankingRow(rs.getString("sku"),rs.getString("nombre"),
                    rs.getBigDecimal("units"),rs.getBigDecimal("available"),rs.getBigDecimal("stock_minimo"),
                    rs.getString("moneda"),rs.getBigDecimal("amount")),
                start,end,branchId,branchId,start,end,branchId,branchId,branchId,branchId,branchId,branchId);
        return new RankingData(consumption, sales);
    }

    private List<StockAlert> stockAlerts(Period period, UUID branchId) {
        return jdbc.query("""
                WITH relevant AS (
                    SELECT producto_id, deposito_id FROM dimension_tech.inventario_existencias
                    UNION ALL
                    SELECT p.id, d.id
                      FROM dimension_tech.productos p
                      JOIN dimension_tech.depositos d ON p.sucursal_id = d.sucursal_id AND upper(d.tipo) = 'PRINCIPAL'
                     WHERE p.controla_stock AND lower(p.estado) = 'activo'
                       AND NOT EXISTS (SELECT 1 FROM dimension_tech.inventario_existencias e
                                        WHERE e.producto_id = p.id AND e.deposito_id = d.id)
                ), balances AS (
                    SELECT p.id, p.sku, p.nombre, p.tipo_item, p.stock_minimo,
                           d.id AS deposito_id, d.nombre AS deposito, b.id AS sucursal_id, b.nombre AS sucursal,
                           COALESCE(e.cantidad_disponible, 0) AS disponible,
                           COALESCE(e.cantidad_reservada, 0) AS reservado
                      FROM relevant r
                      JOIN dimension_tech.depositos d ON d.id = r.deposito_id
                      JOIN dimension_tech.sucursales b ON b.id = d.sucursal_id
                      JOIN dimension_tech.productos p ON p.id = r.producto_id
                      LEFT JOIN dimension_tech.inventario_existencias e ON e.producto_id = p.id AND e.deposito_id = d.id
                     WHERE d.activo AND upper(b.estado) IN ('ACTIVA', 'ACTIVO')
                       AND (?::uuid IS NULL OR b.id = ?)
                       AND p.controla_stock AND lower(p.estado) = 'activo'
                       AND ((p.tipo_item = 'REPUESTO' AND upper(d.tipo) = 'PRINCIPAL')
                            OR (p.tipo_item = 'PRODUCTO' AND d.permite_venta))
                       AND (p.sucursal_id IS NULL OR p.sucursal_id = b.id)
                       AND (COALESCE(e.cantidad_disponible, 0) = 0
                            OR COALESCE(e.cantidad_disponible, 0) <= p.stock_minimo)
                ), demand AS (
                    SELECT m.producto_id, m.deposito_id, sum(m.cantidad) AS unidades
                      FROM dimension_tech.inventario_movimientos m
                      JOIN balances b ON b.id = m.producto_id AND b.deposito_id = m.deposito_id
                     WHERE b.tipo_item = 'REPUESTO' AND m.orden_id IS NOT NULL
                       AND m.tipo_movimiento IN ('consumo_reparacion', 'consumo_custodia')
                       AND m.confirmado_en >= ? AND m.confirmado_en < ?
                     GROUP BY m.producto_id, m.deposito_id
                    UNION ALL
                    SELECT l.producto_id, l.deposito_id, sum(l.cantidad)
                      FROM dimension_tech.ventas_detalles l
                      JOIN dimension_tech.ventas v ON v.id = l.venta_id
                      JOIN balances b ON b.id = l.producto_id AND b.deposito_id = l.deposito_id
                     WHERE b.tipo_item = 'PRODUCTO' AND v.anulada_en IS NULL
                       AND upper(v.estado) IN ('CONFIRMADA','PARCIALMENTE_PAGADA','PAGADA','DEVUELTA_PARCIAL','DEVUELTA_TOTAL')
                       AND v.confirmado_en >= ? AND v.confirmado_en < ?
                     GROUP BY l.producto_id, l.deposito_id
                    UNION ALL
                    SELECT l.producto_id, l.deposito_id, -sum(dl.cantidad)
                      FROM dimension_tech.ventas_devoluciones_detalles dl
                      JOIN dimension_tech.ventas_devoluciones dv ON dv.id = dl.devolucion_id
                      JOIN dimension_tech.ventas_detalles l ON l.id = dl.venta_detalle_id
                      JOIN dimension_tech.ventas v ON v.id = dv.venta_id
                      JOIN balances b ON b.id = l.producto_id AND b.deposito_id = l.deposito_id
                     WHERE b.tipo_item = 'PRODUCTO' AND v.anulada_en IS NULL AND upper(dv.estado) = 'EJECUTADA'
                       AND dv.ejecutada_en >= ? AND dv.ejecutada_en < ?
                     GROUP BY l.producto_id, l.deposito_id
                ), movement AS (
                    SELECT producto_id, deposito_id, sum(unidades) AS unidades
                      FROM demand GROUP BY producto_id, deposito_id
                )
                SELECT b.*, COALESCE(m.unidades, 0) AS movimiento,
                       GREATEST(0, b.stock_minimo - b.disponible) AS faltante
                  FROM balances b
                  LEFT JOIN movement m ON m.producto_id = b.id AND m.deposito_id = b.deposito_id
                 ORDER BY (b.disponible <= 0) DESC, faltante DESC, movimiento DESC, b.sku, b.sucursal_id, b.deposito_id
                """, (rs, row) -> new StockAlert(rs.getString("sku"), rs.getString("nombre"), rs.getString("tipo_item"),
                rs.getObject("sucursal_id", UUID.class), rs.getString("sucursal"),
                rs.getObject("deposito_id", UUID.class), rs.getString("deposito"), rs.getBigDecimal("disponible"),
                rs.getBigDecimal("stock_minimo"), rs.getBigDecimal("reservado"), rs.getBigDecimal("movimiento"),
                rs.getBigDecimal("faltante")), branchId, branchId,
                period.start(), period.end(), period.start(), period.end(), period.start(), period.end());
    }

    private static Comparison comparison(Period previous, Totals now, Totals prior) {
        List<MetricChange> changes = new ArrayList<>();
        changes.add(change("Órdenes ingresadas", null, BigDecimal.valueOf(now.orders().received()),
                BigDecimal.valueOf(prior.orders().received())));
        changes.add(change("Operaciones de venta", null, BigDecimal.valueOf(now.sales().stream().mapToLong(CurrencySales::operations).sum()),
                BigDecimal.valueOf(prior.sales().stream().mapToLong(CurrencySales::operations).sum())));
        addCurrencyChanges(changes, "Facturación", now.sales(), prior.sales(), CurrencySales::currency, CurrencySales::revenue);
        addCurrencyChanges(changes, "Compras emitidas", now.purchases(), prior.purchases(),
                CurrencyPurchases::currency, CurrencyPurchases::issuedTotal);
        addCurrencyChanges(changes, "Flujo neto de tesorería", now.treasury(), prior.treasury(),
                CurrencyTreasury::currency, CurrencyTreasury::net);
        return new Comparison(previous.from(), previous.to(), changes);
    }

    private static <T> void addCurrencyChanges(List<MetricChange> result, String metric, List<T> now, List<T> prior,
            Function<T, String> currency, Function<T, BigDecimal> value) {
        Map<String, BigDecimal> current = now.stream().collect(Collectors.toMap(currency, value));
        Map<String, BigDecimal> previous = prior.stream().collect(Collectors.toMap(currency, value));
        var currencies = new TreeSet<>(current.keySet());
        currencies.addAll(previous.keySet());
        for (String code : currencies) {
            result.add(change(metric, code, current.getOrDefault(code, BigDecimal.ZERO),
                    previous.getOrDefault(code, BigDecimal.ZERO)));
        }
    }

    private static BigDecimal units(List<RankingRow> rows) {
        return rows.stream().map(RankingRow::units).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static MetricChange change(String metric, String currency, BigDecimal current, BigDecimal previous) {
        BigDecimal delta = current.subtract(previous);
        BigDecimal percent = previous.signum() == 0
                ? (current.signum() == 0 ? BigDecimal.ZERO : null)
                : delta.movePointRight(2).divide(previous.abs(), 2, RoundingMode.HALF_UP);
        return new MetricChange(metric, currency, current, previous, delta, percent);
    }

    private static Period checkedPeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from) || ChronoUnit.DAYS.between(from, to) > 366) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El período debe ser válido y no puede superar 367 días");
        }
        return new Period(from, to);
    }

    record Period(LocalDate from, LocalDate to) {
        Timestamp start() { return Timestamp.from(from.atStartOfDay(BUSINESS_ZONE).toInstant()); }
        Timestamp end() { return Timestamp.from(to.plusDays(1).atStartOfDay(BUSINESS_ZONE).toInstant()); }

        Period previous() {
            if (from.getDayOfMonth() == 1 && from.withDayOfMonth(1).equals(to.withDayOfMonth(1))) {
                LocalDate start = from.minusMonths(1);
                LocalDate end = to.getDayOfMonth() == to.lengthOfMonth()
                        ? from.minusDays(1) : start.withDayOfMonth(Math.min(to.getDayOfMonth(), start.lengthOfMonth()));
                return new Period(start, end);
            }
            return new Period(from.minusDays(ChronoUnit.DAYS.between(from, to) + 1), from.minusDays(1));
        }
    }

    private record Totals(OrderTotals orders, List<CurrencySales> sales, List<CurrencyPurchases> purchases,
                          List<CurrencyTreasury> treasury) {}
    private record RankingData(List<RankingRow> consumption, List<RankingRow> sales) {}
    public record StockAlert(String sku, String name, String itemType, UUID branchId, String branchName,
                             UUID depotId, String depotName, BigDecimal available, BigDecimal minimum,
                             BigDecimal reserved, BigDecimal movement, BigDecimal suggestedQuantity) {}
    public record MetricChange(String metric, String currency, BigDecimal current, BigDecimal previous,
                               BigDecimal delta, BigDecimal percent) {}
    public record Comparison(LocalDate from, LocalDate to, List<MetricChange> metrics) {}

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
                           List<CurrencyRankingTotal> salesTotalsByCurrency, Comparison comparison) {}

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).headers(error.getHeaders())
                .body(Map.of("message", error.getReason() == null ? "No se pudo consultar el panel gerencial" : error.getReason()));
    }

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
                                   List<CurrencyTreasury> treasuryByCurrency,
                                   Comparison comparison, List<StockAlert> stockAlerts) {}
}
