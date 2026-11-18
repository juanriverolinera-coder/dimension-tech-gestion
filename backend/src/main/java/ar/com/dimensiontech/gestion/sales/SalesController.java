package ar.com.dimensiontech.gestion.sales;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/sales")
public class SalesController {
    private final SalesService sales;
    private final AuthService auth;
    private final SalesReturnsService returns;

    public SalesController(SalesService sales, AuthService auth, SalesReturnsService returns) {
        this.sales = sales;
        this.auth = auth;
        this.returns = returns;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SalesService.Sale create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CreateSaleRequest request) {
        List<SalesService.SaleLineInput> lines = request.lines().stream()
                .map(line -> new SalesService.SaleLineInput(line.productId(), line.quantity()))
                .toList();
        return sales.createCashSale(auth.authenticate(bearer(authorization)),
                new SalesService.CreateSale(request.cashSessionId(), request.warehouseId(),
                        request.customerId(), request.paymentMethodId(), request.idempotencyKey(), lines,
                        request.payments() == null ? null : request.payments().stream()
                                .map(p -> new SalesService.PaymentAllocationInput(p.paymentMethodId(), p.amount())).toList()));
    }

    @PostMapping("/{saleId}/returns")
    @ResponseStatus(HttpStatus.CREATED)
    public SalesReturnsService.ReturnResult refund(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID saleId, @Valid @RequestBody RefundRequest request) {
        return returns.refund(auth.authenticate(bearer(authorization)), saleId,
                new SalesReturnsService.RefundCommand(request.refundType(), request.reason(),
                        request.idempotencyKey(), request.cashSessionId(),
                        request.lines().stream().map(line -> new SalesReturnsService.RefundLineInput(
                                line.saleDetailId(), line.quantity(), line.productCondition())).toList()));
    }

    @PostMapping("/{saleId}/cancel")
    public SalesReturnsService.ReturnResult cancel(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID saleId, @Valid @RequestBody CancelRequest request) {
        return returns.cancel(auth.authenticate(bearer(authorization)), saleId,
                new SalesReturnsService.CancelCommand(request.refundType(), request.reason(),
                        request.idempotencyKey(), request.cashSessionId()));
    }

    @GetMapping("/{saleId}")
    public SalesService.Sale get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID saleId) {
        return sales.get(auth.authenticate(bearer(authorization)), saleId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreateSaleRequest(@NotNull UUID cashSessionId, @NotNull UUID warehouseId,
                                    @NotNull UUID customerId, UUID paymentMethodId,
                                    @NotBlank @Size(max = 128) String idempotencyKey,
                                    @NotEmpty List<@Valid SaleLineRequest> lines,
                                    List<@Valid PaymentAllocationRequest> payments) {}
    public record PaymentAllocationRequest(@NotNull UUID paymentMethodId,
                                           @NotNull @jakarta.validation.constraints.DecimalMin("0.01") BigDecimal amount) {}
    public record SaleLineRequest(@NotNull UUID productId,
                                  @NotNull @jakarta.validation.constraints.DecimalMin("0.0001") BigDecimal quantity) {}
    public record RefundRequest(@NotBlank String refundType, @NotBlank @Size(max = 500) String reason,
                                @NotBlank @Size(max = 128) String idempotencyKey, UUID cashSessionId,
                                @NotEmpty List<@Valid RefundLineRequest> lines) {}
    public record RefundLineRequest(@NotNull UUID saleDetailId,
                                    @NotNull @jakarta.validation.constraints.DecimalMin("0.0001") BigDecimal quantity,
                                    @NotBlank String productCondition) {}
    public record CancelRequest(@NotBlank String refundType, @NotBlank @Size(max = 500) String reason,
                                @NotBlank @Size(max = 128) String idempotencyKey, UUID cashSessionId) {}
}
