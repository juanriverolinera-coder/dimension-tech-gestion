package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class PointTerminalAssignmentServiceTest {
    private JdbcTemplate jdbc;
    private AuthService auth;
    private PointTerminalAssignmentService service;
    private SessionUser actor;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        auth = mock(AuthService.class);
        var mercadoPago = new IntegrationProperties.MercadoPago(
                true, "sandbox", "https://api.mercadopago.com", "MP_ACCESS_TOKEN",
                "MP_WEBHOOK_SECRET", "sandbox-account", null);
        service = new PointTerminalAssignmentService(jdbc, auth,
                new IntegrationProperties(null, mercadoPago));
        actor = new SessionUser(UUID.randomUUID(), UUID.randomUUID(), "admin@example.test", false);
    }

    @Test
    void rejectsLinkWithoutAProviderDiscoveredTerminal() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.link(actor,
                        new PointTerminalAssignmentService.LinkCommand(UUID.randomUUID(), UUID.randomUUID()), null));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void requiresAdministratorBeforeDatabaseAccess() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "admin only"))
                .when(auth).requireAdministrator(actor);
        var terminal = new PointTerminalDiscoveryService.Terminal(
                "NEWLAND_N950__SERIAL", "NEWLAND_N950", "1", "2", "3", "PDV");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.link(actor,
                        new PointTerminalAssignmentService.LinkCommand(UUID.randomUUID(), UUID.randomUUID()),
                        terminal));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        assertThrows(ResponseStatusException.class, () -> service.register(actor,
                new PointTerminalAssignmentService.LinkCommand(UUID.randomUUID(), UUID.randomUUID()),
                "PAX_A910__001", "Point Smart"));
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsBlankUnlinkIdentifierWithoutDatabaseAccess() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.unlink(actor, " "));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(jdbc);
    }
}
