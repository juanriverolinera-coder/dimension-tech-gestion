package ar.com.dimensiontech.gestion.interventions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class InterventionServicePolicyTest {
    private JdbcTemplate jdbc;
    private AuthService auth;
    private InterventionService service;
    private SessionUser technician;
    private UUID branchId;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        auth = mock(AuthService.class);
        service = new InterventionService(jdbc, auth);
        technician = new SessionUser(UUID.randomUUID(), UUID.randomUUID(), "tech@example.invalid", false);
        branchId = UUID.randomUUID();
    }

    @Test
    void rejectsUnsupportedInterventionTypesBeforeAnyPersistence() {
        var command = new InterventionService.CreateIntervention(
                "AJUSTE_INVENTADO", "Revisar equipo", "NORMAL", null, null);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.create(technician, UUID.randomUUID(), command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void rejectsInvalidPriorityBeforeAnyPersistence() {
        var command = new InterventionService.CreateIntervention(
                "REPARACION", "Reemplazo de módulo", "CRITICA", null, null);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.create(technician, UUID.randomUUID(), command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void rejectsEstimatedEndBeforeEstimatedStart() {
        var command = new InterventionService.CreateIntervention(
                "DIAGNOSTICO", "Diagnóstico inicial", "NORMAL",
                Instant.parse("2026-11-20T12:00:00Z"), Instant.parse("2026-11-20T11:00:00Z"));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.create(technician, UUID.randomUUID(), command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void workshopQueueRequiresBranchScopedPermissionBeforeReadingOrders() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(auth).requirePermission(technician, "intervenciones.ver", branchId);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.ordersForWorkshop(technician, branchId));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verify(auth).requirePermission(technician, "intervenciones.ver", branchId);
        verifyNoInteractions(jdbc);
    }
}
