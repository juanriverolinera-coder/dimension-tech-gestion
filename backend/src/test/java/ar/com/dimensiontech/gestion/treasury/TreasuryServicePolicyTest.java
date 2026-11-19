package ar.com.dimensiontech.gestion.treasury;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class TreasuryServicePolicyTest {
    @Mock private JdbcTemplate jdbc;
    @Mock private AuthService auth;
    private TreasuryService treasury;
    private SessionUser cashier;

    @BeforeEach
    void setUp() {
        treasury = new TreasuryService(jdbc, auth);
        cashier = new SessionUser(UUID.randomUUID(), UUID.randomUUID(), "cashier@example.test", false);
    }

    @Test
    void bankAccountListingRequiresAdministratorBeforeDatabaseAccess() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(auth).requireAdministrator(cashier);

        assertThrows(ResponseStatusException.class, () -> treasury.listAccounts(cashier, UUID.randomUUID()));
        verify(auth).requireAdministrator(cashier);
        verifyNoInteractions(jdbc);
    }

    @Test
    void bankAccountCreationRequiresAdministratorBeforeDatabaseAccess() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(auth).requireAdministrator(cashier);
        var command = new TreasuryService.CreateBankAccount(
                UUID.randomUUID(), "BANCO-01", "Cuenta corriente", "ARS", null, null);

        assertThrows(ResponseStatusException.class, () -> treasury.createBankAccount(cashier, command));
        verify(auth).requireAdministrator(cashier);
        verifyNoInteractions(jdbc);
    }

    @Test
    void cashToBankTransferRequiresAdministratorBeforeDatabaseAccess() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(auth).requireAdministrator(cashier);
        var command = new TreasuryService.CashToBank(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("1000.00"), "ARS", "deposit-001");

        assertThrows(ResponseStatusException.class, () -> treasury.transferCashToBank(cashier, command));
        verify(auth).requireAdministrator(cashier);
        verifyNoInteractions(jdbc);
    }

    @Test
    void transferRejectsInvalidAmountBeforeDatabaseAccess() {
        var command = new TreasuryService.CashToBank(
                UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("0.00"), "ARS", "deposit-002");

        assertThrows(ResponseStatusException.class, () -> treasury.transferCashToBank(cashier, command));
        verifyNoInteractions(auth, jdbc);
    }
    @Test
    void bankTransferRejectsSameAccountAndMalformedCurrencyBeforeDatabaseAccess() {
        UUID account = UUID.randomUUID();
        assertThrows(ResponseStatusException.class, () -> treasury.transferBetweenBanks(cashier,
                new TreasuryService.BankTransfer(account, account, new BigDecimal("10.00"),
                        "ARS", "self-transfer", "bank-transfer-policy-1")));
        assertThrows(ResponseStatusException.class, () -> treasury.transferBetweenBanks(cashier,
                new TreasuryService.BankTransfer(UUID.randomUUID(), UUID.randomUUID(),
                        new BigDecimal("10.00"), "PESO", "bad-currency", "bank-transfer-policy-2")));
        verifyNoInteractions(auth, jdbc);
    }

    @Test
    void bankTransferRequiresAdministratorBeforeDatabaseAccess() {
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN))
                .when(auth).requireAdministrator(cashier);
        var command = new TreasuryService.BankTransfer(UUID.randomUUID(), UUID.randomUUID(),
                new BigDecimal("100.00"), "ARS", "transfer", "bank-transfer-policy-3");

        assertThrows(ResponseStatusException.class, () -> treasury.transferBetweenBanks(cashier, command));
        verify(auth).requireAdministrator(cashier);
        verifyNoInteractions(jdbc);
    }

    @Test
    void bankTransferRejectsNonPositiveAmountAndOversizedIdempotencyKey() {
        UUID source = UUID.randomUUID();
        UUID destination = UUID.randomUUID();
        assertThrows(ResponseStatusException.class, () -> treasury.transferBetweenBanks(cashier,
                new TreasuryService.BankTransfer(source, destination, BigDecimal.ZERO,
                        "ARS", null, "bank-transfer-policy-4")));
        assertThrows(ResponseStatusException.class, () -> treasury.transferBetweenBanks(cashier,
                new TreasuryService.BankTransfer(source, destination, new BigDecimal("1.00"),
                        "ARS", null, "x".repeat(129))));
        verifyNoInteractions(auth, jdbc);
    }

}
