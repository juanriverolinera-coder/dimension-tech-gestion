package ar.com.dimensiontech.gestion.configuration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import ar.com.dimensiontech.gestion.configuration.PaymentRoutingService.Routing;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/configuration/commerce/branches/{branchId}/payment-routing")
public class PaymentRoutingController {
    private final ConfigurationAccess access;
    private final PaymentRoutingService routing;

    public PaymentRoutingController(ConfigurationAccess access, PaymentRoutingService routing) {
        this.access = access;
        this.routing = routing;
    }

    @GetMapping
    public Routing list(@RequestHeader(value = "Authorization", required = false) String authorization,
                        @PathVariable UUID branchId) {
        access.administrator(authorization, branchId);
        return routing.load(branchId);
    }

    @PutMapping("/{methodId}")
    @Transactional
    public Routing update(@RequestHeader(value = "Authorization", required = false) String authorization,
                          @PathVariable UUID branchId, @PathVariable UUID methodId,
                          @RequestBody @Valid Assignment assignment) {
        var actor = access.administrator(authorization, branchId);
        return routing.assign(actor.userId(), branchId, methodId, assignment.accountId(), false);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", exception.getReason()));
    }

    public record Assignment(@NotNull UUID accountId) {}
}
