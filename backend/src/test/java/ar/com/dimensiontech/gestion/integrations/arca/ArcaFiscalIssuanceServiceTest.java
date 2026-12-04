package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import org.springframework.jdbc.core.RowMapper;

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
    void returnsPersistedFiscalDocumentDetailsForConsultation() {
        UUID id = UUID.randomUUID();
        var expected = new ArcaFiscalIssuanceService.FiscalDocumentDetail(
                id, "HOMOLOGACION", 12, "11", 25, "AUTORIZADO", "12345678901234",
                java.time.LocalDate.of(2026, 12, 10), null, null, "Aprobado",
                java.time.Instant.parse("2026-11-27T10:00:00Z"),
                java.time.Instant.parse("2026-11-27T10:00:02Z"));
        when(jdbc.query(anyString(),
                org.mockito.ArgumentMatchers.<RowMapper<ArcaFiscalIssuanceService.FiscalDocumentDetail>>any(),
                any(Object[].class))).thenReturn(java.util.List.of(expected));

        assertEquals(expected, service.detail(id));
    }

    @Test
    void reportsMissingFiscalDocumentWhenConsultingUnknownId() {
        when(jdbc.query(anyString(),
                org.mockito.ArgumentMatchers.<RowMapper<ArcaFiscalIssuanceService.FiscalDocumentDetail>>any(),
                any(Object[].class))).thenReturn(java.util.List.of());

        assertThrows(ResponseStatusException.class, () -> service.detail(UUID.randomUUID()));
    }

    @Test
    void blocksIssuanceBeforeProviderCallWhenInstallationIsNotVerifiedAndEnabled() {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<ArcaFiscalIssuanceService.IssuanceResult>>any(),
                any(Object[].class))).thenReturn(java.util.List.of());
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(1))).thenReturn(0);
        var voucher = new ArcaGateway.AuthorizeVoucher("operation-key-123", 1, 1, 11, 0,
                java.time.LocalDate.of(2026, 11, 18), "PES", java.math.BigDecimal.ONE,
                "C", "5", "99", "0",
                java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO,
                java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO,
                java.util.List.of());
        var command = new ArcaFiscalIssuanceService.EmissionCommand(
                UUID.randomUUID(), UUID.randomUUID(), 1, "operation-key-123", voucher);

        assertThrows(ResponseStatusException.class, () -> service.issue(command));

        verifyNoInteractions(gateway);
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
