package ar.com.dimensiontech.gestion.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class AuthController {
    private final AuthService auth;

    public AuthController(AuthService auth) { this.auth = auth; }

    @PostMapping("/auth/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        var result = auth.login(request.email(), request.password(), request.deviceFingerprint(),
                request.deviceName(), request.devicePlatform(), request.pairingCode());
        var access = result.mustChangeCredential() ? new SessionAccess(java.util.List.of(), null) : me("Bearer " + result.accessToken());
        return new LoginResponse(result.accessToken(), result.sessionId(), result.expiresAt(), result.mustChangeCredential(),
                access.permissions(), access.workContext());
    }

    @PostMapping("/auth/terminal-status")
    public Map<String, Boolean> terminalStatus(@Valid @RequestBody TerminalStatusRequest request) {
        return Map.of("recognized", auth.isTerminalRecognized(request.deviceFingerprint(), request.devicePlatform()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> accessError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).headers(error.getHeaders()).body(
                Map.of("message", error.getReason() == null ? "No se pudo completar la operación." : error.getReason()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> invalidForm() {
        return Map.of("message", "Revisá los datos del formulario y completá los campos obligatorios.");
    }

    @GetMapping("/auth/me")
    public SessionAccess me(@RequestHeader(value = "Authorization", required = false) String authorization) {
        var actor = auth.authenticate(bearer(authorization));
        return new SessionAccess(auth.effectivePermissions(actor, null), auth.workContext(actor));
    }

    public record SessionAccess(java.util.List<String> permissions, AuthService.WorkContext workContext) {}
    public record LoginResponse(String accessToken, UUID sessionId, java.time.Instant expiresAt, boolean mustChangeCredential,
                                java.util.List<String> permissions, AuthService.WorkContext workContext) {}

    @GetMapping("/auth/me/context")
    public AuthService.WorkContext workContext(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        return auth.workContext(auth.authenticate(bearer(authorization)));
    }

    @GetMapping("/auth/me/permissions")
    public java.util.List<String> permissions(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(required = false) UUID branchId) {
        return auth.effectivePermissions(auth.authenticate(bearer(authorization)), branchId);
    }

    @PostMapping("/auth/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestHeader(value = "Authorization", required = false) String authorization) {
        auth.logout(auth.authenticate(bearer(authorization)));
    }

    @PostMapping("/auth/change-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@RequestHeader(value = "Authorization", required = false) String authorization,
                               @Valid @RequestBody ChangePasswordRequest request) {
        auth.changeOwnPassword(auth.authenticate(bearer(authorization)), request.currentPassword(), request.newPassword());
    }

    @PostMapping("/admin/users")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthService.CreatedUser createUser(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CreateUserRequest request) {
        return auth.createEmployeeUser(auth.authenticate(bearer(authorization)),
                new AuthService.CreateUserCommand(request.personId(), request.employeeId(),
                        request.email(), request.positionId(), request.branchId()));
    }

    @PostMapping("/admin/users/{userId}/branch-transfer")
    public AuthService.EmployeeBranchTransfer transferEmployeeBranch(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID userId,
            @Valid @RequestBody TransferEmployeeBranchRequest request) {
        return auth.transferEmployeeBranch(auth.authenticate(bearer(authorization)), userId,
                request.branchId(), request.reason());
    }

    @PostMapping("/admin/users/{userId}/position")
    public AuthService.EmployeePositionChange changeEmployeePosition(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID userId,
            @Valid @RequestBody ChangeEmployeePositionRequest request) {
        return auth.changeEmployeePosition(auth.authenticate(bearer(authorization)), userId,
                request.positionId(), request.reason());
    }

    @PostMapping("/admin/users/{userId}/reset-credential")
    public AuthService.ResetCredential resetCredential(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID userId) {
        return auth.resetEmployeeCredential(auth.authenticate(bearer(authorization)), userId);
    }

    @PostMapping("/admin/users/{userId}/deactivate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID userId) {
        auth.deactivateEmployeeUser(auth.authenticate(bearer(authorization)), userId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record TerminalStatusRequest(@NotBlank @Size(max = 160) String deviceFingerprint,
                                        @NotBlank @Size(max = 20) String devicePlatform) {}
    public record LoginRequest(@NotBlank @Email @Size(max = 254) String email,
                               @NotBlank @Size(max = 128) String password,
                               @Size(max = 160) String deviceFingerprint,
                               @Size(max = 100) String deviceName,
                               @Size(max = 20) String devicePlatform,
                               @Size(max = 32) String pairingCode) {}
    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank @Size(min = 12, max = 128) String newPassword) {}
    public record CreateUserRequest(@NotNull UUID personId, @NotNull UUID employeeId,
                                    @NotBlank @Email @Size(max = 254) String email,
                                    @NotNull UUID positionId, @NotNull UUID branchId) {}
    public record TransferEmployeeBranchRequest(@NotNull UUID branchId,
                                                @Size(max = 240) String reason) {}
    public record ChangeEmployeePositionRequest(@NotNull UUID positionId,
                                                @Size(max = 240) String reason) {}
}
