package ar.com.dimensiontech.gestion.budgets;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class TariffServicePolicyTest {
    private JdbcTemplate jdbc;
    private AuthService auth;
    private TariffService tariffs;
    private SessionUser cashier;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        auth = mock(AuthService.class);
        tariffs = new TariffService(jdbc, auth);
        cashier = new SessionUser(UUID.randomUUID(), UUID.randomUUID(), "cashier@example.invalid", false);
    }

    @Test
    void tariffVersionCreationRequiresAdministratorBeforeDatabaseAccess() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(auth).requireAdministrator(cashier);

        assertThrows(ResponseStatusException.class, () -> tariffs.createVersion(cashier, UUID.randomUUID(),
                new TariffService.CreateTariffVersion("ARS", "IMPORTE_DIRECTO", null, "test",
                        List.of(new TariffService.TariffDetailInput("MODULO", "Cambio de módulo",
                                null, null, null, new BigDecimal("100.00"))))));
        assertThrows(ResponseStatusException.class, () -> tariffs.administration(cashier));
        assertThrows(ResponseStatusException.class, () -> tariffs.savePrices(cashier, List.of()));
        verify(auth, times(3)).requireAdministrator(cashier);
        verifyNoInteractions(jdbc);
    }

    @Test
    void unsupportedFormulaIsRejectedInsteadOfSilentlyPersisted() {
        assertThrows(ResponseStatusException.class, () -> tariffs.createVersion(cashier, UUID.randomUUID(),
                new TariffService.CreateTariffVersion("ARS", "PORCENTAJE", null, "test",
                        List.of(new TariffService.TariffDetailInput("MODULO", "Cambio de módulo",
                                null, null, null, new BigDecimal("100.00"))))));
        verifyNoInteractions(jdbc);
    }

    @Test
    void tariffVersionRequiresAtLeastOneDetail() {
        assertThrows(ResponseStatusException.class, () -> tariffs.createVersion(cashier, UUID.randomUUID(),
                new TariffService.CreateTariffVersion("ARS", "IMPORTE_DIRECTO", null, "test", List.of())));
        verifyNoInteractions(jdbc);
    }
}
