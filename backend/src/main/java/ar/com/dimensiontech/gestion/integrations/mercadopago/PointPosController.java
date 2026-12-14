package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/point-payments")
public class PointPosController {
    private final PointPosService pointPos;
    private final AuthService auth;

    public PointPosController(PointPosService pointPos, AuthService auth) {
        this.pointPos = pointPos;
        this.auth = auth;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public PointPosService.StartResult start(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody StartPointPaymentRequest request) {
        return pointPos.start(auth.authenticate(bearer(authorization)),
                new PointPosService.StartCommand(request.cashSessionId(), request.warehouseId(),
                        request.customerId(), request.paymentMethodId(), request.expectedAmount(), request.idempotencyKey(),
                        request.lines().stream().map(line ->
                                new PointPosService.LineInput(line.productId(), line.quantity())).toList(), request.expectedTerminalId()));
    }

    @GetMapping("/by-sale-number")
    public PointPosService.PaymentStatus statusBySaleNumber(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @org.springframework.web.bind.annotation.RequestParam UUID branchId,
            @org.springframework.web.bind.annotation.RequestParam String number) {
        return pointPos.statusBySaleNumber(auth.authenticate(bearer(authorization)), branchId, number);
    }

    @GetMapping("/{operationId}")
    public PointPosService.PaymentStatus status(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID operationId) {
        return pointPos.status(auth.authenticate(bearer(authorization)), operationId);
    }

    @PostMapping("/{operationId}/cancel")
    public PointPosService.CancelResult cancel(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @org.springframework.web.bind.annotation.PathVariable UUID operationId,
            @Valid @RequestBody CancelPointPaymentRequest request) {
        return pointPos.cancel(auth.authenticate(bearer(authorization)), operationId,
                new PointPosService.CancelCommand(request.idempotencyKey(), request.reason()));
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record StartPointPaymentRequest(
            @NotNull UUID cashSessionId,
            @NotNull UUID warehouseId,
            UUID customerId,
            @NotNull UUID paymentMethodId,
            @NotNull @DecimalMin("0.01") BigDecimal expectedAmount,
            @NotBlank @Size(max = 128) String idempotencyKey,
            @NotEmpty List<@Valid PointLineRequest> lines, @Size(max = 128) String expectedTerminalId) {}

    public record PointLineRequest(@NotNull UUID productId,
                                   @NotNull @DecimalMin("0.0001") BigDecimal quantity) {}
    public record CancelPointPaymentRequest(@NotBlank @Size(max = 128) String idempotencyKey,
                                            @NotBlank @Size(max = 500) String reason) {}
}