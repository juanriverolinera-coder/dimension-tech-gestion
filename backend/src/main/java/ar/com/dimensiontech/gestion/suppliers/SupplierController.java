package ar.com.dimensiontech.gestion.suppliers;

import ar.com.dimensiontech.gestion.auth.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/suppliers")
public class SupplierController {
    private final SupplierService suppliers;
    private final AuthService auth;

    public SupplierController(SupplierService suppliers, AuthService auth) {
        this.suppliers = suppliers;
        this.auth = auth;
    }

    @GetMapping
    public List<SupplierService.Supplier> list(@RequestHeader(value="Authorization", required=false) String authorization) {
        return suppliers.list(auth.authenticate(bearer(authorization)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierService.Supplier create(@RequestHeader(value="Authorization", required=false) String authorization,
                                           @Valid @RequestBody CreateSupplierRequest r) {
        if (r.name() != null) {
            return suppliers.createCommercial(auth.authenticate(bearer(authorization)),
                    new SupplierService.CommercialSupplier(r.name(), r.cuit(), r.phone(), r.email(), r.address(), r.code()));
        }
        return suppliers.create(auth.authenticate(bearer(authorization)),
            new SupplierService.CreateSupplier(r.personId(), r.organizationId(), r.code(), r.paymentTerms(),
                r.paymentDays(), r.preferredCurrency(), r.notes()));
    }

    @GetMapping("/{supplierId}")
    public SupplierService.Supplier get(@RequestHeader(value="Authorization", required=false) String authorization,
                                        @PathVariable UUID supplierId) {
        return suppliers.get(auth.authenticate(bearer(authorization)), supplierId);
    }

    @PostMapping("/{supplierId}/invoices")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierService.Invoice createInvoice(@RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID supplierId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max=128) String idempotencyKey,
            @Valid @RequestBody CreateInvoiceRequest r) {
        return suppliers.createInvoice(auth.authenticate(bearer(authorization)), supplierId,
            new SupplierService.CreateInvoice(r.purchaseOrderId(), r.receiptId(), r.type(), r.pointOfSale(),
                r.number(), r.issueDate(), r.dueDate(), r.currency(), r.net(), r.tax(), r.total(), r.fileId(), idempotencyKey));
    }

    @GetMapping("/{supplierId}/invoices")
    public List<SupplierService.Invoice> invoices(@RequestHeader(value="Authorization", required=false) String authorization,
                                                   @PathVariable UUID supplierId) {
        return suppliers.invoices(auth.authenticate(bearer(authorization)), supplierId);
    }

    @PostMapping("/invoices/{invoiceId}/validate")
    public SupplierService.Invoice validateInvoice(@RequestHeader(value="Authorization", required=false) String authorization,
                                                    @PathVariable UUID invoiceId) {
        return suppliers.validateInvoice(auth.authenticate(bearer(authorization)), invoiceId);
    }

    @GetMapping("/{supplierId}/account")
    public List<SupplierService.PayableBalance> account(@RequestHeader(value="Authorization", required=false) String authorization,
                                                         @PathVariable UUID supplierId) {
        return suppliers.account(auth.authenticate(bearer(authorization)), supplierId);
    }

    @GetMapping("/{supplierId}/returnable-receipt-lines")
    public List<SupplierService.ReturnableReceiptLine> returnableReceiptLines(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID supplierId) {
        return suppliers.returnableReceiptLines(auth.authenticate(bearer(authorization)), supplierId);
    }

    @GetMapping("/{supplierId}/quarantine-candidates")
    public List<SupplierService.SupplierQuarantineCandidate> supplierQuarantineCandidates(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID supplierId) {
        return suppliers.supplierQuarantineCandidates(auth.authenticate(bearer(authorization)), supplierId);
    }

    @GetMapping("/{supplierId}/returns")
    public List<SupplierService.SupplierReturn> supplierReturns(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID supplierId) {
        return suppliers.supplierReturns(auth.authenticate(bearer(authorization)), supplierId);
    }

    @PostMapping("/{supplierId}/returns")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierService.SupplierReturn createSupplierReturn(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID supplierId, @Valid @RequestBody CreateSupplierReturnRequest r) {
        return suppliers.createSupplierReturn(auth.authenticate(bearer(authorization)), supplierId,
                new SupplierService.CreateSupplierReturn(r.receiptId(), r.reason(), r.idempotencyKey(),
                        r.lines().stream().map(line -> new SupplierService.SupplierReturnLineInput(
                                line.receiptDetailId(), line.quantity(), line.reason())).toList()));
    }

    @PostMapping("/{supplierId}/returns/quarantine")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierService.SupplierReturn createSupplierReturnFromQuarantine(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID supplierId, @Valid @RequestBody CreateQuarantineSupplierReturnRequest r) {
        return suppliers.createSupplierReturnFromQuarantine(auth.authenticate(bearer(authorization)),
                supplierId, new SupplierService.CreateQuarantineSupplierReturn(
                        r.receiptId(), r.reason(), r.idempotencyKey(), r.inventoryReturnIds()));
    }

    @PostMapping("/returns/{returnId}/dispatch")
    public SupplierService.SupplierReturn markSupplierReturnSent(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID returnId, @Valid @RequestBody SupplierReturnDispatchRequest r) {
        return suppliers.markSupplierReturnSent(auth.authenticate(bearer(authorization)),
                returnId, r.dispatchNote());
    }

    @PostMapping("/returns/{returnId}/confirm")
    public SupplierService.SupplierReturn confirmSupplierReturn(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID returnId, @Valid @RequestBody SupplierReturnConfirmRequest r) {
        return suppliers.confirmSupplierReturn(auth.authenticate(bearer(authorization)),
                returnId, r.supplierReference());
    }

    @GetMapping("/{supplierId}/credit-notes")
    public List<SupplierService.SupplierCreditNote> supplierCreditNotes(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID supplierId) {
        return suppliers.supplierCreditNotes(auth.authenticate(bearer(authorization)), supplierId);
    }

    @PostMapping("/{supplierId}/returns/{returnId}/credit-notes")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierService.SupplierCreditNote createSupplierCreditNote(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID supplierId, @PathVariable UUID returnId,
            @Valid @RequestBody CreateSupplierCreditNoteRequest r) {
        return suppliers.createSupplierCreditNote(auth.authenticate(bearer(authorization)), supplierId,
                returnId, new SupplierService.CreateSupplierCreditNote(r.invoiceId(), r.issueDate(),
                r.pointOfSale(), r.number(), r.currency(), r.amount(), r.fileId(), r.idempotencyKey()));
    }

    @PostMapping("/credit-notes/{creditNoteId}/validate")
    public SupplierService.SupplierCreditNote validateSupplierCreditNote(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID creditNoteId) {
        return suppliers.validateSupplierCreditNote(auth.authenticate(bearer(authorization)), creditNoteId);
    }

    @PostMapping("/credit-notes/{creditNoteId}/reverse")
    public SupplierService.SupplierCreditNote reverseSupplierCreditNote(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID creditNoteId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max=128) String idempotencyKey) {
        return suppliers.reverseSupplierCreditNote(auth.authenticate(bearer(authorization)),
                creditNoteId, idempotencyKey);
    }

    @PostMapping("/{supplierId}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierService.SupplierPayment requestPayment(@RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID supplierId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max=128) String idempotencyKey,
            @Valid @RequestBody CreatePaymentRequest r) {
        return suppliers.requestPayment(auth.authenticate(bearer(authorization)), supplierId,
            new SupplierService.CreatePayment(r.amount(), r.currency(), r.scheduledDate(), r.notes(), idempotencyKey));
    }

    @PostMapping("/payments/{paymentId}/approve")
    public SupplierService.SupplierPayment approvePayment(@RequestHeader(value="Authorization", required=false) String authorization,
                                                            @PathVariable UUID paymentId) {
        return suppliers.approvePayment(auth.authenticate(bearer(authorization)), paymentId);
    }

    @PostMapping("/payments/{paymentId}/confirm")
    public SupplierService.SupplierPayment confirmPayment(@RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID paymentId, @Valid @RequestBody ConfirmPaymentRequest r) {
        return suppliers.confirmPayment(auth.authenticate(bearer(authorization)), paymentId,
            new SupplierService.ConfirmPayment(r.treasuryAccountId(), r.externalReference(), r.idempotencyKey()));
    }

    @PostMapping("/payments/{paymentId}/invoices/{invoiceId}/applications")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierService.Allocation applyPayment(@RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID paymentId, @PathVariable UUID invoiceId, @Valid @RequestBody ApplyPaymentRequest r) {
        return suppliers.applyPayment(auth.authenticate(bearer(authorization)), paymentId, invoiceId,
            new SupplierService.ApplyPayment(r.amount(), r.idempotencyKey()));
    }

    @PostMapping("/applications/{allocationId}/reverse")
    public SupplierService.Allocation reverseAllocation(
            @RequestHeader(value="Authorization", required=false) String authorization,
            @PathVariable UUID allocationId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max=128) String idempotencyKey) {
        return suppliers.reverseAllocation(auth.authenticate(bearer(authorization)), allocationId, idempotencyKey);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    public record CreateSupplierRequest(UUID personId, UUID organizationId,
        @Size(max=24) String code, @Size(max=24) String paymentTerms,
        @Min(0) @Max(3650) Integer paymentDays, @Pattern(regexp="[A-Za-z]{3}") String preferredCurrency,
        @Size(max=2000) String notes, @Size(max=180) String name, @Size(max=16) String cuit,
        @Size(max=32) String phone, @jakarta.validation.constraints.Email @Size(max=254) String email,
        @Size(max=180) String address) {}
    public record CreateInvoiceRequest(UUID purchaseOrderId, UUID receiptId,
        @NotBlank @Size(max=16) String type, @Min(0) @Max(99999) Integer pointOfSale,
        @Size(max=32) String number, @NotNull LocalDate issueDate, LocalDate dueDate,
        @NotBlank @Pattern(regexp="[A-Za-z]{3}") String currency,
        @NotNull @DecimalMin("0.00") BigDecimal net, @NotNull @DecimalMin("0.00") BigDecimal tax,
        @NotNull @DecimalMin(value="0.01") BigDecimal total, UUID fileId) {}
    public record SupplierReturnLineRequest(@NotNull UUID receiptDetailId,
        @NotNull @DecimalMin(value="0.0001") BigDecimal quantity, @Size(max=1000) String reason) {}
    public record CreateSupplierReturnRequest(@NotNull UUID receiptId, @NotBlank @Size(max=1000) String reason,
        @NotBlank @Size(max=128) String idempotencyKey,
        @NotEmpty List<@Valid SupplierReturnLineRequest> lines) {}
    public record CreateQuarantineSupplierReturnRequest(@NotNull UUID receiptId,
            @NotBlank @Size(max=1000) String reason, @NotBlank @Size(max=128) String idempotencyKey,
            @NotEmpty @Size(max=100) List<@NotNull UUID> inventoryReturnIds) {}
    public record SupplierReturnDispatchRequest(@NotBlank @Size(max=100) String dispatchNote) {}
    public record SupplierReturnConfirmRequest(@NotBlank @Size(max=100) String supplierReference) {}
    public record CreateSupplierCreditNoteRequest(@NotNull UUID invoiceId, @NotNull LocalDate issueDate,
        @Min(0) @Max(99999) Integer pointOfSale, @NotBlank @Size(max=32) String number,
        @NotBlank @Pattern(regexp="[A-Za-z]{3}") String currency,
        @NotNull @DecimalMin("0.01") BigDecimal amount, UUID fileId,
        @NotBlank @Size(max=128) String idempotencyKey) {}
    public record CreatePaymentRequest(@NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank @Pattern(regexp="[A-Za-z]{3}") String currency, @NotNull LocalDate scheduledDate,
        @Size(max=2000) String notes) {}
    public record ConfirmPaymentRequest(@NotNull UUID treasuryAccountId,
        @NotBlank @Size(max=128) String externalReference, @NotBlank @Size(max=128) String idempotencyKey) {}
    public record ApplyPaymentRequest(@NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank @Size(max=128) String idempotencyKey) {}
}
