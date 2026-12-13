package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.auth.AuthService;
import org.springframework.jdbc.core.JdbcTemplate;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Administrator-only ARCA sandbox catalogs and fiscal issuance/recovery operations. */
@RestController
@RequestMapping("/api/v1/arca")
public class ArcaFiscalController {
    private final AuthService auth;
    private final JdbcTemplate jdbc;
    private final ArcaFiscalCatalogService catalogs;
    private final ArcaFiscalIssuanceService issuance;

    public ArcaFiscalController(AuthService auth, JdbcTemplate jdbc, ArcaFiscalCatalogService catalogs,
            ArcaFiscalIssuanceService issuance) {
        this.auth = auth;
        this.jdbc = jdbc;
        this.catalogs = catalogs;
        this.issuance = issuance;
    }

    @GetMapping("/fiscal-configurations")
    public List<FiscalPointOption> fiscalConfigurations(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        return jdbc.query("""
                SELECT cf.id AS configuration_id, cf.ambiente AS configuration_environment,
                       cf.estado AS configuration_state, pv.id AS fiscal_point_id,
                       pv.numero_punto_venta, pv.ambiente AS point_environment, pv.activo
                  FROM dimension_tech.configuracion_fiscal cf
                  JOIN dimension_tech.puntos_venta_fiscales pv
                    ON pv.configuracion_fiscal_id = cf.id
                  JOIN dimension_tech.arca_instalacion_configuracion i ON i.id = 1 AND i.cuit_emisor = cf.cuit_emisor
                 WHERE (CASE WHEN lower(cf.ambiente) IN ('produccion','production','prod') THEN 'PRODUCCION' ELSE 'HOMOLOGACION' END) = i.ambiente
                   AND (CASE WHEN lower(pv.ambiente) IN ('produccion','production','prod') THEN 'PRODUCCION' ELSE 'HOMOLOGACION' END) = i.ambiente
                   AND upper(cf.estado) IN ('ACTIVA','ACTIVO','HABILITADA')
                   AND pv.activo = true
                   AND cf.vigente_desde <= current_date
                   AND (cf.vigente_hasta IS NULL OR cf.vigente_hasta >= current_date)
                   AND pv.vigente_desde <= current_date
                   AND (pv.vigente_hasta IS NULL OR pv.vigente_hasta >= current_date)
                 ORDER BY pv.numero_punto_venta, cf.id
                """, (rs, n) -> new FiscalPointOption(
                rs.getObject("configuration_id", UUID.class), rs.getString("configuration_environment"),
                rs.getString("configuration_state"), rs.getObject("fiscal_point_id", UUID.class),
                rs.getInt("numero_punto_venta"), rs.getString("point_environment"), rs.getBoolean("activo")));
    }

    @GetMapping("/catalogs/iva-rates")
    public List<ArcaGateway.FiscalCatalogEntry> vatRates(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        return catalogs.vatRates();
    }

    @GetMapping("/catalogs/tax-types")
    public List<ArcaGateway.FiscalCatalogEntry> taxTypes(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        return catalogs.taxTypes();
    }

    @GetMapping("/catalogs/receiver-vat-conditions")
    public List<ArcaGateway.FiscalCatalogEntry> receiverVatConditions(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false) String voucherClass) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        return catalogs.receiverVatConditions(voucherClass);
    }

    @GetMapping("/fiscal-issuances")
    public List<FiscalReference> search(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(defaultValue = "") String reference) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        String term = reference.strip().toUpperCase(java.util.Locale.ROOT);
        if (term.length() > 40) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Ingresá un número de venta, comprobante o CAE válido");
        }
        var voucher = java.util.regex.Pattern.compile("([0-9]{1,5})-([0-9]{1,8})").matcher(term);
        boolean numbered = voucher.matches();
        return jdbc.query("""
                SELECT f.id, v.numero_venta, pv.numero_punto_venta, f.numero_comprobante, f.cae,
                       f.tipo_comprobante, f.estado, cfg.ambiente
                  FROM dimension_tech.comprobantes_fiscales f
                  JOIN dimension_tech.puntos_venta_fiscales pv ON pv.id = f.punto_venta_fiscal_id
                  JOIN dimension_tech.configuracion_fiscal cfg ON cfg.id = f.configuracion_fiscal_id
                  LEFT JOIN dimension_tech.ventas v ON v.id = f.venta_id
                 WHERE ? = '' OR upper(v.numero_venta) = ? OR f.cae = ?
                    OR (pv.numero_punto_venta = ? AND f.numero_comprobante = ?)
                 ORDER BY f.creado_en DESC, f.id DESC
                 LIMIT 25
                """, (rs, row) -> new FiscalReference(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getInt(3), rs.getObject(4, Long.class), rs.getString(5), rs.getString(6), rs.getString(7),
                rs.getString(8)), term, term, term,
                numbered ? Integer.parseInt(voucher.group(1)) : -1,
                numbered ? Long.parseLong(voucher.group(2)) : -1L);
    }

    public record FiscalReference(UUID id, String saleNumber, int pointOfSale, Long voucherNumber,
                                  String cae, String voucherType, String status, String environment) {}

    @PostMapping("/fiscal-issuances")
    @ResponseStatus(HttpStatus.OK)
    public ArcaFiscalIssuanceService.IssuanceResult issue(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody ArcaFiscalIssuanceService.EmissionCommand command) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        if (command.saleId() != null || (command.idempotencyKey() != null && command.idempotencyKey().startsWith("mostrador-"))) {
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Emití las facturas asociadas desde la venta");
        }
        return issuance.issue(command);
    }

    @PostMapping("/fiscal-issuances/{documentId}/recover")
    public ArcaFiscalIssuanceService.IssuanceResult recover(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID documentId) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        return issuance.recover(documentId);
    }

    @GetMapping("/fiscal-issuances/{documentId}")
    public ArcaFiscalIssuanceService.FiscalDocumentDetail result(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID documentId) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        return issuance.detail(documentId);
    }

    public record FiscalPointOption(UUID configurationId, String configurationEnvironment,
            String configurationState, UUID fiscalPointId, int pointOfSale,
            String pointEnvironment, boolean active) {}

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }
}
