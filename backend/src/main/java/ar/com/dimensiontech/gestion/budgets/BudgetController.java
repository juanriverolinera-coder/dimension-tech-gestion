package ar.com.dimensiontech.gestion.budgets;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class BudgetController {
    private final BudgetService budgets;
    private final AuthService auth;

    public BudgetController(BudgetService budgets, AuthService auth) {
        this.budgets = budgets;
        this.auth = auth;
    }

    @PostMapping("/orders/{orderId}/budgets/versions")
    @ResponseStatus(HttpStatus.CREATED)
    public BudgetService.Budget createVersion(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @Valid @RequestBody CreateBudgetRequest request) {
        List<BudgetService.BudgetLine> lines = request.lines().stream()
                .map(line -> new BudgetService.BudgetLine(line.type(), line.productId(),
                        line.tariffDetailId(), line.quantity())).toList();
        return budgets.createVersion(auth.authenticate(bearer(authorization)), orderId,
                new BudgetService.CreateBudget(request.tariffVersionId(), lines,
                        request.validUntil(), request.conditions()));
    }

    @PostMapping("/orders/{orderId}/budgets/versions/current")
    @ResponseStatus(HttpStatus.CREATED)
    public BudgetService.Budget createVersionForCurrentTariff(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @Valid @RequestBody CreateCurrentBudgetRequest request) {
        List<BudgetService.BudgetLine> lines = request.lines().stream()
                .map(line -> new BudgetService.BudgetLine(line.type(), line.productId(),
                        line.tariffDetailId(), line.quantity())).toList();
        return budgets.createVersionForCurrentTariff(auth.authenticate(bearer(authorization)), orderId,
                request.tariffId(), lines, request.validUntil(), request.conditions());
    }

    @PostMapping("/budgets/{budgetId}/versions/{versionId}/authorization")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void authorize(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID budgetId, @PathVariable UUID versionId,
            @Valid @RequestBody AuthorizationRequest request) {
        budgets.authorizeVersion(auth.authenticate(bearer(authorization)), budgetId, versionId,
                request.approved(), request.channel());
    }

    @GetMapping("/orders/{orderId}/budget")
    public BudgetService.Budget getCurrent(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return budgets.getCurrent(auth.authenticate(bearer(authorization)), orderId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreateBudgetRequest(@NotNull UUID tariffVersionId,
                                      @NotEmpty List<@Valid BudgetLineRequest> lines,
                                      Instant validUntil, String conditions) {}
    public record CreateCurrentBudgetRequest(UUID tariffId,
                                      @NotEmpty List<@Valid BudgetLineRequest> lines,
                                      Instant validUntil, String conditions) {}
    public record BudgetLineRequest(@NotBlank @Size(max = 20) String type, UUID productId,
                                    UUID tariffDetailId,
                                    @NotNull @jakarta.validation.constraints.DecimalMin(value = "0.0001") BigDecimal quantity) {}
    public record AuthorizationRequest(boolean approved, @NotBlank @Size(max = 20) String channel) {}
}
