package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/integrations/mercado-pago")
public class MercadoPagoInstallationController {
    private final MercadoPagoInstallation installation;
    private final AuthService auth;

    public MercadoPagoInstallationController(MercadoPagoInstallation installation, AuthService auth) {
        this.installation = installation;
        this.auth = auth;
    }

    @GetMapping
    public MercadoPagoInstallation.Status status(@RequestHeader(value = "Authorization", required = false) String authorization) {
        admin(authorization);
        return installation.status();
    }

    @PutMapping("/credentials")
    public MercadoPagoInstallation.Status save(@RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody Credentials credentials) {
        admin(authorization);
        return installation.save(credentials.accessToken(), credentials.publicKey(), credentials.environment());
    }

    @PostMapping("/verify")
    public MercadoPagoInstallation.Status verify(@RequestHeader(value = "Authorization", required = false) String authorization) {
        admin(authorization);
        return installation.verify();
    }

    @PutMapping("/enabled")
    public MercadoPagoInstallation.Status enable(@RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody Enabled change) {
        return installation.enable(change.enabled(), admin(authorization).userId());
    }

    private AuthService.SessionUser admin(String authorization) {
        var actor = auth.authenticate(authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null);
        auth.requireAdministrator(actor);
        return actor;
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason() == null
                ? "No se pudo configurar Mercado Pago" : error.getReason()));
    }

    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> invalidCredentials() {
        return ResponseEntity.badRequest().body(Map.of("message", "Ingresá un Access Token y una Public Key de hasta 512 caracteres"));
    }

    public record Credentials(@NotBlank @Size(max = 512) String accessToken, @NotBlank @Size(max = 512) String publicKey, String environment) {
        @Override public String toString() { return "Credentials[reservadas]"; }
    }
    public record Enabled(boolean enabled) {}
}
