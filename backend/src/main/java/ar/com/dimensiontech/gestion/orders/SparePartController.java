package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class SparePartController {
    private final SparePartService spareParts;
    private final AuthService auth;

    public SparePartController(SparePartService spareParts, AuthService auth) {
        this.spareParts = spareParts;
        this.auth = auth;
    }

    @GetMapping("/purchase-requests")
    public List<SparePartService.PurchaseRequestView> pendingPurchaseRequests(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId) {
        return spareParts.pendingPurchaseRequests(auth.authenticate(bearer(authorization)), branchId);
    }

    @GetMapping("/purchase-requests/approved-spare-parts")
    public List<SparePartService.ApprovedPurchaseRequest> approvedPurchaseRequests(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId) {
        return spareParts.approvedPurchaseRequests(auth.authenticate(bearer(authorization)), branchId);
    }

    @GetMapping("/orders/{orderId}/spare-parts/catalog")
    public SparePartService.SparePartCatalog catalog(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return spareParts.catalog(auth.authenticate(bearer(authorization)), orderId);
    }

    @GetMapping("/orders/{orderId}/spare-parts")
    public List<SparePartService.SparePartRequirement> list(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return spareParts.list(auth.authenticate(bearer(authorization)), orderId);
    }

    @PostMapping("/orders/{orderId}/spare-parts")
    @ResponseStatus(HttpStatus.CREATED)
    public SparePartService.SparePartRequirement create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @Valid @RequestBody CreateSparePartRequest request) {
        return spareParts.create(auth.authenticate(bearer(authorization)), orderId,
                new SparePartService.CreateSparePart(request.productId(), request.warehouseId(),
                        request.interventionId(), request.quantity(), request.origin(), request.idempotencyKey()));
    }

    @PostMapping("/spare-parts/{requirementId}/reserve-available")
    public SparePartService.SparePartRequirement reserveAvailable(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID requirementId) {
        return spareParts.reserveAvailable(auth.authenticate(bearer(authorization)), requirementId);
    }

    @PostMapping("/spare-parts/{requirementId}/purchase-decision")
    public SparePartService.SparePartRequirement decidePurchase(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID requirementId, @Valid @RequestBody PurchaseDecisionRequest request) {
        return spareParts.decidePurchase(auth.authenticate(bearer(authorization)), requirementId,
                new SparePartService.PurchaseDecision(request.approved(), request.reason()));
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreateSparePartRequest(@NotNull UUID productId, @NotNull UUID warehouseId,
            UUID interventionId, @NotNull BigDecimal quantity, @NotBlank String origin,
            @NotBlank String idempotencyKey) {}
    public record PurchaseDecisionRequest(@NotNull Boolean approved, String reason) {}
}
