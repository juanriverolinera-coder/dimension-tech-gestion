package ar.com.dimensiontech.gestion.health;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class HealthControllerTest {
    @Test
    void livenessReportsServiceAsUp() {
        HealthController controller = new HealthController(new DatabaseReadinessServiceStub(true));

        HealthController.HealthResponse response = controller.liveness();

        assertEquals("UP", response.status());
        assertEquals("dimension-tech-backend", response.service());
        assertNotNull(response.checkedAt());
    }

    @Test
    void readinessIsUnavailableWhenDatabaseIsDown() {
        HealthController controller = new HealthController(new DatabaseReadinessServiceStub(false));

        ResponseEntity<HealthController.ReadinessResponse> response = controller.readiness();

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals(false, response.getBody().database());
    }

    @Test
    void readinessIsOkWhenDatabaseIsAvailable() {
        HealthController controller = new HealthController(new DatabaseReadinessServiceStub(true));

        ResponseEntity<HealthController.ReadinessResponse> response = controller.readiness();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(true, response.getBody().database());
    }

    private static final class DatabaseReadinessServiceStub extends DatabaseReadinessService {
        private final boolean ready;

        private DatabaseReadinessServiceStub(boolean ready) {
            super(null);
            this.ready = ready;
        }

        @Override
        public boolean isDatabaseReady() {
            return ready;
        }
    }
}
