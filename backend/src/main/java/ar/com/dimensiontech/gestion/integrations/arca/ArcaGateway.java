package ar.com.dimensiontech.gestion.integrations.arca;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface ArcaGateway {
    LastAuthorizedVoucher lastAuthorizedVoucher(int pointOfSale, int voucherType);
    AuthorizationResult authorize(AuthorizeVoucher command);
    AuthorizationResult consult(int pointOfSale, int voucherType, long voucherNumber);

    record LastAuthorizedVoucher(int pointOfSale, int voucherType, long number) {}
    record VoucherLine(String description, BigDecimal quantity, BigDecimal unitPrice,
            BigDecimal taxableBase, BigDecimal taxAmount) {}
    record AuthorizeVoucher(String idempotencyReference, int pointOfSale, int voucherType,
            long voucherNumber, LocalDate issueDate, String currency, BigDecimal exchangeRate,
            String receiverTaxCondition, String receiverDocumentType, String receiverDocumentNumber,
            BigDecimal netAmount, BigDecimal exemptAmount, BigDecimal taxAmount,
            BigDecimal totalAmount, List<VoucherLine> lines) {}
    record AuthorizationResult(String result, long voucherNumber, String cae,
            LocalDate caeDueDate, String errorCode, String sanitizedMessage) {}
}
