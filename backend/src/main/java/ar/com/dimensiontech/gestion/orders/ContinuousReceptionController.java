package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reception")
public class ContinuousReceptionController {
    private final ContinuousReceptionService reception;
    private final AuthService auth;

    public ContinuousReceptionController(ContinuousReceptionService reception, AuthService auth) {
        this.reception = reception;
        this.auth = auth;
    }

    @GetMapping("/search")
    public List<ContinuousReceptionService.Match> search(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId, @RequestParam String q) {
        return reception.search(auth.authenticate(bearer(authorization)), branchId, q);
    }

    @PostMapping("/registrations")
    @ResponseStatus(HttpStatus.CREATED)
    public ContinuousReceptionService.Selection register(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestBody ContinuousReceptionService.Registration request) {
        return reception.register(auth.authenticate(bearer(authorization)), request);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).headers(error.getHeaders()).body(
                Map.of("message", error.getReason() == null ? "No se pudo completar la recepción" : error.getReason()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Map<String, String>> invalidRequest() {
        return ResponseEntity.badRequest().body(Map.of("message", "Revisá los datos enviados para la recepción"));
    }

    private String bearer(String authorization) {
        return authorization != null && authorization.startsWith("Bearer ") ? authorization.substring(7).trim() : null;
    }
}
