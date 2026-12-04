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
    private final BankReconciliationService reconciliations;
    private final AuthService auth;

    public TreasuryController(TreasuryService treasury, BankReconciliationService reconciliations, AuthService auth) {
        this.treasury = treasury;
        this.reconciliations = reconciliations;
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

    @PostMapping("/reconciliations")
    @ResponseStatus(HttpStatus.CREATED)
    public BankReconciliationService.Reconciliation createReconciliation(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody ReconciliationRequest request) {
        List<BankReconciliationService.StatementLine> lines = request.lines() == null ? List.of()
                : request.lines().stream().map(line -> new BankReconciliationService.StatementLine(
                    line.externalKey(), line.date(), line.description(), line.amount(), line.direction())).toList();
        return reconciliations.create(auth.authenticate(bearer(authorization)),
                new BankReconciliationService.CreateCommand(request.accountId(), request.startDate(),
                    request.endDate(), request.currency(), request.openingBalance(), request.closingBalance(),
                    request.statementReference(), request.idempotencyKey(), request.notes(), lines));
    }

    @GetMapping("/reconciliations/{reconciliationId}")
    public BankReconciliationService.Reconciliation getReconciliation(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID reconciliationId) {
        return reconciliations.get(auth.authenticate(bearer(authorization)), reconciliationId);
    }


    @GetMapping("/reconciliations/{reconciliationId}/details/{detailId}/candidates")
    public List<BankReconciliationService.MovementCandidate> reconciliationCandidates(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID reconciliationId, @PathVariable UUID detailId) {
        return reconciliations.candidates(auth.authenticate(bearer(authorization)), reconciliationId, detailId);
    }

    @PostMapping("/reconciliations/{reconciliationId}/details/{detailId}/match")
    public BankReconciliationService.Reconciliation matchReconciliationLine(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID reconciliationId, @PathVariable UUID detailId,
            @Valid @RequestBody MatchMovementRequest request) {
        return reconciliations.matchLine(auth.authenticate(bearer(authorization)),
                reconciliationId, detailId, request.movementId());
    }

    @PostMapping("/reconciliations/{reconciliationId}/close")
    public BankReconciliationService.Reconciliation closeReconciliation(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID reconciliationId) {
        return reconciliations.close(auth.authenticate(bearer(authorization)), reconciliationId);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }


    public record ReconciliationRequest(@NotNull UUID accountId, @NotNull java.time.LocalDate startDate,
            @NotNull java.time.LocalDate endDate, @NotBlank @Pattern(regexp = "[A-Za-z]{3}") String currency,
            @NotNull BigDecimal openingBalance, @NotNull BigDecimal closingBalance,
            @Size(max = 128) String statementReference,
            @NotBlank @Size(max = 128) String idempotencyKey, @Size(max = 2000) String notes,
            List<@Valid StatementLineRequest> lines) {}
    public record StatementLineRequest(@NotBlank @Size(max = 128) String externalKey,
            @NotNull java.time.LocalDate date, @Size(max = 2000) String description,
            @NotNull @Positive BigDecimal amount, @NotBlank @Pattern(regexp = "ingreso|egreso|INGRESO|EGRESO") String direction) {}
    public record MatchMovementRequest(@NotNull UUID movementId) {}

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
