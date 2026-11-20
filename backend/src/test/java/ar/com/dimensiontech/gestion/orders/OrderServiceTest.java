package ar.com.dimensiontech.gestion.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class OrderServiceTest {
    private final JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
    private final AuthService auth = org.mockito.Mockito.mock(AuthService.class);
    private final OrderService service = new OrderService(jdbc, auth);
    private final AuthService.SessionUser actor = new AuthService.SessionUser(
            UUID.fromString("10000000-0000-4000-8000-000000000001"),
            UUID.fromString("10000000-0000-4000-8000-000000000002"),
            "reception-test@example.invalid", false);
    private final UUID branchId = UUID.fromString("30000000-0000-4000-8000-000000000001");

    @Test
    void rejectsReceptionWhenDiagnosticOrDataConsentIsNotAffirmative() {
        OrderService.CreateOrder command = new OrderService.CreateOrder(
                branchId,
                UUID.fromString("30000000-0000-4000-8000-000000000002"),
                UUID.fromString("30000000-0000-4000-8000-000000000003"),
                UUID.fromString("30000000-0000-4000-8000-000000000004"),
                "NORMAL", "MOSTRADOR", null, "No enciende", null, null,
                false, false, true, "RECEPCION-1", null);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.create(actor, command, "reception-consent-001"));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void requiresAnIdempotencyKeyBeforePersistingAnIntake() {
        OrderService.CreateOrder command = new OrderService.CreateOrder(
                branchId,
                UUID.fromString("30000000-0000-4000-8000-000000000002"),
                UUID.fromString("30000000-0000-4000-8000-000000000003"),
                UUID.fromString("30000000-0000-4000-8000-000000000004"),
                "NORMAL", "MOSTRADOR", null, "No enciende", null, null,
                false, true, true, "RECEPCION-1", null);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.create(actor, command, " "));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(auth).requirePermission(actor, "ordenes.crear", branchId);
        verifyNoInteractions(jdbc);
    }
}
