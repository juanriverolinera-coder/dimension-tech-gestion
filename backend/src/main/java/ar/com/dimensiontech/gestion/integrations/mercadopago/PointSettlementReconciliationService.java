package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Imports the official Mercado Pago release/settlement CSV and reconciles only
 * sandbox Point orders. No remote report API is called by this service.
 */
@Service
public class PointSettlementReconciliationService {
    private static final String PROVIDER = "MERCADO_PAGO";
    private static final String SANDBOX = "prueba";
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final IntegrationProperties.MercadoPago properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MercadoPagoInstallation installation;

    private IntegrationProperties.MercadoPago settings() {
        return installation == null ? properties : installation.resolve(properties);
    }

    public PointSettlementReconciliationService(JdbcTemplate jdbc, AuthService auth,
            IntegrationProperties integrationProperties) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.properties = integrationProperties.mercadoPago();
    }

    @Transactional
    public ImportResult importCsv(SessionUser actor, ImportCommand command) {
        auth.requireAdministrator(actor);
        requireSandboxImport();
        validate(command);
        String account = settings().accountReference();
        String hash = sha256(command.csvContent());
        List<CsvRow> rows = parse(command.csvContent());

        // Serialize imports by account/reference and by account/content hash.
        // This closes the race where two concurrent transactions both observe
        // no prior report and then collide while inserting the same report.
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; },
                account + "|settlement-reference|" + command.reportReference().trim());
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, account + "|settlement-hash|" + hash);

        List<ImportResult> previous = jdbc.query("""
                SELECT id, cantidad_lineas, cantidad_conciliadas, cantidad_observadas, estado
                  FROM dimension_tech.mercadopago_reportes_liquidacion
                 WHERE cuenta_proveedor_ref = ? AND referencia_reporte = ?
                 FOR UPDATE
                """, (rs, n) -> new ImportResult(rs.getObject("id", UUID.class),
                rs.getInt("cantidad_lineas"), rs.getInt("cantidad_conciliadas"),
                rs.getInt("cantidad_observadas"), rs.getString("estado"), true),
                account, command.reportReference().trim());
        if (!previous.isEmpty()) {
            String priorHash = jdbc.queryForObject("""
                    SELECT hash_archivo FROM dimension_tech.mercadopago_reportes_liquidacion
                     WHERE id = ?
                    """, String.class, previous.get(0).reportId());
            if (!hash.equals(priorHash)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El identificador del reporte ya fue importado con otro contenido");
            }
            return previous.get(0);
        }
        Integer sameContent = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.mercadopago_reportes_liquidacion
                 WHERE cuenta_proveedor_ref = ? AND hash_archivo = ?
                """, Integer.class, account, hash);
        if (sameContent != null && sameContent > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Este archivo ya fue importado con otra referencia de reporte");
        }

        UUID reportId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.mercadopago_reportes_liquidacion
                    (id, cuenta_proveedor_ref, ambiente, referencia_reporte, nombre_archivo,
                     moneda, fecha_desde, fecha_hasta, hash_archivo, cantidad_lineas,
                     cantidad_conciliadas, cantidad_observadas, estado, creado_por)
                VALUES (?, ?, 'sandbox', ?, ?, ?, ?, ?, ?, ?, 0, 0, 'IMPORTADA', ?)
                """, reportId, account, command.reportReference().trim(),
                blankToNull(command.fileName()), command.currency().trim().toUpperCase(),
                Timestamp.from(command.periodStart()), Timestamp.from(command.periodEnd()),
                hash, rows.size(), actor.userId());

        int matched = 0;
        int observed = 0;
        int lineNumber = 0;
        for (CsvRow row : rows) {
            lineNumber++;
            Reconciliation reconciliation;
            if (row.settlementDate() != null
                    && (row.settlementDate().isBefore(command.periodStart())
                    || row.settlementDate().isAfter(command.periodEnd()))) {
                reconciliation = Reconciliation.difference("La fecha de liquidación está fuera del período declarado");
            } else {
                reconciliation = reconcileRow(row, command.currency(), account, reportId);
            }
            if ("CONCILIADO".equals(reconciliation.state())) matched++;
            if ("SIN_VINCULO".equals(reconciliation.state())
                    || "DIFERENCIA".equals(reconciliation.state())) observed++;

            jdbc.update("""
                    INSERT INTO dimension_tech.mercadopago_liquidacion_detalles
                        (id, reporte_id, numero_linea, source_id, order_mp, referencia_externa,
                         tipo_registro, descripcion, fecha_liquidacion, moneda, importe_bruto,
                         comision_mp, comision_financiacion, comision_envio, impuestos,
                         impuesto_telecomunicaciones, neto_acreditado, neto_debitado, detalle_impuesto,
                         operacion_pago_id, movimiento_comision_id, movimiento_impuesto_id,
                         movimiento_envio_id, estado_conciliacion, observacion_saneada)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), reportId, lineNumber, row.sourceId(), row.orderId(),
                    row.externalReference(), row.recordType(), row.description(),
                    row.settlementDate() == null ? null : Timestamp.from(row.settlementDate()),
                    row.currency(), row.gross(), row.mpFee(), row.financingFee(), row.shippingFee(),
                    row.taxes(), row.telcoTax(), row.netCredit(), row.netDebit(), row.taxDetail(),
                    reconciliation.operationId(), reconciliation.feeMovementId(),
                    reconciliation.taxMovementId(), reconciliation.shippingMovementId(),
                    reconciliation.state(), reconciliation.note());
        }

        String reportState = observed == 0 ? "CONCILIADA" : "CON_DIFERENCIAS";
        jdbc.update("""
                UPDATE dimension_tech.mercadopago_reportes_liquidacion
                   SET cantidad_conciliadas = ?, cantidad_observadas = ?, estado = ?
                 WHERE id = ?
                """, matched, observed, reportState, reportId);
        return new ImportResult(reportId, rows.size(), matched, observed, reportState, false);
    }

    @Transactional(readOnly = true)
    public ImportResult get(SessionUser actor, UUID reportId) {
        auth.requireAdministrator(actor);
        return jdbc.query("""
                SELECT id, cantidad_lineas, cantidad_conciliadas, cantidad_observadas, estado
                  FROM dimension_tech.mercadopago_reportes_liquidacion
                 WHERE id = ? AND cuenta_proveedor_ref = ? AND ambiente = 'sandbox'
                """, (rs, n) -> new ImportResult(rs.getObject("id", UUID.class),
                rs.getInt("cantidad_lineas"), rs.getInt("cantidad_conciliadas"),
                rs.getInt("cantidad_observadas"), rs.getString("estado"), false),
                reportId, settings().accountReference()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No se encontró el reporte de liquidación"));
    }

    @Transactional(readOnly = true)
    public List<DetailResult> details(SessionUser actor, UUID reportId) {
        auth.requireAdministrator(actor);
        return jdbc.query("""
                SELECT numero_linea, source_id, order_mp, referencia_externa, descripcion,
                       importe_bruto, comision_mp, comision_financiacion, comision_envio,
                       impuestos, impuesto_telecomunicaciones, neto_acreditado, neto_debitado,
                       estado_conciliacion, observacion_saneada
                  FROM dimension_tech.mercadopago_liquidacion_detalles detail
                  JOIN dimension_tech.mercadopago_reportes_liquidacion report
                    ON report.id = detail.reporte_id
                 WHERE report.id = ? AND report.cuenta_proveedor_ref = ?
                   AND report.ambiente = 'sandbox'
                 ORDER BY numero_linea
                """, (rs, n) -> new DetailResult(rs.getInt("numero_linea"),
                rs.getString("source_id"), rs.getString("order_mp"),
                rs.getString("referencia_externa"), rs.getString("descripcion"),
                rs.getBigDecimal("importe_bruto"), rs.getBigDecimal("comision_mp"),
                rs.getBigDecimal("comision_financiacion"), rs.getBigDecimal("comision_envio"),
                rs.getBigDecimal("impuestos"), rs.getBigDecimal("impuesto_telecomunicaciones"),
                rs.getBigDecimal("neto_acreditado"), rs.getBigDecimal("neto_debitado"),
                rs.getString("estado_conciliacion"), rs.getString("observacion_saneada")),
                reportId, settings().accountReference());
    }

    private Reconciliation reconcileRow(CsvRow row, String reportCurrency, String account, UUID reportId) {
        if (!"release".equalsIgnoreCase(row.recordType())
                || !"payment".equalsIgnoreCase(row.description())) {
            return Reconciliation.notApplicable("Movimiento informativo o distinto de un cobro liberado");
        }
        if (row.orderId() == null && row.externalReference() == null) {
            return Reconciliation.unmatched("El renglón no incluye ORDER_MP ni EXTERNAL_REFERENCE");
        }
        List<Payment> matches = jdbc.query("""
                SELECT DISTINCT op.id, op.estado, op.importe, op.moneda, op.cuenta_tesoreria_id,
                       op.creado_por, op.cuenta_proveedor_ref, op.ambiente
                  FROM dimension_tech.operaciones_pago op
                  LEFT JOIN dimension_tech.terminal_operaciones terminal
                    ON terminal.id = op.terminal_operacion_id
                 WHERE op.proveedor = 'MERCADO_PAGO' AND op.ambiente = 'prueba'
                   AND op.cuenta_proveedor_ref = ?
                   AND (terminal.orden_externa_id = ? OR op.referencia_interna = ?)
                """, (rs, n) -> new Payment(rs.getObject("id", UUID.class),
                rs.getString("estado"), rs.getBigDecimal("importe"), rs.getString("moneda").trim(),
                rs.getObject("cuenta_tesoreria_id", UUID.class), rs.getObject("creado_por", UUID.class),
                rs.getString("cuenta_proveedor_ref"), rs.getString("ambiente")),
                account, row.orderId(), row.externalReference());
        if (matches.isEmpty()) return Reconciliation.unmatched("No existe un cobro Point interno para la orden/referencia");
        if (matches.size() != 1) return Reconciliation.difference("La referencia identifica más de un cobro interno");
        Payment payment = matches.get(0);
        Integer priorLines = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.mercadopago_liquidacion_detalles
                 WHERE reporte_id = ? AND operacion_pago_id = ?
                """, Integer.class, reportId, payment.id());
        if (priorLines != null && priorLines > 0) {
            return Reconciliation.difference("El mismo cobro aparece más de una vez en el reporte");
        }
        if (!"CONFIRMADA".equalsIgnoreCase(payment.state())) {
            return Reconciliation.difference("El cobro interno todavía no está confirmado");
        }
        if (payment.treasuryAccountId() == null || payment.createdBy() == null) {
            return Reconciliation.difference("El cobro no tiene cuenta de tesorería o usuario de origen");
        }
        if (!payment.currency().equalsIgnoreCase(row.currency())
                || !payment.currency().equalsIgnoreCase(reportCurrency)) {
            return Reconciliation.difference("La moneda del reporte no coincide con el cobro interno");
        }
        if (row.gross().compareTo(payment.amount()) != 0) {
            return Reconciliation.difference("El importe bruto del reporte no coincide con el cobro");
        }
        BigDecimal commission = row.mpFee().abs().add(row.financingFee().abs());
        BigDecimal shipping = row.shippingFee().abs();
        BigDecimal taxes = row.taxes().abs().add(row.telcoTax().abs());
        BigDecimal reportedNet = row.netCredit().subtract(row.netDebit());
        BigDecimal expectedNet = row.gross().subtract(commission).subtract(shipping).subtract(taxes);
        if (reportedNet.subtract(expectedNet).abs().compareTo(new BigDecimal("0.01")) > 0) {
            return Reconciliation.difference("El neto informado no cierra contra bruto, comisiones, envío e impuestos");
        }
        if (row.settlementDate() == null) {
            return Reconciliation.difference("Falta la fecha de liberación del movimiento");
        }
        try {
            validateExistingExpense(payment, row, commission, "fee");
            validateExistingExpense(payment, row, taxes, "tax");
            validateExistingExpense(payment, row, shipping, "shipping");
        } catch (ResponseStatusException mismatch) {
            return Reconciliation.difference(mismatch.getReason());
        }
        UUID feeId = commission.signum() > 0
                ? postExpense(payment, row, "comision_proveedor", commission, "fee") : null;
        UUID taxId = taxes.signum() > 0
                ? postExpense(payment, row, "retencion_impuesto", taxes, "tax") : null;
        UUID shippingId = shipping.signum() > 0
                ? postExpense(payment, row, "costo_envio", shipping, "shipping") : null;
        return new Reconciliation("CONCILIADO", payment.id(), feeId, taxId, shippingId, null);
    }

    private void validateExistingExpense(Payment payment, CsvRow row, BigDecimal amount, String kind) {
        if (amount.signum() == 0) return;
        String key = "mp-settlement-" + sha256(settings().accountReference() + "|"
                + payment.id() + "|" + kind);
        List<ExistingMovement> existing = jdbc.query("""
                SELECT id, importe, moneda FROM dimension_tech.tesoreria_movimientos
                 WHERE idempotencia = ?
                """, (rs, n) -> new ExistingMovement(rs.getObject("id", UUID.class),
                rs.getBigDecimal("importe"), rs.getString("moneda").trim()), key);
        if (!existing.isEmpty() && (existing.get(0).amount().compareTo(amount) != 0
                || !existing.get(0).currency().equalsIgnoreCase(row.currency()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La comisión/impuesto del cobro ya fue conciliado con otro importe; requiere ajuste manual");
        }
    }

    private UUID postExpense(Payment payment, CsvRow row, String movementType,
            BigDecimal amount, String kind) {
        String key = "mp-settlement-" + sha256(settings().accountReference() + "|"
                + payment.id() + "|" + kind);
        List<ExistingMovement> existing = jdbc.query("""
                SELECT id, importe, moneda FROM dimension_tech.tesoreria_movimientos
                 WHERE idempotencia = ?
                """, (rs, n) -> new ExistingMovement(rs.getObject("id", UUID.class),
                rs.getBigDecimal("importe"), rs.getString("moneda").trim()), key);
        if (!existing.isEmpty()) {
            ExistingMovement prior = existing.get(0);
            if (prior.amount().compareTo(amount) != 0 || !prior.currency().equalsIgnoreCase(row.currency())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La comisión/impuesto del cobro ya fue conciliado con otro importe; requiere ajuste manual");
            }
            return prior.id();
        }
        UUID movementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, operacion_pago_id, tipo_movimiento, sentido,
                     importe, moneda, fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, ?, ?, 'egreso', ?, ?, ?, ?, ?, now(), ?)
                ON CONFLICT DO NOTHING
                """, movementId, payment.treasuryAccountId(), payment.id(), movementType,
                amount, row.currency(), Timestamp.from(row.settlementDate()),
                "MP settlement " + (row.sourceId() == null ? row.orderId() : row.sourceId()),
                payment.createdBy(), key);
        ExistingMovement posted = jdbc.queryForObject("""
                SELECT id, importe, moneda FROM dimension_tech.tesoreria_movimientos
                 WHERE idempotencia = ?
                """, (rs, n) -> new ExistingMovement(rs.getObject("id", UUID.class),
                rs.getBigDecimal("importe"), rs.getString("moneda").trim()), key);
        if (posted.amount().compareTo(amount) != 0 || !posted.currency().equalsIgnoreCase(row.currency())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Otra importación concurrente registró un ajuste distinto para este cobro");
        }
        return posted.id();
    }

    private void requireSandboxImport() {
        if (settings() == null || !settings().enabled()
                || !"sandbox".equalsIgnoreCase(settings().environment())
                || settings().accountReference() == null || settings().accountReference().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "La importación de liquidaciones solo está disponible con Mercado Pago habilitado en sandbox");
        }
    }

    private void validate(ImportCommand command) {
        if (command == null || command.reportReference() == null || command.reportReference().isBlank()
                || command.reportReference().length() > 160 || command.csvContent() == null
                || command.csvContent().isBlank() || command.csvContent().length() > 5_000_000
                || command.currency() == null || !command.currency().matches("[A-Za-z]{3}")
                || command.periodStart() == null || command.periodEnd() == null
                || !command.periodStart().isBefore(command.periodEnd())
                || command.fileName() != null && command.fileName().length() > 240) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Los datos del reporte de liquidación son incompletos o inválidos");
        }
    }

    static List<CsvRow> parse(String csv) {
        List<List<String>> records = readCsv(csv);
        if (records.size() < 2) throw new IllegalArgumentException("El reporte CSV no contiene filas");
        List<String> headers = records.get(0).stream()
                .map(v -> v.replace("\uFEFF", "").trim().toUpperCase(Locale.ROOT)).toList();
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < headers.size(); i++) index.put(headers.get(i), i);
        for (String required : List.of("RECORD_TYPE", "DESCRIPTION", "CURRENCY",
                "GROSS_AMOUNT", "NET_CREDIT_AMOUNT", "NET_DEBIT_AMOUNT")) {
            if (!index.containsKey(required)) throw new IllegalArgumentException("Falta columna requerida: " + required);
        }
        List<CsvRow> result = new ArrayList<>();
        for (int line = 1; line < records.size(); line++) {
            List<String> values = records.get(line);
            if (values.stream().allMatch(String::isBlank)) continue;
            result.add(new CsvRow(value(values,index,"SOURCE_ID"), value(values,index,"ORDER_MP"),
                    value(values,index,"EXTERNAL_REFERENCE"), value(values,index,"RECORD_TYPE"),
                    value(values,index,"DESCRIPTION"), parseDate(value(values,index,"DATE")),
                    requiredValue(values,index,"CURRENCY").toUpperCase(Locale.ROOT),
                    amount(values,index,"GROSS_AMOUNT"), amount(values,index,"MP_FEE_AMOUNT"),
                    amount(values,index,"FINANCING_FEE_AMOUNT"), amount(values,index,"SHIPPING_FEE_AMOUNT"),
                    amount(values,index,"TAXES_AMOUNT"), amount(values,index,"TAX_AMOUNT_TELCO"),
                    amount(values,index,"NET_CREDIT_AMOUNT"), amount(values,index,"NET_DEBIT_AMOUNT"),
                    value(values,index,"TAX_DETAIL")));
        }
        if (result.isEmpty()) throw new IllegalArgumentException("El reporte CSV no contiene movimientos");
        return result;
    }

    private static List<List<String>> readCsv(String csv) {
        char delimiter = csv.lines().findFirst().orElse("").chars().filter(c -> c == ';').count()
                >= csv.lines().findFirst().orElse("").chars().filter(c -> c == ',').count() ? ';' : ',';
        List<List<String>> records = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < csv.length(); i++) {
            char ch = csv.charAt(i);
            if (ch == '"') {
                if (quoted && i + 1 < csv.length() && csv.charAt(i + 1) == '"') {
                    field.append('"'); i++;
                } else quoted = !quoted;
            } else if (ch == delimiter && !quoted) {
                row.add(field.toString()); field.setLength(0);
            } else if ((ch == '\n' || ch == '\r') && !quoted) {
                if (ch == '\r' && i + 1 < csv.length() && csv.charAt(i + 1) == '\n') i++;
                row.add(field.toString()); field.setLength(0);
                records.add(row); row = new ArrayList<>();
            } else field.append(ch);
        }
        if (quoted) throw new IllegalArgumentException("El CSV contiene una comilla sin cerrar");
        if (field.length() > 0 || !row.isEmpty()) {
            row.add(field.toString()); records.add(row);
        }
        return records;
    }

    private static String value(List<String> row, Map<String,Integer> index, String key) {
        Integer i = index.get(key);
        if (i == null || i >= row.size()) return null;
        String value = row.get(i).trim();
        return value.isEmpty() ? null : value;
    }

    private static String requiredValue(List<String> row, Map<String,Integer> index, String key) {
        String value = value(row,index,key);
        if (value == null) throw new IllegalArgumentException("Falta valor en columna " + key);
        return value;
    }

    private static BigDecimal amount(List<String> row, Map<String,Integer> index, String key) {
        String value = value(row,index,key);
        if (value == null) return BigDecimal.ZERO.setScale(2);
        String normalized = value.replace(" ", "");
        if (normalized.contains(",") && normalized.contains(".")) {
            normalized = normalized.lastIndexOf(',') > normalized.lastIndexOf('.')
                    ? normalized.replace(".", "").replace(",", ".") : normalized.replace(",", "");
        } else if (normalized.contains(",")) normalized = normalized.replace(",", ".");
        try { return new BigDecimal(normalized).setScale(2, java.math.RoundingMode.HALF_UP); }
        catch (NumberFormatException ex) { throw new IllegalArgumentException("Importe inválido en " + key); }
    }

    private static Instant parseDate(String value) {
        if (value == null) return null;
        try { return OffsetDateTime.parse(value).toInstant(); }
        catch (RuntimeException ignored) {
            try { return LocalDate.parse(value).atStartOfDay(java.time.ZoneOffset.UTC).toInstant(); }
            catch (RuntimeException ex) { throw new IllegalArgumentException("Fecha de liquidación inválida"); }
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) { throw new IllegalStateException("No se pudo calcular la huella del reporte", ex); }
    }

    record CsvRow(String sourceId, String orderId, String externalReference,
            String recordType, String description, Instant settlementDate, String currency,
            BigDecimal gross, BigDecimal mpFee, BigDecimal financingFee, BigDecimal shippingFee,
            BigDecimal taxes, BigDecimal telcoTax, BigDecimal netCredit, BigDecimal netDebit,
            String taxDetail) {}
    private record Payment(UUID id, String state, BigDecimal amount, String currency,
            UUID treasuryAccountId, UUID createdBy, String accountReference, String environment) {}
    private record ExistingMovement(UUID id, BigDecimal amount, String currency) {}
    private record Reconciliation(String state, UUID operationId, UUID feeMovementId,
            UUID taxMovementId, UUID shippingMovementId, String note) {
        static Reconciliation notApplicable(String note) { return new Reconciliation("NO_APLICA",null,null,null,null,note); }
        static Reconciliation unmatched(String note) { return new Reconciliation("SIN_VINCULO",null,null,null,null,note); }
        static Reconciliation difference(String note) { return new Reconciliation("DIFERENCIA",null,null,null,null,note); }
    }

    public record ImportCommand(String reportReference, String fileName, String currency,
            Instant periodStart, Instant periodEnd, String csvContent) {}
    public record ImportResult(UUID reportId, int totalLines, int matchedLines,
            int observedLines, String state, boolean replayed) {}
    public record DetailResult(int lineNumber, String sourceId, String orderId,
            String externalReference, String description, BigDecimal grossAmount,
            BigDecimal mpFee, BigDecimal financingFee, BigDecimal shippingFee,
            BigDecimal taxes, BigDecimal telcoTax, BigDecimal netCredit, BigDecimal netDebit,
            String state, String note) {}
}
