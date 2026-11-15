package ar.com.dimensiontech.gestion.auth;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

/** Regression test for administrator aliases used by account administration. */
class AuthAdministratorRoleAliasTest {

    @Test
    void secondaryAdministratorCanCreateEmployeeAccount() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class)))
                .thenReturn(1);

        AuthService service = new AuthService(
                jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        AuthService.SessionUser secondaryAdmin = new AuthService.SessionUser(
                UUID.randomUUID(), UUID.randomUUID(), "admin-secundario@example.invalid", false);

        AuthService.CreatedUser created = service.createEmployeeUser(
                secondaryAdmin,
                new AuthService.CreateUserCommand(
                        UUID.randomUUID(), UUID.randomUUID(), "empleado@example.invalid",
                        UUID.randomUUID(), UUID.randomUUID()));

        assertNotNull(created);
        assertNotNull(created.userId());
        assertNotNull(created.temporaryCredential());
        assertTrue(created.temporaryCredential().length() >= 16);
        verify(jdbc).queryForObject(
                argThat(sql -> sql.contains("'ADMIN_SECUNDARIO'")
                        && sql.contains("'ADMINISTRADOR_SECUNDARIO'")),
                eq(Integer.class), any(Object[].class));
    }
}
