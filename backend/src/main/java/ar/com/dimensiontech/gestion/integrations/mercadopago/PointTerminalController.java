package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only discovery endpoint; it never exposes credentials or terminal serials beyond provider IDs. */
@RestController
@RequestMapping("/api/v1/point-terminals")
public class PointTerminalController {
    private final PointTerminalDiscoveryService terminals;
    private final AuthService auth;

    public PointTerminalController(PointTerminalDiscoveryService terminals, AuthService auth) {
        this.terminals = terminals;
        this.auth = auth;
    }

    @GetMapping
    public PointTerminalDiscoveryService.TerminalPage list(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam(defaultValue = "0") @Min(0) int offset,
            @RequestParam(defaultValue = "50") @Min(1) @Max(50) int limit) {
        auth.authenticate(bearer(authorization));
        return terminals.list(offset, limit);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }
}
