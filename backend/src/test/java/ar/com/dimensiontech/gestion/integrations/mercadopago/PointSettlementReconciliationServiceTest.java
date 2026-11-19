package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PointSettlementReconciliationServiceTest {
    @Test
    void parsesQuotedSemicolonCsvAndAmounts() {
        String csv = """
                DATE;SOURCE_ID;ORDER_MP;EXTERNAL_REFERENCE;RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;MP_FEE_AMOUNT;FINANCING_FEE_AMOUNT;SHIPPING_FEE_AMOUNT;TAXES_AMOUNT;TAX_AMOUNT_TELCO;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT;TAX_DETAIL
                2026-11-17T14:30:00.000-03:00;pay-123;ord-123;ref-123;release;payment;ARS;10000.00;-500.00;0.00;0.00;-210.00;0.00;9290.00;0.00;Buenos Aires
                """;
        var rows = PointSettlementReconciliationService.parse(csv);
        assertEquals(1, rows.size());
        assertEquals("ord-123", rows.get(0).orderId());
        assertEquals(new BigDecimal("10000.00"), rows.get(0).gross());
        assertEquals(new BigDecimal("-500.00"), rows.get(0).mpFee());
        assertEquals(new BigDecimal("-210.00"), rows.get(0).taxes());
        assertEquals(new BigDecimal("9290.00"), rows.get(0).netCredit());
    }

    @Test
    void parsesQuotedFieldsContainingDelimiterAndEscapedQuotes() {
        String csv = """
                RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT;TAX_DETAIL
                release;"payment; Point ""A"" prueba";ARS;100;100;0;"retención; Buenos Aires"
                """;
        var rows = PointSettlementReconciliationService.parse(csv);
        assertEquals("payment; Point \"A\" prueba", rows.get(0).description());
        assertEquals("retención; Buenos Aires", rows.get(0).taxDetail());
    }

    @Test
    void rejectsUnclosedQuoteAndMissingRequiredColumns() {
        String unclosed = """
                RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT
                release;"broken;ARS;1;1;0
                """;
        String missingColumns = """
                DATE;SOURCE_ID
                2026-11-18;1
                """;
        assertThrows(IllegalArgumentException.class, () ->
                PointSettlementReconciliationService.parse(unclosed));
        assertThrows(IllegalArgumentException.class, () ->
                PointSettlementReconciliationService.parse(missingColumns));
    }

    @Test
    void refusesProductionImportsBeforeAccessingTheDatabase() {
        var jdbc = org.mockito.Mockito.mock(org.springframework.jdbc.core.JdbcTemplate.class);
        var auth = org.mockito.Mockito.mock(ar.com.dimensiontech.gestion.auth.AuthService.class);
        var properties = new ar.com.dimensiontech.gestion.integrations.IntegrationProperties(
                null, new ar.com.dimensiontech.gestion.integrations.IntegrationProperties.MercadoPago(
                        true, "production", null, null, null, "account", null));
        var service = new PointSettlementReconciliationService(jdbc, auth, properties);
        var actor = new ar.com.dimensiontech.gestion.auth.AuthService.SessionUser(
                java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "admin@example.test", false);
        var command = new PointSettlementReconciliationService.ImportCommand(
                "report-1", "report.csv", "ARS", java.time.Instant.parse("2026-11-18T00:00:00Z"),
                java.time.Instant.parse("2026-11-19T00:00:00Z"), "csv");
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> service.importCsv(actor, command));
        org.mockito.Mockito.verifyNoInteractions(jdbc);
    }

    @Test
    void parsesArgentineDecimalFormatWithoutThousandsAmbiguity() {
        String csv = """
                RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT
                release;payment;ARS;1.234,56;1.234,56;0
                """;
        var row = PointSettlementReconciliationService.parse(csv).get(0);
        assertEquals(new BigDecimal("1234.56"), row.gross());
    }
}
