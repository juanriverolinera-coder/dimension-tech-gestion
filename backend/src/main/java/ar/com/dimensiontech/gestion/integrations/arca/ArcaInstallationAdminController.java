package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admin-only setup endpoints. No credential material is ever returned by this controller. */
@RestController
@RequestMapping("/api/v1/admin/integrations/arca")
public class ArcaInstallationAdminController {
    private final AuthService auth;
    private final ArcaInstallationConfigurationService configuration;
    private final ArcaInstallationCredentialService credentials;

    public ArcaInstallationAdminController(AuthService auth,
            ArcaInstallationConfigurationService configuration,
            ArcaInstallationCredentialService credentials) {
        this.auth = auth;
        this.configuration = configuration;
        this.credentials = credentials;
    }

    @GetMapping("/configuration")
    public ArcaInstallationConfigurationService.Configuration get(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireAdmin(authorization);
        return configuration.get();
    }

    @PutMapping("/configuration")
    @ResponseStatus(HttpStatus.OK)
    public ArcaInstallationConfigurationService.Configuration save(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody ArcaInstallationConfigurationService.UpdateCommand command) {
        requireAdmin(authorization);
        return configuration.save(command);
    }

    @PostMapping(value = "/credentials", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.OK)
    public ArcaInstallationCredentialService.CredentialStatus replaceCredentials(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestPart("certificate") MultipartFile certificate,
            @RequestPart("privateKey") MultipartFile privateKey) {
        requireAdmin(authorization);
        return credentials.replace(certificate, privateKey);
    }

    private void requireAdmin(String authorization) {
        String token = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null;
        auth.requireAdministrator(auth.authenticate(token));
    }
}
