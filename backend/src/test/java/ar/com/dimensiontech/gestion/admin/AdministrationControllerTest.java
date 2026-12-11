package ar.com.dimensiontech.gestion.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class AdministrationControllerTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AuthService auth = mock(AuthService.class);
    private final AdministrationController controller =
            new AdministrationController(jdbc, auth, new SessionTokenGenerator(), new EmployeeRegistration(jdbc, auth));
    private final UUID employeeId = UUID.randomUUID();
    private final AuthService.SessionUser actor =
            new AuthService.SessionUser(UUID.randomUUID(), UUID.randomUUID(), "usuario@example.test", false);

    @Test
    void administratorCanUnlockAndAuditEmployeeAccount() {
        when(auth.authenticate("session")).thenReturn(actor);
        when(jdbc.update(contains("UPDATE dimension_tech.usuarios"), eq(employeeId))).thenReturn(1);

        controller.unlockEmployee("Bearer session", employeeId);

        verify(auth).requireAdministrator(actor);
        verify(jdbc).update(contains("INSERT INTO dimension_tech.auditoria_eventos"),
                any(UUID.class), eq(actor.userId()), eq("CUENTA_EMPLEADO_DESBLOQUEADA"),
                eq("empleados"), eq(employeeId), eq("Restablecimiento administrativo del bloqueo por intentos fallidos"));
    }

    @Test
    void administratorCannotUnlockEmployeeWithoutAccount() {
        when(auth.authenticate("session")).thenReturn(actor);

        var denied = assertThrows(ResponseStatusException.class,
                () -> controller.unlockEmployee("Bearer session", employeeId));

        assertEquals(HttpStatus.NOT_FOUND, denied.getStatusCode());
    }

    @Test
    void nonAdministratorCannotChangeAccountOrAuditSuccessfulUnlock() {
        when(auth.authenticate("session")).thenReturn(actor);
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(auth).requireAdministrator(actor);

        var denied = assertThrows(ResponseStatusException.class,
                () -> controller.unlockEmployee("Bearer session", employeeId));

        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void nonAdministratorCannotRevokeOrReactivateDevice() {
        when(auth.authenticate("session")).thenReturn(actor);
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(auth).requireAdministrator(actor);
        UUID deviceId = UUID.randomUUID();

        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> controller.revokeDevice("Bearer session", deviceId)).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> controller.reactivateDevice("Bearer session", deviceId)).getStatusCode());
        verifyNoInteractions(jdbc);
    }
}
