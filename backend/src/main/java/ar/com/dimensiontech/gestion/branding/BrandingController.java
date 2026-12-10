package ar.com.dimensiontech.gestion.branding;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/config/branding")
public class BrandingController {
    private final BrandingService service;
    private final AuthService auth;

    public BrandingController(BrandingService service, AuthService auth) {
        this.service = service;
        this.auth = auth;
    }

    @GetMapping
    public ResponseEntity<BrandingService.Branding> branding() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.get());
    }

    @GetMapping("/logos/{variant}")
    public ResponseEntity<byte[]> logo(@PathVariable String variant) {
        var logo = service.logo(variant);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(logo.mime()))
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", "sandbox; default-src 'none'; style-src 'unsafe-inline'")
                .body(logo.bytes());
    }

    @PutMapping
    public BrandingService.Branding update(@RequestHeader(value = "Authorization", required = false) String token,
                                          @RequestBody @Valid Details details) {
        return service.update(administrator(token), details);
    }

    @PutMapping(value = "/logos/{variant}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public BrandingService.Branding upload(@RequestHeader(value = "Authorization", required = false) String token,
                                          @PathVariable String variant, @RequestPart("archivo") MultipartFile file) {
        return service.upload(administrator(token), variant, file);
    }

    private AuthService.SessionUser administrator(String authorization) {
        var actor = auth.authenticate(authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null);
        auth.requireAdministrator(actor);
        return actor;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    ResponseEntity<Map<String, String>> validationError() {
        return ResponseEntity.badRequest().body(Map.of("message", "Revisá el nombre comercial y la longitud de los datos de marca."));
    }

    public record Details(@NotBlank @Size(max = 120) String commercialName,
                          @NotNull @Size(max = 160) String slogan,
                          @NotNull @Size(max = 1000) String receiptFooter) {}
}
