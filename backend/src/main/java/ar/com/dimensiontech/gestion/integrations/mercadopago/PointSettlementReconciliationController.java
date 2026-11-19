package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/point-settlements")
public class PointSettlementReconciliationController {
    private final PointSettlementReconciliationService reconciliations;
    private final AuthService auth;

    public PointSettlementReconciliationController(
            PointSettlementReconciliationService reconciliations, AuthService auth) {
        this.reconciliations = reconciliations;
        this.auth = auth;
    }

    @PostMapping("/imports")
    @ResponseStatus(HttpStatus.CREATED)
    public PointSettlementReconciliationService.ImportResult importCsv(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody ImportRequest request) {
        return reconciliations.importCsv(auth.authenticate(bearer(authorization)),
                new PointSettlementReconciliationService.ImportCommand(
                        request.reportReference(), request.fileName(), request.currency(),
                        request.periodStart(), request.periodEnd(), request.csvContent()));
    }

    @GetMapping("/reports/{reportId}")
    public PointSettlementReconciliationService.ImportResult get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID reportId) {
        return reconciliations.get(auth.authenticate(bearer(authorization)), reportId);
    }

    @GetMapping("/reports/{reportId}/details")
    public List<PointSettlementReconciliationService.DetailResult> details(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID reportId) {
        return reconciliations.details(auth.authenticate(bearer(authorization)), reportId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record ImportRequest(
            @NotBlank @Size(max = 160) String reportReference,
            @Size(max = 240) String fileName,
            @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String currency,
            @NotNull Instant periodStart,
            @NotNull Instant periodEnd,
            @NotBlank @Size(max = 5_000_000) String csvContent) {}
}
