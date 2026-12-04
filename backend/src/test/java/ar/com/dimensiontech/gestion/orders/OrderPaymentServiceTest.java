package ar.com.dimensiontech.gestion.orders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class OrderPaymentServiceTest {
    private final JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
    private final AuthService auth = org.mockito.Mockito.mock(AuthService.class);
    private final OrderPaymentService service = new OrderPaymentService(jdbc, auth);
    private final AuthService.SessionUser actor = new AuthService.SessionUser(
            UUID.fromString("10000000-0000-4000-8000-000000000001"),
            UUID.fromString("10000000-0000-4000-8000-000000000002"),
            "cash-test@example.invalid", false);

    @Test
    void rejectsMissingCashSessionBeforeDatabaseAccess() {
        var command = new OrderPaymentService.CollectCommand(
                null, UUID.randomUUID(), new BigDecimal("10.00"), "order-payment-001");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.collect(actor, UUID.randomUUID(), command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void rejectsNonPositiveCollectionAmountBeforeDatabaseAccess() {
        var command = new OrderPaymentService.CollectCommand(
                UUID.randomUUID(), UUID.randomUUID(), BigDecimal.ZERO, "order-payment-002");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.collect(actor, UUID.randomUUID(), command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void requiresAnIdempotencyKeyBeforeDatabaseAccess() {
        var command = new OrderPaymentService.CollectCommand(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("10.00"), " ");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.collect(actor, UUID.randomUUID(), command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void rejectsAmountsWithMoreThanTwoDecimalPlacesBeforeDatabaseAccess() {
        var command = new OrderPaymentService.CollectCommand(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("10.001"), "order-payment-003");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.collect(actor, UUID.randomUUID(), command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc, auth);
    }

    @Test
    void rejectsIdempotencyKeysLongerThanTheDatabaseLimitBeforeDatabaseAccess() {
        var command = new OrderPaymentService.CollectCommand(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("10.00"), "x".repeat(129));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.collect(actor, UUID.randomUUID(), command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc, auth);
    }
}
