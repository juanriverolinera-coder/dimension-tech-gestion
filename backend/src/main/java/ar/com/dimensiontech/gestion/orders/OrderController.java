package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {
    private final OrderService orders;
    private final AuthService auth;

    public OrderController(OrderService orders, AuthService auth) {
        this.orders = orders;
        this.auth = auth;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderService.Order create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request) {
        return orders.create(auth.authenticate(bearer(authorization)),
                new OrderService.CreateOrder(request.branchId(), request.customerId(), request.equipmentId(),
                        request.initialStatusId(), request.priority(), request.intakeChannel(),
                        request.promisedAt(), request.declaredFault(), request.declaredHistory(),
                        request.accessories(), request.lockPatternDeclared(), request.diagnosticConsent(),
                        request.dataConsent(), request.conditionsVersion(), request.generalNotes()), idempotencyKey);
    }

    @PatchMapping("/{orderId}/status")
    public OrderService.Order changeStatus(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @Valid @RequestBody ChangeStatusRequest request) {
        return orders.changeStatus(auth.authenticate(bearer(authorization)), orderId,
                request.statusCode(), request.reason());
    }

    @GetMapping("/catalog")
    public OrderService.OrderCatalog catalog(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return orders.catalog(auth.authenticate(bearer(authorization)));
    }

    @GetMapping
    public java.util.List<OrderService.Order> list(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "50") int limit) {
        return orders.list(auth.authenticate(bearer(authorization)), branchId, status, limit);
    }

    @GetMapping("/{orderId}")
    public OrderService.Order get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return orders.get(auth.authenticate(bearer(authorization)), orderId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record ChangeStatusRequest(@NotBlank @Size(max = 32) String statusCode,
                                      @NotBlank String reason) {}
    public record CreateOrderRequest(@NotNull UUID branchId, @NotNull UUID customerId,
                                     @NotNull UUID equipmentId, @NotNull UUID initialStatusId,
                                     @Size(max = 16) String priority, @Size(max = 20) String intakeChannel,
                                     Instant promisedAt, @NotBlank String declaredFault,
                                     String declaredHistory, String accessories,
                                     @NotNull Boolean lockPatternDeclared,
                                     @NotNull Boolean diagnosticConsent, @NotNull Boolean dataConsent,
                                     @NotBlank @Size(max = 32) String conditionsVersion,
                                     String generalNotes) {}
}
