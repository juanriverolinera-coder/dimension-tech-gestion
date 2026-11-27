package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.auth.AuthService;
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
    private final ArcaFiscalCatalogService catalogs;
    private final ArcaFiscalIssuanceService issuance;

    public ArcaFiscalController(AuthService auth, ArcaFiscalCatalogService catalogs,
            ArcaFiscalIssuanceService issuance) {
        this.auth = auth;
        this.catalogs = catalogs;
        this.issuance = issuance;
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

    @PostMapping("/fiscal-issuances")
    @ResponseStatus(HttpStatus.OK)
    public ArcaFiscalIssuanceService.IssuanceResult issue(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody ArcaFiscalIssuanceService.EmissionCommand command) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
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
    public ArcaFiscalIssuanceService.IssuanceResult result(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID documentId) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        return issuance.get(documentId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }
}
