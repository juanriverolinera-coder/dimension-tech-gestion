package ar.com.dimensiontech.gestion.configuration;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class ConfigurationAccess {
    public static final String MANAGE = "configuracion.administrar";
    private final AuthService auth;

    public ConfigurationAccess(AuthService auth) {
        this.auth = auth;
    }

    public SessionUser administrator(String authorization) {
        return administrator(authorization, null);
    }

    public SessionUser administrator(String authorization, UUID branchId) {
        var actor = auth.authenticate(bearer(authorization));
        auth.requirePermission(actor, MANAGE, branchId);
        return actor;
    }

    public static String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7).trim() : null;
    }
}
