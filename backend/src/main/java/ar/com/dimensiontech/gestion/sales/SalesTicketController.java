package ar.com.dimensiontech.gestion.sales;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/sales")
public class SalesTicketController {
    private static final int PAGE_SIZE = 30;
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public SalesTicketController(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @GetMapping("/by-number")
    public Map<String, UUID> saleByNumber(@RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId, @RequestParam String number) {
        auth.requirePermission(actor(authorization), "ventas.ver", branchId);
        return jdbc.query("""
                SELECT id FROM dimension_tech.ventas WHERE sucursal_id = ? AND numero_venta = upper(?)
                """, (rs, n) -> Map.of("id", rs.getObject(1, UUID.class)), branchId, number.strip())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No existe una venta con ese número en la sucursal"));
    }

    @GetMapping("/today")
    public DaySales today(@RequestHeader(value = "Authorization", required = false) String authorization,
                          @RequestParam UUID branchId, @RequestParam(defaultValue = "0") int page) {
        auth.requirePermission(actor(authorization), "ventas.ver", branchId);
        if (page < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Página inválida");
        var rows = jdbc.query("""
                SELECT v.id, v.numero_venta, v.estado, v.total, v.moneda, v.confirmado_en,
                       coalesce(o.razon_social, nullif(concat_ws(' ', p.nombres, p.apellidos), ''), 'Consumidor Final') AS cliente
                  FROM dimension_tech.ventas v
                  JOIN dimension_tech.sucursales s ON s.id = v.sucursal_id
                  LEFT JOIN dimension_tech.clientes c ON c.id = v.cliente_id
                  LEFT JOIN dimension_tech.personas p ON p.id = c.persona_id
                  LEFT JOIN dimension_tech.organizaciones o ON o.id = c.organizacion_id
                  CROSS JOIN LATERAL (SELECT (now() AT TIME ZONE s.zona_horaria)::date AS fecha) d
                 WHERE v.sucursal_id = ? AND v.confirmado_en >= (d.fecha::timestamp AT TIME ZONE s.zona_horaria)
                   AND v.confirmado_en < ((d.fecha + 1)::timestamp AT TIME ZONE s.zona_horaria)
                 ORDER BY v.confirmado_en DESC, v.id LIMIT ? OFFSET ?
                """, (rs, n) -> new DaySale(rs.getObject("id", UUID.class), rs.getString("numero_venta"),
                rs.getString("estado"), rs.getBigDecimal("total"), rs.getString("moneda"),
                rs.getTimestamp("confirmado_en").toInstant(), rs.getString("cliente")), branchId, PAGE_SIZE + 1, (long) page * PAGE_SIZE);
        return new DaySales(rows.stream().limit(PAGE_SIZE).toList(), rows.size() > PAGE_SIZE);
    }

    @GetMapping("/{saleId}/ticket")
    public Ticket ticket(@RequestHeader(value = "Authorization", required = false) String authorization,
                         @PathVariable UUID saleId) {
        var actor = actor(authorization);
        var branch = jdbc.query("SELECT sucursal_id FROM dimension_tech.ventas WHERE id = ?",
                (rs, n) -> rs.getObject(1, UUID.class), saleId).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Venta no encontrada"));
        var permissions = auth.effectivePermissions(actor, branch);
        if (!permissions.contains("ventas.ver") && !permissions.contains("ventas.crear")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tenés permiso para consultar el comprobante");
        }
        var header = jdbc.query("""
                SELECT v.numero_venta, v.estado, v.total, v.moneda, v.confirmado_en, s.zona_horaria,
                       s.nombre AS sucursal, s.direccion_linea, s.telefono,
                       b.commercial_name, b.legal_name, b.company_cuit, b.receipt_footer,
                       coalesce(o.razon_social, nullif(concat_ws(' ', p.nombres, p.apellidos), ''), 'Consumidor Final') AS cliente
                  FROM dimension_tech.ventas v JOIN dimension_tech.sucursales s ON s.id = v.sucursal_id
                  LEFT JOIN dimension_tech.company_branding b ON b.id = 1
                  LEFT JOIN dimension_tech.clientes c ON c.id = v.cliente_id
                  LEFT JOIN dimension_tech.personas p ON p.id = c.persona_id
                  LEFT JOIN dimension_tech.organizaciones o ON o.id = c.organizacion_id
                 WHERE v.id = ? AND v.confirmado_en IS NOT NULL
                """, (rs, n) -> new TicketHeader(rs.getString("numero_venta"), rs.getString("estado"),
                rs.getBigDecimal("total"), rs.getString("moneda"), rs.getTimestamp("confirmado_en").toInstant(),
                rs.getString("zona_horaria"), rs.getString("cliente"), rs.getString("sucursal"),
                rs.getString("direccion_linea"), rs.getString("telefono"), rs.getString("commercial_name"),
                rs.getString("legal_name"), rs.getString("company_cuit"), rs.getString("receipt_footer")), saleId)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "El comprobante estará disponible cuando se confirme el cobro"));
        var lines = jdbc.query("""
                SELECT coalesce(d.descripcion_ticket, concat_ws(' ', d.descripcion_snapshot,
                                nullif(m.nombre, ''), nullif(p.modelo_producto, ''), nullif(p.color_producto, ''))),
                       d.sku_snapshot, d.cantidad, d.precio_unitario, d.subtotal
                  FROM dimension_tech.ventas_detalles d
                  LEFT JOIN dimension_tech.productos p ON p.id = d.producto_id
                  LEFT JOIN dimension_tech.marcas_productos m ON m.id = p.marca_producto_id
                 WHERE d.venta_id = ? ORDER BY d.id
                """, (rs, n) -> new Line(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4),
                rs.getBigDecimal(5)), saleId);
        var payments = jdbc.query("""
                SELECT coalesce(m.nombre, 'Cobro confirmado') AS medio, sum(p.importe_aplicado_documento) AS importe
                  FROM dimension_tech.documentos_cuenta_corriente d
                  JOIN dimension_tech.pagos_aplicaciones p ON p.documento_cuenta_corriente_id = d.id
                  JOIN dimension_tech.operaciones_pago op ON op.id = p.operacion_pago_id
                  LEFT JOIN dimension_tech.medios_pago m ON m.id = op.medio_pago_id
                 WHERE d.venta_id = ? AND lower(d.tipo) = 'deuda_cliente' AND p.reversa_de_id IS NULL
                   AND p.importe_aplicado_documento > 0 AND op.confirmado_en IS NOT NULL
                 GROUP BY 1
                UNION ALL
                SELECT 'Saldo a favor', sum(dc.importe)
                  FROM dimension_tech.documentos_cuenta_corriente d
                  JOIN dimension_tech.documentos_compensaciones dc ON dc.documento_deuda_id = d.id
                 WHERE d.venta_id = ? AND lower(d.tipo) = 'deuda_cliente'
                HAVING count(*) > 0
                ORDER BY 1
                """, (rs, n) -> new Payment(rs.getString(1), rs.getBigDecimal(2)), saleId, saleId);
        var fiscal = jdbc.query("""
                SELECT f.tipo_comprobante, f.numero_comprobante, f.cae, f.cae_vencimiento,
                       f.fecha_emision, pv.numero_punto_venta, cfg.cuit_emisor, cfg.ambiente
                  FROM dimension_tech.comprobantes_fiscales f
                  JOIN dimension_tech.puntos_venta_fiscales pv ON pv.id = f.punto_venta_fiscal_id
                  JOIN dimension_tech.configuracion_fiscal cfg ON cfg.id = f.configuracion_fiscal_id
                 WHERE f.venta_id = ? AND upper(f.estado) = 'AUTORIZADO' AND f.cae IS NOT NULL
                   AND f.numero_comprobante IS NOT NULL AND f.tipo_comprobante IN ('1','6','11','51')
                 ORDER BY f.autorizado_en DESC NULLS LAST, f.id LIMIT 1
                """, (rs, n) -> new Fiscal(rs.getString(1), rs.getLong(2), rs.getString(3),
                rs.getObject(4, LocalDate.class), rs.getObject(5, LocalDate.class), rs.getInt(6),
                rs.getString(7), rs.getString(8)), saleId).stream().findFirst().orElse(null);
        return new Ticket(header, lines, payments, fiscal);
    }

    private AuthService.SessionUser actor(String authorization) {
        return auth.authenticate(authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7).trim() : null);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).headers(ex.getHeaders())
                .body(Map.of("message", ex.getReason() == null ? "No se pudo consultar la venta" : ex.getReason()));
    }

    public record DaySale(UUID id, String number, String state, BigDecimal total, String currency, Instant confirmedAt,
                          String customer) {}
    public record DaySales(List<DaySale> sales, boolean hasNext) {}
    public record TicketHeader(String number, String state, BigDecimal total, String currency, Instant confirmedAt,
                               String timeZone, String customer, String branch, String address, String phone,
                               String commercialName, String legalName, String cuit, String footer) {}
    public record Line(String description, String sku, BigDecimal quantity, BigDecimal unitPrice, BigDecimal subtotal) {}
    public record Payment(String name, BigDecimal amount) {}
    public record Fiscal(String type, long number, String cae, LocalDate expiresOn, LocalDate issuedOn,
                         int pointOfSale, String issuerCuit, String environment) {}
    public record Ticket(TicketHeader header, List<Line> lines, List<Payment> payments, Fiscal fiscal) {}
}
