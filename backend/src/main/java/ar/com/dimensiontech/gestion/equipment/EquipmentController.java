package ar.com.dimensiontech.gestion.equipment;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/equipment")
public class EquipmentController {
    private final EquipmentService equipment;
    private final AuthService auth;

    public EquipmentController(EquipmentService equipment, AuthService auth) {
        this.equipment = equipment;
        this.auth = auth;
    }

    @GetMapping("/catalog")
    public EquipmentService.Catalog catalog(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return equipment.catalog(auth.authenticate(bearer(authorization)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EquipmentService.Equipment create(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CreateEquipmentRequest request) {
        return equipment.create(auth.authenticate(bearer(authorization)),
                new EquipmentService.CreateEquipment(request.typeId(), request.brandId(), request.modelId(),
                        request.manufacturerModel(), request.color(), request.capacity(),
                        request.serialNumber(), request.notes()));
    }

    public record NewEntry(@jakarta.validation.constraints.NotBlank @Size(max = 100) String name) {}

    @PostMapping("/brands")
    @ResponseStatus(HttpStatus.CREATED)
    public EquipmentService.Brand brand(@RequestHeader("Authorization") String authorization,
                                         @Valid @RequestBody NewEntry request) {
        return equipment.brand(auth.authenticate(bearer(authorization)), request.name().strip());
    }

    @PostMapping("/brands/{brandId}/models")
    @ResponseStatus(HttpStatus.CREATED)
    public EquipmentService.Model model(@RequestHeader("Authorization") String authorization,
                                         @PathVariable UUID brandId, @Valid @RequestBody NewEntry request) {
        return equipment.model(auth.authenticate(bearer(authorization)), brandId, request.name().strip());
    }

    @PostMapping("/types")
    @ResponseStatus(HttpStatus.CREATED)
    public EquipmentService.EquipmentType createType(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody NewType request) {
        return equipment.createType(auth.authenticate(bearer(authorization)), request.name(), request.requiresImei());
    }

    @PostMapping("/customers/{customerId}")
    @ResponseStatus(HttpStatus.CREATED)
    public EquipmentService.Equipment createForCustomer(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID customerId, @Valid @RequestBody CreateEquipmentRequest request) {
        return equipment.createForCustomer(auth.authenticate(bearer(authorization)), customerId,
                new EquipmentService.CreateEquipment(request.typeId(), request.brandId(), request.modelId(),
                        request.manufacturerModel(), request.color(), request.capacity(), request.serialNumber(), request.notes()));
    }

    public record NewType(@jakarta.validation.constraints.NotBlank @Size(max = 80) String name, boolean requiresImei) {}

    @GetMapping
    public java.util.List<EquipmentService.Equipment> list(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "50") int limit) {
        return equipment.list(auth.authenticate(bearer(authorization)), search, limit);
    }

    @PutMapping("/{equipmentId}")
    public EquipmentService.Equipment update(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID equipmentId,
            @Valid @RequestBody CreateEquipmentRequest request) {
        return equipment.update(auth.authenticate(bearer(authorization)), equipmentId,
                new EquipmentService.CreateEquipment(request.typeId(), request.brandId(), request.modelId(),
                        request.manufacturerModel(), request.color(), request.capacity(),
                        request.serialNumber(), request.notes()));
    }

    @GetMapping("/{equipmentId}")
    public EquipmentService.Equipment get(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID equipmentId) {
        return equipment.get(auth.authenticate(bearer(authorization)), equipmentId);
    }

    @GetMapping("/{equipmentId}/detail")
    public EquipmentService.EquipmentDetail detail(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID equipmentId) {
        return equipment.detail(auth.authenticate(bearer(authorization)), equipmentId);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> equipmentError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).headers(error.getHeaders()).body(
                Map.of("message", error.getReason() == null ? "No se pudo completar la operación" : error.getReason()));
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreateEquipmentRequest(@NotNull UUID typeId, @NotNull UUID brandId, UUID modelId,
                                         @Size(max = 160) String manufacturerModel,
                                         @Size(max = 48) String color, @Size(max = 32) String capacity,
                                         @Size(max = 100) String serialNumber, String notes) {}
}
