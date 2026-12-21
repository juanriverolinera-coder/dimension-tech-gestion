package ar.com.dimensiontech.gestion.budgets;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class TariffController {
    private final TariffService tariffs;
    private final AuthService auth;

    public TariffController(TariffService tariffs, AuthService auth) {
        this.tariffs = tariffs;
        this.auth = auth;
    }

    @GetMapping("/tariffs/catalog")
    public List<TariffService.TariffView> administration(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return tariffs.administration(auth.authenticate(bearer(authorization)));
    }

    @PutMapping("/tariffs/catalog/prices")
    public List<TariffService.TariffView> savePrices(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody List<TariffService.PriceChange> changes) {
        return tariffs.savePrices(auth.authenticate(bearer(authorization)), changes);
    }

    @PostMapping("/tariffs/catalog/initialize")
    public List<TariffService.TariffView> initializeCatalog(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return tariffs.initializeCatalog(auth.authenticate(bearer(authorization)));
    }

    @GetMapping("/branches/{branchId}/tariffs")
    public List<TariffService.TariffView> listCatalog(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID branchId) {
        return tariffs.listCatalog(auth.authenticate(bearer(authorization)), branchId);
    }

    @GetMapping("/tariffs/{tariffId}/versions")
    public List<TariffService.TariffVersionView> listVersions(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID tariffId) {
        return tariffs.listVersions(auth.authenticate(bearer(authorization)), tariffId);
    }

    @PostMapping("/tariffs/{tariffId}/versions")
    @ResponseStatus(HttpStatus.CREATED)
    public TariffService.TariffVersionView createVersion(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID tariffId, @Valid @RequestBody CreateTariffVersionRequest request) {
        List<TariffService.TariffDetailInput> details = request.details().stream()
                .map(d -> new TariffService.TariffDetailInput(d.workCode(), d.description(),
                        d.equipmentTypeId(), d.brandId(), d.modelId(), d.amount())).toList();
        return tariffs.createVersion(auth.authenticate(bearer(authorization)), tariffId,
                new TariffService.CreateTariffVersion(request.currency(), request.formulaType(),
                        request.effectiveFrom(), request.reason(), details));
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreateTariffVersionRequest(
            @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String currency,
            @Pattern(regexp = "IMPORTE_DIRECTO") String formulaType,
            Instant effectiveFrom, @Size(max = 500) String reason,
            @NotEmpty List<@Valid TariffDetailRequest> details) {}
    public record TariffDetailRequest(
            @NotBlank @Size(max = 48) String workCode,
            @NotBlank @Size(max = 160) String description,
            UUID equipmentTypeId, UUID brandId, UUID modelId,
            @NotNull @jakarta.validation.constraints.DecimalMin("0.00")
            @jakarta.validation.constraints.Digits(integer = 16, fraction = 2) BigDecimal amount) {}
}
