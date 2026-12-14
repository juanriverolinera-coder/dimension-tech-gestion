package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/orders")
public class CompleteReceptionController {
    private final AuthService auth;
    private final OrderService orders;
    private final ReceptionEvidenceService evidence;
    private final ObjectMapper json;

    public CompleteReceptionController(AuthService auth, OrderService orders, ReceptionEvidenceService evidence, ObjectMapper json) {
        this.auth = auth;
        this.orders = orders;
        this.evidence = evidence;
        this.json = json;
    }

    @PostMapping(path = "/reception", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public OrderService.Order create(@RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @RequestPart("data") @Valid Request data,
            @RequestPart(value = "photos", required = false) List<MultipartFile> photos) {
        var actor = auth.authenticate(bearer(authorization));
        auth.requirePermission(actor, "ordenes.crear", data.order().branchId());
        var inspection = data.inspection();
        if (inspection != null && !inspection.validAmounts()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El anticipo no puede superar el presupuesto estimado");
        }
        if (inspection != null && inspection.unlock() != null) {
            if (!inspection.unlockConsent()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Registrá la autorización del cliente para guardar el desbloqueo");
            }
            if (!inspection.unlock().valid()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresá un código o un patrón de al menos cuatro puntos distintos");
            }
        }
        var files = photos == null ? List.<MultipartFile>of() : photos;
        String hash = fingerprint(data, files);
        return orders.createWithEvidence(actor, data.order().command(), key, hash, id -> {
            if (inspection != null) evidence.saveInspection(actor, id, inspection);
            evidence.setDiagram(id, data.diagram().name());
            for (var item : data.items()) {
                evidence.addReceivedItem(actor, id, new ReceptionEvidenceService.ReceivedItemCommand(
                        item.type(), item.description(), item.quantity(), item.condition(), item.notes()));
            }
            for (var mark : data.marks()) {
                evidence.addPhysicalCondition(actor, id, new ReceptionEvidenceService.PhysicalConditionCommand(
                        mark.view().name(), mark.damage().name(), mark.note(), mark.x(), mark.y()));
            }
            for (var file : files) evidence.initialPhoto(actor, id, file);
        }, id -> {
            if (inspection != null && inspection.unlock() != null) evidence.verifyUnlockReplay(id, inspection.unlock());
        });
    }

    @PostMapping("/{orderId}/reception/notes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void note(@RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID orderId, @RequestBody @Valid Note request) {
        evidence.addNote(auth.authenticate(bearer(authorization)), orderId, request.text());
    }

    private String fingerprint(Request data, List<MultipartFile> files) {
        if (files.size() > 6) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleccioná hasta 6 fotos iniciales");
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            var photos = new ArrayList<FileFingerprint>();
            for (var file : files) {
                if (file.isEmpty() || file.getSize() > ReceptionEvidenceService.MAX_FILE_BYTES) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada foto debe pesar entre 1 byte y 10 MB");
                }
                try (var input = new java.security.DigestInputStream(file.getInputStream(), digest)) {
                    input.transferTo(java.io.OutputStream.nullOutputStream());
                }
                photos.add(new FileFingerprint(file.getOriginalFilename(), HexFormat.of().formatHex(digest.digest())));
            }
            return HexFormat.of().formatHex(digest.digest(json.writeValueAsBytes(List.of(data, photos,
                    data.inspection() == null || data.inspection().unlock() == null
                            ? "" : data.inspection().unlock().type().name()))));
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo leer la evidencia inicial", ex);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7).trim() : null;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).headers(ex.getHeaders()).body(Map.of("message", ex.getReason()));
    }

    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String, String>> invalidRequest() {
        return ResponseEntity.badRequest().body(Map.of("message", "Revisá el patrón, los importes y los datos de recepción"));
    }

    public record Request(@NotNull @Valid OrderController.CreateOrderRequest order, @NotNull Diagram diagram,
            @NotNull @Size(max = 30) List<@NotNull @Valid Item> items,
            @NotNull @Size(max = 60) List<@NotNull @Valid Mark> marks, @Valid ReceptionInspection inspection) {}
    public record Item(@NotBlank @Size(max = 32) String type, @NotBlank @Size(max = 180) String description,
            @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) java.math.BigDecimal quantity,
            @NotBlank @Size(max = 24) String condition, @Size(max = 2000) String notes) {}
    public record Mark(@NotNull View view, @NotNull Damage damage,
            @NotNull @Min(0) @Max(1000) Integer x, @NotNull @Min(0) @Max(1000) Integer y, @Size(max = 240) String note) {}
    public record Note(@NotBlank @Size(max = 2000) String text) {}
    public enum Diagram { MOVIL, NOTEBOOK }
    public enum View { FRENTE, DORSO, IZQUIERDO, DERECHO, SUPERIOR, INFERIOR }
    public enum Damage { ROTO, RAYADO, GOLPEADO, FALTANTE, HUMEDAD }
    private record FileFingerprint(String name, String sha256) {}
}
