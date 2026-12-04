package ar.com.dimensiontech.gestion.customers;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ar.com.dimensiontech.gestion.auth.AuthService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class CustomerAccountServicePermissionTest {
    @Mock private JdbcTemplate jdbc;
    @Mock private AuthService auth;
    @InjectMocks private CustomerAccountService service;

    @Test
    void customerDirectoryPermissionAloneCannotExposeFinancialAccount() {
        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), UUID.randomUUID(), "reception@dimension.test", false);
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(auth).requireAdministrator(actor);
        when(auth.effectivePermissions(actor, null)).thenReturn(List.of("clientes.ver"));

        assertThrows(ResponseStatusException.class,
                () -> service.statement(actor, UUID.randomUUID()));
        verifyNoInteractions(jdbc);
    }
}
