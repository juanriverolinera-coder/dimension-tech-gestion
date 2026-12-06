package ar.com.dimensiontech.gestion.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class FirstAdministratorBootstrapControllerTest {

    private FirstAdministratorBootstrapController.BootstrapRequest validRequest(String password) {
        return new FirstAdministratorBootstrapController.BootstrapRequest(
                "Admin", "Inicial", "admin@example.com", password,
                "Razón social a completar", "Dimensión Tech", "CASEROS",
                "Dimensión Tech - Caseros", null, "Caseros", "Buenos Aires");
    }

    @Test
    void bootstrapIsDisabledWithoutInstallationSecret() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        FirstAdministratorBootstrapController controller =
                new FirstAdministratorBootstrapController(jdbc, mock(CredentialEncoder.class), "");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.createFirstAdministrator("any-token", validRequest("ClaveSegura2026")));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsIncorrectInstallationSecretBeforeAccessingDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        FirstAdministratorBootstrapController controller =
                new FirstAdministratorBootstrapController(
                        jdbc, mock(CredentialEncoder.class), "a-very-long-installation-secret-with-32-chars");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.createFirstAdministrator("wrong-secret", validRequest("ClaveSegura2026")));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsWeakInitialPasswordBeforeAccessingDatabase() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        String token = "a-very-long-installation-secret-with-32-chars";
        FirstAdministratorBootstrapController controller =
                new FirstAdministratorBootstrapController(jdbc, mock(CredentialEncoder.class), token);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.createFirstAdministrator(token, validRequest("weak")));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc);
    }
}
