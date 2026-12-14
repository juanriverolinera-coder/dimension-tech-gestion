package ar.com.dimensiontech.gestion.sales;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.integrations.arca.ArcaFiscalIssuanceService;
import ar.com.dimensiontech.gestion.integrations.arca.ArcaGateway;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/sales")
public class SaleInvoiceController {
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final ArcaFiscalIssuanceService fiscal;
    private final TransactionTemplate transaction;

    public SaleInvoiceController(JdbcTemplate jdbc, AuthService auth, ArcaFiscalIssuanceService fiscal,
            PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.fiscal = fiscal;
        this.transaction = new TransactionTemplate(transactions);
    }

    @GetMapping("/invoice-availability")
    public Map<String, Object> availability(@RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId) {
        auth.requirePermission(actor(authorization), "ventas.crear", branchId);
        var installation = settings(branchId, false);
        return installation == null ? Map.of("enabled", false)
                : Map.of("enabled", true, "environment", installation.environment());
    }

    @PostMapping("/{saleId}/invoice")
    public ArcaFiscalIssuanceService.IssuanceResult issue(
            @RequestHeader(value = "Authorization", required = false) String authorization, @PathVariable UUID saleId,
            @Valid @RequestBody Invoice input) {
        var actor = actor(authorization);
        var sale = jdbc.query("""
                SELECT v.sucursal_id, v.total, v.moneda, (v.confirmado_en AT TIME ZONE s.zona_horaria)::date
                  FROM dimension_tech.ventas v JOIN dimension_tech.sucursales s ON s.id = v.sucursal_id
                 WHERE v.id = ? AND v.confirmado_en IS NOT NULL AND upper(v.estado) = 'CONFIRMADA'
                """, (rs, row) -> new ConfirmedSale(rs.getObject(1, UUID.class), rs.getBigDecimal(2),
                rs.getString(3).strip(), rs.getObject(4, LocalDate.class)), saleId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "La venta no está confirmada"));
        auth.requirePermission(actor, "ventas.crear", sale.branch());
        if (!"ARS".equals(sale.currency()) || sale.total().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La facturación de mostrador requiere una venta con importe positivo en pesos");
        }
        boolean existingInvoice = Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.comprobantes_fiscales
                 WHERE venta_id = ? AND tipo_comprobante IN ('1', '6', '11', '51')
                   AND upper(estado) = 'AUTORIZADO' AND clave_idempotencia IS DISTINCT FROM ?)
                """, Boolean.class, saleId, "mostrador-" + saleId));
        if (existingInvoice) throw new ResponseStatusException(HttpStatus.CONFLICT, "La venta ya tiene una factura autorizada");

        var point = transaction.execute(status -> preparePoint(sale.branch(), actor.userId()));
        if (point == null) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "ARCA aún no está habilitado en Configuración para emitir facturas");

        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.comprobantes_fiscales
                 WHERE venta_id = ? AND clave_idempotencia = ? AND configuracion_fiscal_id <> ?)
                """, Boolean.class, saleId, "mostrador-" + saleId, point.configurationId()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La venta ya tiene una solicitud fiscal en otra configuración. Consultá ese comprobante en Configuración");
        }

        Vat rate = "C".equals(input.type()) ? null : Vat.of(input.vatId());
        var voucher = voucher(sale, point, saleId, input, rate);
        // One immutable fiscal request per sale. The existing service reserves and recovers the CAE.
        return fiscal.issue(new ArcaFiscalIssuanceService.EmissionCommand(point.configurationId(), point.id(),
                point.number(), voucher.idempotencyReference(), voucher, saleId));
    }

    static ArcaGateway.AuthorizeVoucher voucher(ConfirmedSale sale, FiscalPoint point, UUID saleId,
            Invoice input, Vat rate) {
        String document = input.documentNumber();
        boolean validDocument = switch (input.documentType()) {
            case "80" -> document.matches("[0-9]{11}");
            case "96" -> document.matches("[0-9]{7,8}");
            case "99" -> document.equals("0") && input.receiverVatCondition() == 5;
            default -> false;
        };
        if (!validDocument || ("A".equals(input.type()) && !"80".equals(input.documentType()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresá un documento válido para el receptor de la factura");
        }
        BigDecimal net = rate == null ? sale.total() : sale.total().divide(
                BigDecimal.ONE.add(rate.percentage().movePointLeft(2)), 2, RoundingMode.HALF_UP);
        BigDecimal tax = sale.total().subtract(net);
        var lines = rate == null ? List.<ArcaGateway.VoucherLine>of()
                : List.of(new ArcaGateway.VoucherLine("Mercadería", BigDecimal.ONE, net, net, tax, rate.id()));
        int code = switch (input.type()) {
            case "A" -> 1;
            case "B" -> 6;
            case "C" -> 11;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleccioná Factura A, B o C");
        };
        var voucher = new ArcaGateway.AuthorizeVoucher("mostrador-" + saleId, 1, point.number(), code, 0, sale.date(),
                "PES", BigDecimal.ONE, input.type(), Integer.toString(input.receiverVatCondition()),
                input.documentType(), document, net, ZERO, ZERO, tax, ZERO, sale.total(), lines);
        ArcaFiscalIssuanceService.validateBuyer(voucher);
        return voucher;
    }

    private FiscalPoint preparePoint(UUID branchId, UUID actorId) {
        var settings = settings(branchId, true);
        if (settings == null) return null;
        var configurations = jdbc.query("""
                SELECT id FROM dimension_tech.configuracion_fiscal
                 WHERE organizacion_id = ? AND cuit_emisor = ?
                   AND (CASE WHEN lower(ambiente) IN ('produccion','production','prod') THEN 'PRODUCCION' ELSE 'HOMOLOGACION' END) = ?
                   AND upper(estado) IN ('ACTIVA','ACTIVO','HABILITADA')
                   AND current_date BETWEEN vigente_desde AND coalesce(vigente_hasta, 'infinity'::date)
                """, (rs, row) -> rs.getObject(1, UUID.class), settings.organization(), settings.cuit(), settings.environment());
        if (configurations.size() > 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Hay más de una configuración fiscal vigente para el comercio");
        UUID configuration = configurations.isEmpty() ? jdbc.queryForObject("""
                INSERT INTO dimension_tech.configuracion_fiscal
                    (organizacion_id, cuit_emisor, regimen, ambiente, moneda_base, vigente_desde,
                     estado, configurada_por, creada_en)
                VALUES (?, ?, 'GENERAL', ?, 'ARS', current_date, 'ACTIVA', ?, now())
                RETURNING id
                """, UUID.class, settings.organization(), settings.cuit(), settings.environment(), actorId) : configurations.getFirst();
        var points = jdbc.query("""
                SELECT id FROM dimension_tech.puntos_venta_fiscales
                 WHERE configuracion_fiscal_id = ? AND numero_punto_venta = ?
                   AND (CASE WHEN lower(ambiente) IN ('produccion','production','prod') THEN 'PRODUCCION' ELSE 'HOMOLOGACION' END) = ? AND activo
                   AND current_date BETWEEN vigente_desde AND coalesce(vigente_hasta, 'infinity'::date)
                """, (rs, row) -> rs.getObject(1, UUID.class), configuration, settings.point(), settings.environment());
        if (points.size() > 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Hay más de un punto de venta fiscal vigente con el número configurado");
        UUID point = points.isEmpty() ? jdbc.queryForObject("""
                INSERT INTO dimension_tech.puntos_venta_fiscales
                    (configuracion_fiscal_id, numero_punto_venta, modalidad, ambiente, vigente_desde, activo)
                VALUES (?, ?, 'CAE', ?, current_date, true) RETURNING id
                """, UUID.class, configuration, settings.point(), settings.environment()) : points.getFirst();
        return new FiscalPoint(configuration, point, settings.point());
    }

    private Installation settings(UUID branchId, boolean lock) {
        String query = """
                SELECT s.organizacion_id, i.cuit_emisor, i.punto_venta, i.ambiente
                  FROM dimension_tech.arca_instalacion_configuracion i
                  JOIN dimension_tech.sucursales s ON s.id = ?
                  JOIN dimension_tech.organizaciones o ON o.id = s.organizacion_id
                 WHERE i.id = 1 AND i.cuit_emisor IS NOT NULL AND i.punto_venta IS NOT NULL
                   AND (o.cuit IS NULL OR o.cuit = i.cuit_emisor)
                   AND (o.cuit = i.cuit_emisor OR NOT EXISTS (
                        SELECT 1 FROM dimension_tech.sucursales otra
                         WHERE otra.organizacion_id <> s.organizacion_id
                   ))
                """;
        var installation = jdbc.query(query + (lock ? " FOR UPDATE OF i" : ""),
                (rs, row) -> new Installation(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3), rs.getString(4)), branchId)
                .stream().findFirst().orElse(null);
        return installation != null && fiscal.installationReady(installation.point()) ? installation : null;
    }

    private AuthService.SessionUser actor(String authorization) {
        return auth.authenticate(authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null);
    }

    public record Invoice(@NotNull @Pattern(regexp = "[ABC]") String type,
                          @NotNull @Pattern(regexp = "80|96|99") String documentType,
                          @NotNull @Pattern(regexp = "[0-9]{1,11}") String documentNumber,
                          @jakarta.validation.constraints.Min(1) int receiverVatCondition, Integer vatId) {}
    record ConfirmedSale(UUID branch, BigDecimal total, String currency, LocalDate date) {}
    private record Installation(UUID organization, String cuit, int point, String environment) {}
    record FiscalPoint(UUID configurationId, UUID id, int number) {}
    record Vat(int id, BigDecimal percentage) {
        static Vat of(Integer id) {
            String percentage = id == null ? null : Map.of(3, "0", 4, "10.5", 5, "21", 6, "27", 8, "5", 9, "2.5").get(id);
            if (percentage == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleccioná la alícuota de IVA");
            return new Vat(id, new BigDecimal(percentage));
        }
    }
}
