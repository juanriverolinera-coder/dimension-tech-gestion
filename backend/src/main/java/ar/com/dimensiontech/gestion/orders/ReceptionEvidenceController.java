package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/orders")
public class ReceptionEvidenceController {
    private final ReceptionEvidenceService evidence;
    private final AuthService auth;

    public ReceptionEvidenceController(ReceptionEvidenceService evidence, AuthService auth) {
        this.evidence = evidence;
        this.auth = auth;
    }

    @GetMapping("/{orderId}/reception")
    public ReceptionEvidenceService.ReceptionDetail detail(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return evidence.detail(auth.authenticate(bearer(authorization)), orderId);
    }

    @GetMapping("/{orderId}/reception/unlock")
    public ResponseEntity<java.util.Map<String, Object>> unlock(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId) {
        return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                .body(evidence.revealUnlock(auth.authenticate(bearer(authorization)), orderId));
    }

    @PostMapping("/{orderId}/received-items")
    @ResponseStatus(HttpStatus.CREATED)
    public ReceptionEvidenceService.ReceivedItem addReceivedItem(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @Valid @RequestBody ReceivedItemRequest request) {
        return evidence.addReceivedItem(auth.authenticate(bearer(authorization)), orderId,
                new ReceptionEvidenceService.ReceivedItemCommand(request.type(), request.description(),
                        request.quantity(), request.condition(), request.notes()));
    }

    @PostMapping("/{orderId}/physical-conditions")
    @ResponseStatus(HttpStatus.CREATED)
    public ReceptionEvidenceService.PhysicalCondition addPhysicalCondition(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @Valid @RequestBody PhysicalConditionRequest request) {
        return evidence.addPhysicalCondition(auth.authenticate(bearer(authorization)), orderId,
                new ReceptionEvidenceService.PhysicalConditionCommand(request.zone(), request.condition(), request.detail()));
    }

    @PostMapping(value = "/{orderId}/workshop-photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReceptionEvidenceService.Attachment workshopPhoto(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @RequestPart("file") MultipartFile file) {
        return evidence.workshopPhoto(auth.authenticate(bearer(authorization)), orderId, file);
    }

    @PostMapping(value = "/{orderId}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ReceptionEvidenceService.Attachment upload(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @RequestPart("file") MultipartFile file,
            @RequestParam(defaultValue = "FOTO") String category,
            @RequestParam(required = false) String description) {
        return evidence.upload(auth.authenticate(bearer(authorization)), orderId, file, category, description);
    }

    @GetMapping("/{orderId}/attachments/{fileId}")
    public ResponseEntity<byte[]> download(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @PathVariable UUID fileId) {
        ReceptionEvidenceService.Download file = evidence.download(auth.authenticate(bearer(authorization)), orderId, fileId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.mimeType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.name(), java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(file.bytes());
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record ReceivedItemRequest(@NotBlank @Size(max = 32) String type,
                                      @NotBlank @Size(max = 180) String description,
                                      @NotNull @DecimalMin("0.0001") java.math.BigDecimal quantity,
                                      @NotBlank @Size(max = 24) String condition,
                                      @Size(max = 2000) String notes) {}
    public record PhysicalConditionRequest(@NotBlank @Size(max = 32) String zone,
                                           @NotBlank @Size(max = 24) String condition,
                                           @Size(max = 2000) String detail) {}
}
