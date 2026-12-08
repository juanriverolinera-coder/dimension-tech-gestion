package ar.com.dimensiontech.gestion.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class ManagementReportsControllerTest {

    @Test
    void requiresAdministratorAndRejectsPeriodsLongerThan367Days() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        AuthService auth = org.mockito.Mockito.mock(AuthService.class);
        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), UUID.randomUUID(), "admin@example.invalid", false);
        when(auth.authenticate("test-token")).thenReturn(actor);
        ManagementReportsController controller = new ManagementReportsController(jdbc, auth);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.summary("Bearer test-token",
                        LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 3), null));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(auth).requireAdministrator(actor);
        verifyNoInteractions(jdbc);
    }

    @Test
    void nonAdministratorCannotReadManagementReportsEvenForValidPeriod() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        AuthService auth = org.mockito.Mockito.mock(AuthService.class);
        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), UUID.randomUUID(), "employee@example.invalid", false);
        when(auth.authenticate("employee-token")).thenReturn(actor);
        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(auth).requireAdministrator(actor);
        ManagementReportsController controller = new ManagementReportsController(jdbc, auth);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.summary("Bearer employee-token",
                        LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 7), UUID.randomUUID()));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsInvertedDateRange() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        AuthService auth = org.mockito.Mockito.mock(AuthService.class);
        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), UUID.randomUUID(), "admin@example.invalid", false);
        when(auth.authenticate("test-token")).thenReturn(actor);
        ManagementReportsController controller = new ManagementReportsController(jdbc, auth);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.summary("Bearer test-token",
                        LocalDate.of(2026, 11, 28), LocalDate.of(2026, 11, 27), null));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verify(auth).requireAdministrator(actor);
        verifyNoInteractions(jdbc);
    }

    @Test
    void rankingsRejectNonAdministratorBeforeQueryingDatabase() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        AuthService auth = org.mockito.Mockito.mock(AuthService.class);
        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), UUID.randomUUID(), "employee@example.invalid", false);
        when(auth.authenticate("employee-token")).thenReturn(actor);
        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(auth).requireAdministrator(actor);
        ManagementReportsController controller = new ManagementReportsController(jdbc, auth);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> controller.rankings("Bearer employee-token", LocalDate.of(2026,12,1),
                        LocalDate.of(2026,12,7), null)).getStatusCode());
        verifyNoInteractions(jdbc);
    }
}
