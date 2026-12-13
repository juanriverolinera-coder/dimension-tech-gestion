package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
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
    private final ArcaInstallationRemoteVerificationService verification;

    public ArcaInstallationAdminController(AuthService auth,
            ArcaInstallationConfigurationService configuration,
            ArcaInstallationCredentialService credentials,
            ArcaInstallationRemoteVerificationService verification) {
        this.auth = auth;
        this.configuration = configuration;
        this.credentials = credentials;
        this.verification = verification;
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

    @ExceptionHandler(ArcaVerificationFailure.class)
    public ResponseEntity<Map<String, String>> verificationError(ArcaVerificationFailure failure) {
        return ResponseEntity.status(failure.getStatusCode())
                .body(Map.of("message", failure.getReason()));
    }

    @PostMapping("/verify")
    public ArcaInstallationRemoteVerificationService.VerificationResult verify(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireAdmin(authorization);
        ArcaInstallationRemoteVerificationService.VerificationResult result = verification.verify();
        verification.cleanupRetiredSecrets();
        return result;
    }

    @DeleteMapping("/credentials/pending")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void discardPendingCredentials(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireAdmin(authorization);
        verification.discardPendingCredentials();
        verification.cleanupRetiredSecrets();
    }

    @PostMapping("/credentials/cleanup")
    public int cleanupRetiredCredentials(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireAdmin(authorization);
        return verification.cleanupRetiredSecrets();
    }

    @PostMapping("/issuance/enable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void enableSandboxIssuance(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireAdmin(authorization);
        verification.enableSandboxIssuance();
    }

    @PostMapping("/issuance/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disableIssuance(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        requireAdmin(authorization);
        verification.disableIssuance();
    }

    private void requireAdmin(String authorization) {
        String token = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null;
        auth.requireAdministrator(auth.authenticate(token));
    }
}
