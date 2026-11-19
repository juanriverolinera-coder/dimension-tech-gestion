package ar.com.dimensiontech.gestion.quality;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class QualityController {
    private final QualityService quality;
    private final AuthService auth;

    public QualityController(QualityService quality, AuthService auth) {
        this.quality = quality;
        this.auth = auth;
    }

    @GetMapping("/orders/{orderId}/quality-controls")
    public java.util.List<QualityService.QualityControl> listByOrder(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return quality.listByOrder(auth.authenticate(bearer(authorization)), orderId);
    }

    @PostMapping("/orders/{orderId}/quality-controls")
    @ResponseStatus(HttpStatus.CREATED)
    public QualityService.QualityControl create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @RequestBody CreateControlRequest request) {
        return quality.create(auth.authenticate(bearer(authorization)), orderId,
                request == null ? null : request.interventionId());
    }

    @PatchMapping("/quality-controls/{controlId}/tests/{resultId}")
    public QualityService.QualityResult record(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID controlId, @PathVariable UUID resultId,
            @Valid @RequestBody RecordResultRequest request) {
        return quality.recordResult(auth.authenticate(bearer(authorization)), controlId, resultId,
                new QualityService.RecordResult(request.result(), request.notes()));
    }

    @PostMapping("/quality-controls/{controlId}/finalize")
    public QualityService.QualityControl finalizeControl(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID controlId) {
        return quality.finalizeControl(auth.authenticate(bearer(authorization)), controlId);
    }

    @PostMapping("/quality-controls/{controlId}/exception")
    public QualityService.QualityControl exception(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID controlId, @Valid @RequestBody ExceptionRequest request) {
        return quality.approveException(auth.authenticate(bearer(authorization)), controlId, request.reason());
    }

    @GetMapping("/quality-controls/{controlId}")
    public QualityService.QualityControl get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID controlId) {
        return quality.get(auth.authenticate(bearer(authorization)), controlId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreateControlRequest(UUID interventionId) {}
    public record RecordResultRequest(@NotBlank String result, String notes) {}
    public record ExceptionRequest(@NotNull @NotBlank String reason) {}
}
