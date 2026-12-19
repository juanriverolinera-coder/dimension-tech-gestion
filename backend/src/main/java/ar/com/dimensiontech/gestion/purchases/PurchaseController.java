package ar.com.dimensiontech.gestion.purchases;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchases")
public class PurchaseController {
    private final PurchaseService purchases;
    private final AuthService auth;

    public PurchaseController(PurchaseService purchases, AuthService auth) {
        this.purchases = purchases;
        this.auth = auth;
    }

    @GetMapping
    public List<PurchaseService.Match> search(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId, @RequestParam String q) {
        return purchases.search(auth.authenticate(bearer(authorization)), branchId, q);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseService.PurchaseOrder create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CreatePurchaseRequest request) {
        List<PurchaseService.PurchaseLineInput> lines = request.lines().stream()
                .map(line -> new PurchaseService.PurchaseLineInput(line.productId(), line.quantity(), line.unitCost()))
                .toList();
        return purchases.create(auth.authenticate(bearer(authorization)),
                new PurchaseService.CreatePurchase(request.supplierId(), request.branchId(), request.currency(),
                        request.shipping(), request.expectedDelivery(), request.notes(), lines, request.purchaseRequestId()));
    }

    @PostMapping("/{purchaseOrderId}/approve")
    public PurchaseService.PurchaseOrder approve(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID purchaseOrderId) {
        return purchases.approve(auth.authenticate(bearer(authorization)), purchaseOrderId);
    }

    @PostMapping("/{purchaseOrderId}/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseService.Receipt receive(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID purchaseOrderId, @Valid @RequestBody ReceiveRequest request) {
        List<PurchaseService.ReceiveLineInput> lines = request.lines().stream()
                .map(line -> new PurchaseService.ReceiveLineInput(line.purchaseLineId(),
                        line.receivedQuantity(), line.acceptedQuantity(), line.rejectedQuantity(), line.notes()))
                .toList();
        return purchases.receivePartial(auth.authenticate(bearer(authorization)), purchaseOrderId,
                new PurchaseService.ReceiveCommand(request.warehouseId(), request.supplierDeliveryNote(),
                        request.notes(), request.idempotencyKey(), lines));
    }

    @GetMapping("/{purchaseOrderId}")
    public PurchaseService.PurchaseOrder get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID purchaseOrderId) {
        return purchases.get(auth.authenticate(bearer(authorization)), purchaseOrderId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreatePurchaseRequest(@NotNull UUID supplierId, @NotNull UUID branchId,
                                        @NotBlank @Size(min = 3, max = 3) String currency,
                                        @jakarta.validation.constraints.DecimalMin(value = "0.00") BigDecimal shipping,
                                        LocalDate expectedDelivery, String notes,
                                        @NotEmpty List<@Valid PurchaseLineRequest> lines, UUID purchaseRequestId) {}
    public record PurchaseLineRequest(@NotNull UUID productId,
                                      @NotNull @jakarta.validation.constraints.DecimalMin(value = "0.0001") BigDecimal quantity,
                                      @NotNull @jakarta.validation.constraints.DecimalMin(value = "0.00") BigDecimal unitCost) {}
    public record ReceiveRequest(@NotNull UUID warehouseId, String supplierDeliveryNote,
                                 String notes, @NotBlank @Size(max = 128) String idempotencyKey,
                                 @NotEmpty List<@Valid ReceiveLineRequest> lines) {}
    public record ReceiveLineRequest(@NotNull UUID purchaseLineId,
                                     @NotNull @jakarta.validation.constraints.DecimalMin(value = "0.0000") BigDecimal receivedQuantity,
                                     @NotNull @jakarta.validation.constraints.DecimalMin(value = "0.0000") BigDecimal acceptedQuantity,
                                     @NotNull @jakarta.validation.constraints.DecimalMin(value = "0.0000") BigDecimal rejectedQuantity,
                                     String notes) {}
}
