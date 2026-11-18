package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

class ArcaFiscalIssuanceServiceTest {
    private JdbcTemplate jdbc;
    private ArcaGateway gateway;
    private ArcaFiscalIssuanceService service;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        gateway = mock(ArcaGateway.class);
        service = new ArcaFiscalIssuanceService(jdbc, gateway, mock(ArcaFiscalCatalogService.class), mock(PlatformTransactionManager.class));
    }

    @Test
    void rejectsMissingIdempotencyKeyBeforeDatabaseOrProviderAccess() {
        var command = new ArcaFiscalIssuanceService.EmissionCommand(
                UUID.randomUUID(), UUID.randomUUID(), 1, null, null);

        assertThrows(ResponseStatusException.class, () -> service.issue(command));

        verifyNoInteractions(jdbc, gateway);
    }

    @Test
    void rejectsMismatchBetweenOperationKeyAndGatewayPayload() {
        var command = new ArcaGateway.AuthorizeVoucher("different-key", 1, 1, 1, 1,
                java.time.LocalDate.of(2026, 11, 18), "PES", java.math.BigDecimal.ONE,
                "A", "1", "80", "20111111112",
                java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO,
                java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO,
                java.util.List.of());
        var emission = new ArcaFiscalIssuanceService.EmissionCommand(
                UUID.randomUUID(), UUID.randomUUID(), 1, "operation-key-123", command);

        assertThrows(ResponseStatusException.class, () -> service.issue(emission));

        verifyNoInteractions(jdbc, gateway);
    }
}
