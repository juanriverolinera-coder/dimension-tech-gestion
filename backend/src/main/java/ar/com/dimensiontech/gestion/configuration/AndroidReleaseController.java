package ar.com.dimensiontech.gestion.configuration;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.util.Map;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/app")
public class AndroidReleaseController {
    private final AndroidReleaseService releases;
    private final ConfigurationAccess access;
    private final AuthService auth;

    public AndroidReleaseController(AndroidReleaseService releases, ConfigurationAccess access, AuthService auth) {
        this.releases = releases;
        this.access = access;
        this.auth = auth;
    }

    @GetMapping("/version")
    public ResponseEntity<AndroidReleaseService.Version> version() {
        var version = releases.version();
        return version == null ? ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build()
                : ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(version);
    }

    @PostMapping(value = "/releases", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public AndroidReleaseService.Version publish(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            MultipartHttpServletRequest request) {
        var actor = access.administrator(authorization);
        var file = request.getFile("apk");
        String name = request.getParameter("versionName");
        String notes = request.getParameter("notes");
        String mandatory = request.getParameter("mandatory");
        if (file == null || name == null || notes == null
                || (mandatory != null && !mandatory.equals("true") && !mandatory.equals("false"))) {
            throw invalidMetadata();
        }
        int code;
        try {
            code = Integer.parseInt(request.getParameter("versionCode"));
        } catch (NumberFormatException error) {
            throw invalidMetadata();
        }
        return releases.publish(actor, file, code, name, notes, "true".equals(mandatory));
    }

    private ResponseStatusException invalidMetadata() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Revisá los datos de la versión Android.");
    }

    @GetMapping("/download")
    public ResponseEntity<FileSystemResource> download(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = "X-Terminal-Token", required = false) String terminal,
            @RequestParam(required = false) Integer versionCode) {
        authorizeDownload(authorization, terminal);
        var file = releases.download(versionCode);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType("application/vnd.android.package-archive"))
                .contentLength(file.version().sizeBytes())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("dimension-tech-" + file.version().versionCode() + ".apk").build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(new FileSystemResource(file.path()));
    }

    private void authorizeDownload(String authorization, String terminal) {
        var bearer = ConfigurationAccess.bearer(authorization);
        if (bearer != null) {
            try {
                auth.authenticate(bearer);
                return;
            } catch (ResponseStatusException error) {
                if (error.getStatusCode().value() != 401) throw error;
            }
        }
        if (terminal != null && !terminal.isBlank()) {
            if (terminal.length() <= 160 && auth.isTerminalRecognized(terminal, "ANDROID")) return;
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La terminal Android no está autorizada.");
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Iniciá sesión o usá una terminal Android autorizada.");
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Map<String, String>> tooLarge() {
        return error(new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "El APK supera el límite de 150 MB."));
    }

    @ExceptionHandler({org.springframework.web.bind.MissingServletRequestParameterException.class,
            org.springframework.web.multipart.support.MissingServletRequestPartException.class,
            org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    ResponseEntity<Map<String, String>> invalid() {
        return error(invalidMetadata());
    }
}
