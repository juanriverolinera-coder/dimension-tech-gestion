package ar.com.dimensiontech.gestion.cash;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cash")
public class CashController {
    private final CashService cash;
    private final AuthService auth;

    public CashController(CashService cash, AuthService auth) {
        this.cash = cash;
        this.auth = auth;
    }


    @GetMapping("/catalog")
    public CashService.CashCatalog catalog(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId) {
        return cash.catalog(auth.authenticate(bearer(authorization)), branchId);
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    public CashService.CashSession open(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody OpenSessionRequest request) {
        return cash.openSession(auth.authenticate(bearer(authorization)),
                new CashService.OpenSession(request.boxId(), request.posId(), request.initialFund()));
    }

    @PostMapping("/sessions/{sessionId}/movements")
    @ResponseStatus(HttpStatus.CREATED)
    public CashService.CashMovement movement(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID sessionId, @Valid @RequestBody ManualMovementRequest request) {
        return cash.createManualMovement(auth.authenticate(bearer(authorization)), sessionId,
                new CashService.ManualMovement(request.amount(), request.direction(),
                        request.reason(), request.idempotencyKey()));
    }

    @PostMapping("/sessions/{sessionId}/close")
    public CashService.CashSession close(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID sessionId, @Valid @RequestBody CloseSessionRequest request) {
        return cash.closeSession(auth.authenticate(bearer(authorization)), sessionId,
                new CashService.CloseSession(request.countedCash(), request.differenceReason(),
                        request.paymentCounts() == null ? null : request.paymentCounts().stream()
                            .map(c -> new CashService.PaymentCount(c.paymentMethodId(), c.amount())).toList()));
    }

    @GetMapping("/sessions/{sessionId}")
    public CashService.CashSession get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID sessionId) {
        return cash.getSession(auth.authenticate(bearer(authorization)), sessionId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record OpenSessionRequest(@NotNull UUID boxId, @NotNull UUID posId,
                                     @NotNull @DecimalMin("0.00") BigDecimal initialFund) {}
    public record ManualMovementRequest(@NotNull @DecimalMin("0.01") BigDecimal amount,
                                        @NotBlank String direction, @NotBlank String reason,
                                        @NotBlank @Size(max = 128) String idempotencyKey) {}
    public record PaymentCountRequest(@NotNull UUID paymentMethodId,
                                      @NotNull @DecimalMin("0.00") BigDecimal amount) {}
    public record CloseSessionRequest(@DecimalMin("0.00") BigDecimal countedCash,
                                      String differenceReason, List<@Valid PaymentCountRequest> paymentCounts) {}
}
