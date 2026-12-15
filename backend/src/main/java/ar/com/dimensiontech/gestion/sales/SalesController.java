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
    private final SalesExchangeService exchanges;

    public SalesController(SalesService sales, AuthService auth, SalesReturnsService returns,
                           SalesExchangeService exchanges) {
        this.sales = sales;
        this.auth = auth;
        this.returns = returns;
        this.exchanges = exchanges;
    }

    @PostMapping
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
                                .map(p -> new SalesService.PaymentAllocationInput(p.paymentMethodId(), p.amount(), p.transfer(), p.qr())).toList(),
                        request.creditDocumentId(), request.creditAmount()));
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

    @PostMapping("/{saleId}/exchanges")
    @ResponseStatus(HttpStatus.CREATED)
    public SalesExchangeService.ExchangeResult exchange(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID saleId, @Valid @RequestBody ExchangeRequest request) {
        return exchanges.exchange(auth.authenticate(bearer(authorization)), saleId,
                new SalesExchangeService.ExchangeCommand(request.cashSessionId(), request.warehouseId(),
                        request.reason(), request.idempotencyKey(),
                        request.returnLines().stream().map(line -> new SalesReturnsService.RefundLineInput(
                                line.saleDetailId(), line.quantity(), line.productCondition())).toList(),
                        request.replacementLines().stream().map(line -> new SalesService.SaleLineInput(
                                line.productId(), line.quantity())).toList(),
                        request.payments() == null ? null : request.payments().stream()
                                .map(p -> new SalesExchangeService.PaymentInput(p.paymentMethodId(), p.amount(), p.transfer())).toList()));
    }

    @PostMapping("/{saleId}/cancel")
    public SalesReturnsService.ReturnResult cancel(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID saleId, @Valid @RequestBody CancelRequest request) {
        return returns.cancel(auth.authenticate(bearer(authorization)), saleId,
                new SalesReturnsService.CancelCommand(request.refundType(), request.reason(),
                        request.idempotencyKey(), request.cashSessionId(),
                        request.lines().stream().map(line -> new SalesReturnsService.CancelLineCondition(
                                line.saleDetailId(), line.productCondition())).toList()));
    }

    @GetMapping("/customers/{customerId}/credits")
    public List<SalesService.CustomerCredit> availableCustomerCredits(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID customerId, @RequestParam UUID cashSessionId) {
        return sales.availableCustomerCredits(auth.authenticate(bearer(authorization)),
                customerId, cashSessionId);
    }

    @GetMapping("/{saleId}/cancellation-lines")
    public List<SalesReturnsService.SaleCancellationLine> cancellationLines(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID saleId) {
        return returns.cancellationLines(auth.authenticate(bearer(authorization)), saleId);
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
                                    UUID customerId, UUID paymentMethodId,
                                    @NotBlank @Size(max = 128) String idempotencyKey,
                                    @NotEmpty List<@Valid SaleLineRequest> lines,
                                    List<@Valid PaymentAllocationRequest> payments,
                                    UUID creditDocumentId, BigDecimal creditAmount) {}
    public record PaymentAllocationRequest(@NotNull UUID paymentMethodId,
                                           @NotNull @jakarta.validation.constraints.DecimalMin("0.01") BigDecimal amount,
                                           @Valid SalesService.TransferConfirmation transfer,
                                           @Valid SalesService.QrConfirmation qr) {}
    public record SaleLineRequest(@NotNull UUID productId,
                                  @NotNull @jakarta.validation.constraints.DecimalMin("0.0001") BigDecimal quantity) {}
    public record RefundRequest(@NotBlank String refundType, @NotBlank @Size(max = 500) String reason,
                                @NotBlank @Size(max = 128) String idempotencyKey, UUID cashSessionId,
                                @NotEmpty List<@Valid RefundLineRequest> lines) {}
    public record RefundLineRequest(@NotNull UUID saleDetailId,
                                    @NotNull @jakarta.validation.constraints.DecimalMin("0.0001") BigDecimal quantity,
                                    @NotBlank String productCondition) {}
    public record CancelRequest(@NotBlank String refundType, @NotBlank @Size(max = 500) String reason,
                                @NotBlank @Size(max = 128) String idempotencyKey, UUID cashSessionId,
                                @NotEmpty List<@Valid CancelLineConditionRequest> lines) {}
    public record CancelLineConditionRequest(@NotNull UUID saleDetailId, @NotBlank String productCondition) {}
    public record ExchangeRequest(@NotNull UUID cashSessionId, @NotNull UUID warehouseId,
                                  @NotBlank @Size(max = 500) String reason,
                                  @NotBlank @Size(max = 90) String idempotencyKey,
                                  @NotEmpty List<@Valid RefundLineRequest> returnLines,
                                  @NotEmpty List<@Valid SaleLineRequest> replacementLines,
                                  List<@Valid PaymentAllocationRequest> payments) {}
}
