package ar.com.dimensiontech.gestion.health;

import java.time.Instant;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/health")
public class HealthController {
    private final DatabaseReadinessService databaseReadinessService;

    public HealthController(DatabaseReadinessService databaseReadinessService) {
        this.databaseReadinessService = databaseReadinessService;
    }

    @GetMapping
    public HealthResponse liveness() {
        return new HealthResponse("UP", "dimension-tech-backend", Instant.now());
    }

    @GetMapping("/ready")
    public ResponseEntity<ReadinessResponse> readiness() {
        boolean databaseReady = databaseReadinessService.isDatabaseReady();
        ReadinessResponse body = new ReadinessResponse(
                databaseReady ? "READY" : "NOT_READY",
                databaseReady,
                Instant.now()
        );
        return ResponseEntity.status(databaseReady ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .body(body);
    }

    public record HealthResponse(String status, String service, Instant checkedAt) {}
    public record ReadinessResponse(String status, boolean database, Instant checkedAt) {}
}
