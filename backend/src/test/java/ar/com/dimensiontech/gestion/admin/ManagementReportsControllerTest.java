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
    void shortagesRequireAnAdministratorBeforeQueryingInventory() {
        var jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        var auth = org.mockito.Mockito.mock(AuthService.class);
        var actor = new AuthService.SessionUser(UUID.randomUUID(), UUID.randomUUID(), "staff@example.invalid", false);
        when(auth.authenticate("staff")).thenReturn(actor);
        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN)).when(auth).requireAdministrator(actor);
        var controller = new ManagementReportsController(jdbc, auth);
        assertThrows(ResponseStatusException.class, () -> controller.shortages("Bearer staff", null));
        verifyNoInteractions(jdbc);
    }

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
        verify(auth).managementReportBranch(actor, null);
        verifyNoInteractions(jdbc);
    }

    @Test
    void nonAdministratorCannotReadManagementReportsEvenForValidPeriod() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        AuthService auth = org.mockito.Mockito.mock(AuthService.class);
        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), UUID.randomUUID(), "employee@example.invalid", false);
        when(auth.authenticate("employee-token")).thenReturn(actor);
        when(auth.managementReportBranch(org.mockito.ArgumentMatchers.eq(actor), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN));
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
        verify(auth).managementReportBranch(actor, null);
        verifyNoInteractions(jdbc);
    }

    @Test
    void rankingsRejectNonAdministratorBeforeQueryingDatabase() {
        JdbcTemplate jdbc = org.mockito.Mockito.mock(JdbcTemplate.class);
        AuthService auth = org.mockito.Mockito.mock(AuthService.class);
        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), UUID.randomUUID(), "employee@example.invalid", false);
        when(auth.authenticate("employee-token")).thenReturn(actor);
        when(auth.managementReportBranch(org.mockito.ArgumentMatchers.eq(actor), org.mockito.ArgumentMatchers.any()))
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN));
        ManagementReportsController controller = new ManagementReportsController(jdbc, auth);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class,
                () -> controller.rankings("Bearer employee-token", LocalDate.of(2026,12,1),
                        LocalDate.of(2026,12,7), null)).getStatusCode());
        verifyNoInteractions(jdbc);
    }

    @Test
    void rankingTotalsNeverAddDifferentCurrencies() {
        var rows = java.util.List.of(
                rankingAmount("ARS", "100"), rankingAmount("USD", "20"),
                rankingAmount("ARS", "-30"), rankingAmount(null, "0"));
        var totals = ManagementReportsController.totalsByCurrency(rows);
        assertEquals(java.util.List.of(
                new ManagementReportsController.CurrencyRankingTotal("ARS", new java.math.BigDecimal("70")),
                new ManagementReportsController.CurrencyRankingTotal("USD", new java.math.BigDecimal("20"))), totals);
        assertEquals(java.util.List.of(
                new ManagementReportsController.CurrencyRankingTotal("ARS", java.math.BigDecimal.ZERO),
                new ManagementReportsController.CurrencyRankingTotal("USD", java.math.BigDecimal.ZERO)),
                ManagementReportsController.totalsByCurrency(java.util.List.of()));
    }

    @Test
    void handlesZeroAndNegativeBaselinesWithoutChangingDirection() {
        var zero = java.math.BigDecimal.ZERO;
        var ten = java.math.BigDecimal.TEN;
        assertEquals(null, ManagementReportsController.change("Ventas", "USD", ten, zero).percent());
        assertEquals(zero, ManagementReportsController.change("Ventas", "USD", zero, zero).percent());
        assertEquals(new java.math.BigDecimal("100.00"),
                ManagementReportsController.change("Flujo", "ARS", zero, ten.negate()).percent());
    }

    @Test
    void comparesCalendarMonthsAndAdjacentCustomRanges() {
        var march = new ManagementReportsController.Period(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31));
        assertEquals(new ManagementReportsController.Period(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28)),
                march.previous());
        var partial = new ManagementReportsController.Period(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 10));
        assertEquals(LocalDate.of(2026, 2, 10), partial.previous().to());
        var custom = new ManagementReportsController.Period(LocalDate.of(2026, 3, 4), LocalDate.of(2026, 3, 7));
        assertEquals(new ManagementReportsController.Period(LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 3)),
                custom.previous());
    }

    private ManagementReportsController.RankingRow rankingAmount(String currency, String amount) {
        return new ManagementReportsController.RankingRow("SKU", "Producto",
                java.math.BigDecimal.ONE, java.math.BigDecimal.ZERO, java.math.BigDecimal.ZERO,
                currency, new java.math.BigDecimal(amount));
    }
}
