package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.configuration.ConfigurationAccess;
import ar.com.dimensiontech.gestion.configuration.PaymentRoutingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Point terminal discovery and administrator-only box assignment. */
@RestController
@RequestMapping("/api/v1/point-terminals")
public class PointTerminalController {
    private final PointTerminalDiscoveryService terminals;
    private final PointTerminalAssignmentService assignments;
    private final AuthService auth;
    private final PaymentRoutingService routing;

    public PointTerminalController(PointTerminalDiscoveryService terminals,
            PointTerminalAssignmentService assignments, AuthService auth, PaymentRoutingService routing) {
        this.routing = routing;
        this.terminals = terminals;
        this.assignments = assignments;
        this.auth = auth;
    }

    @GetMapping
    public PointTerminalDiscoveryService.TerminalPage list(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(defaultValue = "0") int offset,
            @RequestParam(defaultValue = "50") int limit) {
        AuthService.SessionUser actor = auth.authenticate(bearer(authorization));
        auth.requireAdministrator(actor);
        return terminals.list(offset, limit);
    }

    @GetMapping("/assignments")
    public java.util.List<PointTerminalAssignmentService.Assignment> assignments(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return assignments.listAssignments(auth.authenticate(bearer(authorization)));
    }

    @org.springframework.transaction.annotation.Transactional
    @PostMapping("/{terminalId}/link")
    @ResponseStatus(HttpStatus.CREATED)
    public PointTerminalAssignmentService.Assignment link(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String terminalId,
            @Valid @RequestBody LinkTerminalRequest request) {
        AuthService.SessionUser actor = auth.authenticate(bearer(authorization));
        auth.requireAdministrator(actor);
        assignments.lockConfiguration();
        PointTerminalDiscoveryService.Terminal terminal = findDiscoveredTerminal(terminalId);
        return assignments.link(actor,
                new PointTerminalAssignmentService.LinkCommand(request.branchId(), request.boxId()), terminal);
    }

    public record ManualRequest(
            @NotBlank @Pattern(regexp = "[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,127}") String terminalId,
            @NotBlank @Size(max = 48) String model,
            @NotNull UUID branchId, @NotNull UUID boxId, @NotNull UUID methodId, @NotNull UUID accountId) {}

    @PostMapping("/manual")
    @ResponseStatus(HttpStatus.CREATED)
    @org.springframework.transaction.annotation.Transactional
    public PointTerminalAssignmentService.Assignment register(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody ManualRequest request) {
        var actor = auth.authenticate(bearer(authorization));
        auth.requireAdministrator(actor);
        auth.requirePermission(actor, ConfigurationAccess.MANAGE, request.branchId());
        var linked = assignments.register(actor,
                new PointTerminalAssignmentService.LinkCommand(request.branchId(), request.boxId()),
                request.terminalId(), request.model().strip());
        routing.assign(actor.userId(), request.branchId(), request.methodId(), request.accountId(), true);
        return linked;
    }

    public record EditManualRequest(
            @NotBlank @Pattern(regexp = "[a-zA-Z0-9_-][a-zA-Z0-9_.-]{0,127}") String terminalId) {}

    @org.springframework.web.bind.annotation.PutMapping("/manual/{id}")
    public PointTerminalAssignmentService.Assignment editManual(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID id, @Valid @RequestBody EditManualRequest request) {
        return assignments.editManual(auth.authenticate(bearer(authorization)), id, request.terminalId());
    }

    @DeleteMapping("/{terminalId}/link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable String terminalId) {
        assignments.unlink(auth.authenticate(bearer(authorization)), terminalId);
    }

    private PointTerminalDiscoveryService.Terminal findDiscoveredTerminal(String terminalId) {
        if (terminalId == null || terminalId.isBlank() || terminalId.length() > 128) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Identificador de terminal inválido");
        }
        int offset = 0;
        while (offset < 5000) {
            PointTerminalDiscoveryService.TerminalPage page = terminals.list(offset, 50);
            for (PointTerminalDiscoveryService.Terminal terminal : page.terminals()) {
                if (terminalId.equals(terminal.id())) return terminal;
            }
            offset += page.terminals().size();
            if (page.terminals().isEmpty() || page.terminals().size() < 50) break;
        }
        throw new org.springframework.web.server.ResponseStatusException(
                HttpStatus.BAD_REQUEST, "La terminal no figura en el listado actual de Mercado Pago");
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    @org.springframework.web.bind.annotation.ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public org.springframework.http.ResponseEntity<java.util.Map<String, String>> error(
            org.springframework.web.server.ResponseStatusException error) {
        return org.springframework.http.ResponseEntity.status(error.getStatusCode())
                .body(java.util.Map.of("message", error.getReason() == null ? "No se pudo administrar la terminal Point" : error.getReason()));
    }

    public record LinkTerminalRequest(@NotNull UUID branchId, @NotNull UUID boxId) {}
}
