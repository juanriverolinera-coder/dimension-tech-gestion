package ar.com.dimensiontech.gestion.interventions;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class InterventionController {
    private final InterventionService interventions;
    private final AuthService auth;

    public InterventionController(InterventionService interventions, AuthService auth) {
        this.interventions = interventions;
        this.auth = auth;
    }

    @GetMapping("/orders/{orderId}/interventions")
    public java.util.List<InterventionService.Intervention> list(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return interventions.list(auth.authenticate(bearer(authorization)), orderId);
    }

    @GetMapping("/branches/{branchId}/workshop/orders")
    public java.util.List<InterventionService.WorkshopOrder> workshopOrders(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID branchId) {
        return interventions.ordersForWorkshop(auth.authenticate(bearer(authorization)), branchId);
    }

    @GetMapping("/branches/{branchId}/interventions/catalog")
    public java.util.List<InterventionService.Employee> employees(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID branchId) {
        return interventions.listAssignableEmployees(auth.authenticate(bearer(authorization)), branchId);
    }

    @PostMapping("/orders/{orderId}/interventions")
    @ResponseStatus(HttpStatus.CREATED)
    public InterventionService.Intervention create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @Valid @RequestBody CreateInterventionRequest request) {
        return interventions.create(auth.authenticate(bearer(authorization)), orderId,
                new InterventionService.CreateIntervention(request.type(), request.description(),
                        request.priority(), request.estimatedStart(), request.estimatedEnd()));
    }

    @PostMapping("/interventions/{interventionId}/participants")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assign(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID interventionId, @Valid @RequestBody AssignParticipantRequest request) {
        interventions.assignParticipant(auth.authenticate(bearer(authorization)), interventionId,
                request.employeeId(), request.function());
    }

    @PostMapping("/interventions/{interventionId}/start")
    public InterventionService.Intervention start(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID interventionId) {
        return interventions.start(auth.authenticate(bearer(authorization)), interventionId);
    }

    @PostMapping("/interventions/{interventionId}/pause")
    public InterventionService.Intervention pause(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID interventionId, @RequestBody(required = false) PauseRequest request) {
        return interventions.pause(auth.authenticate(bearer(authorization)), interventionId,
                request == null ? null : request.reason());
    }

    @PostMapping("/interventions/{interventionId}/complete")
    public InterventionService.Intervention complete(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID interventionId, @RequestBody(required = false) CompleteRequest request) {
        return interventions.complete(auth.authenticate(bearer(authorization)), interventionId,
                request == null ? null : request.notes());
    }

    @GetMapping("/interventions/{interventionId}")
    public InterventionService.Intervention get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID interventionId) {
        return interventions.get(auth.authenticate(bearer(authorization)), interventionId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreateInterventionRequest(@NotBlank @Size(max = 32) String type,
                                            @NotBlank String description,
                                            @Size(max = 16) String priority,
                                            Instant estimatedStart, Instant estimatedEnd) {}
    public record AssignParticipantRequest(@jakarta.validation.constraints.NotNull UUID employeeId,
                                           @NotBlank @Size(max = 20) String function) {}
    public record PauseRequest(String reason) {}
    public record CompleteRequest(String notes) {}
}
