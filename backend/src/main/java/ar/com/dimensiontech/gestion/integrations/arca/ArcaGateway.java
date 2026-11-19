package ar.com.dimensiontech.gestion.integrations.arca;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Internal contract for the ARCA WSFEv1 operations used by the fiscal workflow. */
public interface ArcaGateway {
    void validateVoucher(AuthorizeVoucher command);
    LastAuthorizedVoucher lastAuthorizedVoucher(int pointOfSale, int voucherType);
    List<FiscalCatalogEntry> vatRates();
    List<FiscalCatalogEntry> taxTypes();
    List<FiscalCatalogEntry> receiverVatConditions(String voucherClass);
    AuthorizationResult authorize(AuthorizeVoucher command);
    AuthorizationResult consult(int pointOfSale, int voucherType, long voucherNumber);

    record FiscalCatalogEntry(int id, String description, String validFrom, String validTo, String voucherClass) {}
    record LastAuthorizedVoucher(int pointOfSale, int voucherType, long number) {}
    record VoucherLine(String description, BigDecimal quantity, BigDecimal unitPrice,
            BigDecimal taxableBase, BigDecimal taxAmount, int ivaRateId) {}
    record AuthorizeVoucher(String idempotencyReference, int concept, int pointOfSale, int voucherType,
            long voucherNumber, LocalDate issueDate, String currency, BigDecimal exchangeRate,
            String voucherClass, String receiverTaxCondition, String receiverDocumentType, String receiverDocumentNumber,
            BigDecimal netAmount, BigDecimal nonTaxedAmount, BigDecimal exemptAmount,
            BigDecimal taxAmount, BigDecimal otherTaxAmount, BigDecimal totalAmount,
            List<VoucherLine> lines, List<AssociatedVoucher> associatedVouchers, List<FiscalTax> fiscalTaxes) {
        public AuthorizeVoucher(String idempotencyReference, int concept, int pointOfSale, int voucherType,
                long voucherNumber, LocalDate issueDate, String currency, BigDecimal exchangeRate,
                String voucherClass, String receiverTaxCondition, String receiverDocumentType, String receiverDocumentNumber,
                BigDecimal netAmount, BigDecimal nonTaxedAmount, BigDecimal exemptAmount,
                BigDecimal taxAmount, BigDecimal otherTaxAmount, BigDecimal totalAmount, List<VoucherLine> lines) {
            this(idempotencyReference, concept, pointOfSale, voucherType, voucherNumber, issueDate, currency,
                    exchangeRate, voucherClass, receiverTaxCondition, receiverDocumentType, receiverDocumentNumber,
                    netAmount, nonTaxedAmount, exemptAmount, taxAmount, otherTaxAmount, totalAmount, lines, List.of(), List.of());
        }
        public AuthorizeVoucher(String idempotencyReference, int concept, int pointOfSale, int voucherType,
                long voucherNumber, LocalDate issueDate, String currency, BigDecimal exchangeRate,
                String voucherClass, String receiverTaxCondition, String receiverDocumentType, String receiverDocumentNumber,
                BigDecimal netAmount, BigDecimal nonTaxedAmount, BigDecimal exemptAmount,
                BigDecimal taxAmount, BigDecimal otherTaxAmount, BigDecimal totalAmount, List<VoucherLine> lines,
                List<AssociatedVoucher> associatedVouchers) {
            this(idempotencyReference, concept, pointOfSale, voucherType, voucherNumber, issueDate, currency,
                    exchangeRate, voucherClass, receiverTaxCondition, receiverDocumentType, receiverDocumentNumber,
                    netAmount, nonTaxedAmount, exemptAmount, taxAmount, otherTaxAmount, totalAmount, lines,
                    associatedVouchers, List.of());
        }
    }
    record AssociatedVoucher(UUID originalFiscalDocumentId, int voucherType, int pointOfSale, long voucherNumber) {}
    record FiscalTax(int id, String description, BigDecimal taxableBase, BigDecimal rate, BigDecimal amount) {}
    record AuthorizationResult(String result, long voucherNumber, String cae,
            LocalDate caeDueDate, String errorCode, String sanitizedMessage) {}
}
