package ar.com.dimensiontech.gestion.budgets;

import ar.com.dimensiontech.gestion.auth.AuthService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import java.util.Map;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/tariffs/catalog/import")
public class LaborImportController {
    private final LaborImportService importer;
    private final AuthService auth;

    public LaborImportController(LaborImportService importer, AuthService auth) {
        this.importer = importer;
        this.auth = auth;
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> problem(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("detail",
                error.getReason() == null ? "No se pudo importar la planilla." : error.getReason()));
    }

    @PostMapping("/preview")
    public LaborImportService.Summary preview(@RequestHeader("Authorization") String header,
                                               @RequestParam MultipartFile file) {
        return importer.process(auth.authenticate(header.startsWith("Bearer ") ? header.substring(7).trim() : null), file, null);
    }

    @PostMapping("/confirm")
    public LaborImportService.Summary confirm(@RequestHeader("Authorization") String header,
            @RequestParam MultipartFile file, @RequestParam String revision) {
        return importer.process(auth.authenticate(header.startsWith("Bearer ") ? header.substring(7).trim() : null), file, revision);
    }
}
