package ar.com.dimensiontech.gestion.inventory;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryController {
    private final InventoryService inventory;
    private final AuthService auth;

    public InventoryController(InventoryService inventory, AuthService auth) {
        this.inventory = inventory;
        this.auth = auth;
    }

    @GetMapping("/branches")
    public java.util.List<InventoryService.BranchOption> branches(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return inventory.branches(auth.authenticate(bearer(authorization)));
    }

    @GetMapping("/catalog")
    public InventoryService.InventoryCatalog catalog(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId) {
        return inventory.catalog(auth.authenticate(bearer(authorization)), branchId);
    }

    @GetMapping("/orders/{orderId}/reservations")
    public java.util.List<InventoryService.ReservationSummary> reservationsForOrder(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return inventory.reservationsForOrder(auth.authenticate(bearer(authorization)), orderId);
    }

    @GetMapping("/supplier-receipt-origins")
    public java.util.List<InventoryService.SupplierReceiptOriginOption> supplierReceiptOrigins(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId) {
        return inventory.supplierReceiptOrigins(auth.authenticate(bearer(authorization)), branchId);
    }

    @PostMapping("/quarantine/supplier-stock")
    public InventoryService.QuarantineItem quarantineSupplierStock(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody SupplierQuarantineRequest request) {
        return inventory.quarantineSupplierStock(auth.authenticate(bearer(authorization)),
                new InventoryService.SupplierQuarantineCommand(request.productId(), request.warehouseId(),
                        request.receiptDetailId(), request.quantity(), request.reason(), request.idempotencyKey()));
    }

    @GetMapping("/quarantine")
    public java.util.List<InventoryService.QuarantineItem> quarantine(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId) {
        return inventory.quarantine(auth.authenticate(bearer(authorization)), branchId);
    }

    @PostMapping("/quarantine/{returnId}/evaluate")
    public InventoryService.QuarantineEvaluationResult evaluateQuarantine(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID returnId, @Valid @RequestBody QuarantineEvaluationRequest request) {
        return inventory.evaluateQuarantine(auth.authenticate(bearer(authorization)), returnId,
                new InventoryService.QuarantineEvaluationCommand(request.observations()));
    }

    @PostMapping("/quarantine/{returnId}/write-off")
    public InventoryService.QuarantineWriteOffResult writeOffQuarantine(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID returnId, @Valid @RequestBody QuarantineWriteOffRequest request) {
        return inventory.writeOffQuarantine(auth.authenticate(bearer(authorization)), returnId,
                new InventoryService.QuarantineWriteOffCommand(request.reason()));
    }

    @PostMapping("/quarantine/{returnId}/release")
    public InventoryService.QuarantineReleaseResult releaseQuarantine(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID returnId, @Valid @RequestBody QuarantineReleaseRequest request) {
        return inventory.releaseQuarantine(auth.authenticate(bearer(authorization)), returnId,
                new InventoryService.QuarantineReleaseCommand(request.destinationWarehouseId(), request.reason()));
    }

    @GetMapping("/stock")
    public InventoryService.Stock stock(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID productId, @RequestParam UUID warehouseId) {
        return inventory.getStock(auth.authenticate(bearer(authorization)), productId, warehouseId);
    }

    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public InventoryService.Reservation reserve(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody ReserveRequest request) {
        return inventory.reserve(auth.authenticate(bearer(authorization)),
                new InventoryService.ReserveCommand(request.productId(), request.warehouseId(),
                        request.orderId(), request.interventionId(), request.quantity(), request.expiresAt(), request.idempotencyKey()));
    }

    @PostMapping("/reservations/{reservationId}/consume")
    public InventoryService.Movement consume(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID reservationId, @Valid @RequestBody IdempotencyRequest request) {
        return inventory.consumeReservation(auth.authenticate(bearer(authorization)),
                reservationId, request.quantity(), request.idempotencyKey());
    }

    @PostMapping("/reservations/{reservationId}/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID reservationId, @RequestBody(required = false) ReleaseRequest request) {
        inventory.releaseReservation(auth.authenticate(bearer(authorization)), reservationId,
                request == null ? null : request.reason());
    }

    @PostMapping("/adjustments")
    public InventoryService.Movement adjust(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody AdjustmentRequest request) {
        return inventory.adjust(auth.authenticate(bearer(authorization)),
                new InventoryService.AdjustmentCommand(request.productId(), request.warehouseId(),
                        request.quantity(), request.direction(), request.reason(), request.idempotencyKey()));
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record ReserveRequest(@NotNull UUID productId, @NotNull UUID warehouseId,
                                 @NotNull UUID orderId, @NotNull UUID interventionId, @NotNull @DecimalMin(value = "0.0001") BigDecimal quantity,
                                 Instant expiresAt, @NotBlank @Size(max = 128) String idempotencyKey) {}
    public record IdempotencyRequest(@DecimalMin(value = "0.0001") BigDecimal quantity,
                                     @NotBlank @Size(max = 128) String idempotencyKey) {
        public IdempotencyRequest(String idempotencyKey) { this(null, idempotencyKey); }
    }
    public record ReleaseRequest(String reason) {}
    public record AdjustmentRequest(@NotNull UUID productId, @NotNull UUID warehouseId,
                                    @NotNull @DecimalMin(value = "0.0001") BigDecimal quantity,
                                    @NotBlank String direction, @NotBlank String reason,
                                    @NotBlank @Size(max = 128) String idempotencyKey) {}
    public record SupplierQuarantineRequest(@NotNull UUID productId, @NotNull UUID warehouseId,
            @NotNull UUID receiptDetailId, @NotNull @DecimalMin(value = "0.0001") BigDecimal quantity,
            @NotBlank @Size(max = 500) String reason,
            @NotBlank @Size(max = 128) String idempotencyKey) {}
    public record QuarantineEvaluationRequest(@NotBlank @Size(max = 2000) String observations) {}
    public record QuarantineWriteOffRequest(@NotBlank @Size(max = 500) String reason) {}
    public record QuarantineReleaseRequest(@NotNull UUID destinationWarehouseId,
                                           @NotBlank @Size(max = 500) String reason) {}
}
