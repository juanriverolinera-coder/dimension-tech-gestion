package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders/{orderId}/payments")
public class OrderPaymentController {
    private final AuthService auth;
    private final OrderPaymentService payments;

    public OrderPaymentController(AuthService auth, OrderPaymentService payments) {
        this.auth = auth;
        this.payments = payments;
    }

    @GetMapping
    public OrderPaymentService.OrderPaymentSummary summary(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return payments.summary(auth.authenticate(bearer(authorization)), orderId);
    }

    @PostMapping
    public OrderPaymentService.OrderPaymentResult collect(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId,
            @RequestBody OrderPaymentService.CollectCommand command) {
        return payments.collect(auth.authenticate(bearer(authorization)), orderId, command);
    }

    private String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7) : authorization;
    }
}
