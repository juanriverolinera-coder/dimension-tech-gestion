package ar.com.dimensiontech.gestion.treasury;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/treasury")
public class TreasuryController {
    private final TreasuryService treasury;
    private final AuthService auth;

    public TreasuryController(TreasuryService treasury, AuthService auth) {
        this.treasury = treasury;
        this.auth = auth;
    }

    @GetMapping("/accounts")
    public List<TreasuryService.TreasuryAccount> accounts(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID branchId) {
        return treasury.listAccounts(auth.authenticate(bearer(authorization)), branchId);
    }

    @PostMapping("/bank-accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public TreasuryService.TreasuryAccount createBankAccount(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody BankAccountRequest request) {
        return treasury.createBankAccount(auth.authenticate(bearer(authorization)),
                new TreasuryService.CreateBankAccount(request.branchId(), request.code(), request.name(),
                        request.currency(), request.externalReference(), request.secretReference()));
    }

    @PostMapping("/cash-to-bank")
    @ResponseStatus(HttpStatus.CREATED)
    public TreasuryService.TreasuryTransfer transferCashToBank(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CashToBankRequest request) {
        return treasury.transferCashToBank(auth.authenticate(bearer(authorization)),
                new TreasuryService.CashToBank(request.cashSessionId(), request.bankAccountId(),
                        request.amount(), request.currency(), request.idempotencyKey()));
    }

    @PostMapping("/bank-transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public TreasuryService.TreasuryTransfer transferBetweenBanks(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody BankTransferRequest request) {
        return treasury.transferBetweenBanks(auth.authenticate(bearer(authorization)),
                new TreasuryService.BankTransfer(request.sourceAccountId(), request.destinationAccountId(),
                        request.amount(), request.currency(), request.reference(), request.idempotencyKey()));
    }

    @PostMapping("/bank-transfers/{transferId}/reverse")
    public TreasuryService.TreasuryTransfer reverseBankTransfer(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID transferId,
            @RequestHeader("Idempotency-Key") @jakarta.validation.constraints.NotBlank
            @jakarta.validation.constraints.Size(max = 128) String idempotencyKey) {
        return treasury.reverseBankTransfer(auth.authenticate(bearer(authorization)), transferId, idempotencyKey);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record BankTransferRequest(@NotNull UUID sourceAccountId, @NotNull UUID destinationAccountId,
            @NotNull @Positive BigDecimal amount,
            @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String currency,
            @Size(max = 128) String reference,
            @NotBlank @Size(max = 128) String idempotencyKey) {}

    public record BankAccountRequest(@NotNull UUID branchId,
            @NotBlank @Size(max = 32) String code,
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String currency,
            @Size(max = 128) String externalReference,
            @Size(max = 128) String secretReference) {}

    public record CashToBankRequest(@NotNull UUID cashSessionId, @NotNull UUID bankAccountId,
            @NotNull @Positive BigDecimal amount,
            @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String currency,
            @NotBlank @Size(max = 128) String idempotencyKey) {}
}
