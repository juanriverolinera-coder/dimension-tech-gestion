package ar.com.dimensiontech.gestion.sales;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Customer-initiated product exchanges. The returned goods become customer credit,
 * which is applied to the replacement sale. Only a positive difference is collected;
 * a negative difference remains as customer credit. No cash refund is created here.
 */
@Service
public class SalesExchangeService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final SalesReturnsService returns;
    private final SalesService sales;

    public SalesExchangeService(JdbcTemplate jdbc, AuthService auth,
                                SalesReturnsService returns, SalesService sales) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.returns = returns;
        this.sales = sales;
    }

    @Transactional
    public ExchangeResult exchange(SessionUser actor, UUID originalSaleId, ExchangeCommand command) {
        validate(command);
        lockKey(command.idempotencyKey());
        String payload = payloadHash(originalSaleId, command);
        List<ExchangeResult> replay = jdbc.query("""
                SELECT id, numero_cambio, devolucion_id, venta_reemplazo_id,
                       importe_articulos_devuelto, importe_reemplazo, importe_credito_aplicado,
                       diferencia_cobrada, saldo_favor_restante
                  FROM dimension_tech.ventas_cambios
                 WHERE idempotencia = ? AND payload_hash = ?
                """, (rs,n) -> new ExchangeResult(rs.getObject("id", UUID.class),
                rs.getString("numero_cambio"), rs.getObject("devolucion_id", UUID.class),
                rs.getObject("venta_reemplazo_id", UUID.class),
                rs.getBigDecimal("importe_articulos_devuelto"), rs.getBigDecimal("importe_reemplazo"),
                rs.getBigDecimal("importe_credito_aplicado"), rs.getBigDecimal("diferencia_cobrada"),
                rs.getBigDecimal("saldo_favor_restante")), command.idempotencyKey().trim(), payload);
        if (!replay.isEmpty()) return replay.get(0);
        Integer reused = jdbc.queryForObject("SELECT count(*) FROM dimension_tech.ventas_cambios WHERE idempotencia = ?",
                Integer.class, command.idempotencyKey().trim());
        if (reused != null && reused > 0) throw conflict("La clave de idempotencia ya fue usada con otros datos");

        SaleScope original = jdbc.query("""
                SELECT sucursal_id, cliente_id, estado, moneda
                  FROM dimension_tech.ventas WHERE id = ? FOR UPDATE
                """, (rs,n) -> new SaleScope(rs.getObject("sucursal_id", UUID.class),
                rs.getObject("cliente_id", UUID.class), rs.getString("estado"), rs.getString("moneda").trim()),
                originalSaleId).stream().findFirst().orElseThrow(() -> notFound("Venta original no encontrada"));
        auth.requirePermission(actor, "ventas.crear", original.branchId());
        if (!"CONFIRMADA".equalsIgnoreCase(original.state())) throw conflict("Solo se puede cambiar una venta confirmada");
        if (original.customerId() == null) throw conflict("Para registrar un cambio, la venta debe estar identificada con un cliente");

        BigDecimal replacementTotal = quoteReplacement(command.replacementLines(), original.currency());
        if (replacementTotal.signum() <= 0) throw bad("El valor de los productos de reemplazo debe ser mayor a cero");

        String returnKey = command.idempotencyKey().trim() + "-DEV";
        SalesReturnsService.ReturnResult returned = returns.refundForExchange(actor, originalSaleId,
                new SalesReturnsService.RefundCommand("SALDO_FAVOR", command.reason(),
                        returnKey, null, command.returnLines()));
        Settlement settlement = calculateSettlement(returned.amount(), replacementTotal);
        BigDecimal returnedValue = settlement.returnedValue();
        BigDecimal creditApplied = settlement.creditApplied();
        BigDecimal differenceDue = settlement.differenceDue();
        BigDecimal remainingCredit = settlement.remainingCredit();
        if (WalkInCustomer.ID.equals(original.customerId()) && remainingCredit.signum() > 0) {
            throw conflict("El cambio dejaría un saldo a favor. Para Consumidor Final, realizá el reintegro por el medio de pago original");
        }

        UUID creditDocumentId = jdbc.query("""
                SELECT id FROM dimension_tech.documentos_cuenta_corriente
                 WHERE numero_documento = ? AND cliente_id = ? AND tipo = 'credito_cliente'
                """, (rs,n) -> rs.getObject(1, UUID.class), "NC-" + returned.number(), original.customerId())
                .stream().findFirst().orElseThrow(() -> conflict("No se pudo localizar el saldo a favor generado por la devolución"));

        List<SalesService.PaymentAllocationInput> paymentInputs = command.payments() == null
                ? List.of() : command.payments().stream()
                .map(p -> new SalesService.PaymentAllocationInput(p.paymentMethodId(), p.amount(), p.transfer())).toList();
        if (differenceDue.signum() == 0 && !paymentInputs.isEmpty()) {
            throw bad("No corresponde cobrar una diferencia cuando el saldo a favor cubre todo el reemplazo");
        }
        if (differenceDue.signum() > 0 && paymentInputs.isEmpty()) {
            throw bad("Falta indicar el medio de pago para cobrar la diferencia del cambio");
        }
        BigDecimal supplied = paymentInputs.stream().map(SalesService.PaymentAllocationInput::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (supplied.compareTo(differenceDue) != 0) {
            throw bad("La suma de los medios de pago debe coincidir exactamente con la diferencia del cambio");
        }

        String replacementKey = command.idempotencyKey().trim() + "-REP";
        SalesService.Sale replacement = sales.createReplacementSale(actor,
                new SalesService.CreateSale(command.cashSessionId(), command.warehouseId(), original.customerId(),
                        null, replacementKey, command.replacementLines(), paymentInputs,
                        creditDocumentId, creditApplied));

        UUID changeId = UUID.randomUUID();
        String changeNumber = "C-" + changeId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        UUID replacementDocumentId = jdbc.query("""
                SELECT id FROM dimension_tech.documentos_cuenta_corriente
                 WHERE venta_id = ? AND tipo = 'deuda_cliente'
                 ORDER BY creado_en DESC LIMIT 1
                """, (rs,n) -> rs.getObject(1, UUID.class), replacement.id())
                .stream().findFirst().orElseThrow(() -> conflict("No se encontró el documento de la venta de reemplazo"));
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.ventas_cambios
                    (id, numero_cambio, venta_original_id, devolucion_id, venta_reemplazo_id,
                     documento_credito_id, documento_deuda_reemplazo_id,
                     importe_articulos_devuelto, importe_reemplazo, importe_credito_aplicado,
                     diferencia_cobrada, saldo_favor_restante, estado, motivo,
                     idempotencia, payload_hash, creado_por, creado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'COMPLETADO', ?, ?, ?, ?, ?)
                """, changeId, changeNumber, originalSaleId, returned.id(), replacement.id(),
                creditDocumentId, replacementDocumentId, returnedValue, replacementTotal,
                creditApplied, differenceDue, remainingCredit, command.reason().trim(),
                command.idempotencyKey().trim(), payload, actor.userId(), Timestamp.from(now));

        for (SalesReturnsService.RefundLineInput line : command.returnLines()) {
            UUID returnDetailId = jdbc.query("""
                    SELECT id FROM dimension_tech.ventas_devoluciones_detalles
                     WHERE devolucion_id = ? AND venta_detalle_id = ?
                    """, (rs,n) -> rs.getObject(1, UUID.class), returned.id(), line.saleDetailId())
                    .stream().findFirst().orElseThrow(() -> conflict("Falta el detalle de devolución del cambio"));
            BigDecimal returnedLineValue = jdbc.queryForObject("""
                    SELECT importe_reintegrado FROM dimension_tech.ventas_devoluciones_detalles WHERE id = ?
                    """, BigDecimal.class, returnDetailId);
            jdbc.update("""
                    INSERT INTO dimension_tech.ventas_cambios_detalles
                        (id, cambio_id, tipo_linea, devolucion_detalle_id, cantidad, valor)
                    VALUES (?, ?, 'DEVUELTO', ?, ?, ?)
                    """, UUID.randomUUID(), changeId, returnDetailId, line.quantity(), returnedLineValue);
        }

        Set<UUID> availableReplacementDetails = new HashSet<>(jdbc.query("""
                SELECT id FROM dimension_tech.ventas_detalles WHERE venta_id = ?
                """, (rs,n) -> rs.getObject(1, UUID.class), replacement.id()));
        for (SalesService.SaleLine line : replacement.lines()) {
            UUID detailId = jdbc.query("""
                    SELECT id FROM dimension_tech.ventas_detalles
                     WHERE venta_id = ? AND producto_id = ? AND cantidad = ?
                     ORDER BY id
                    """, (rs,n) -> rs.getObject(1, UUID.class), replacement.id(), line.productId(), line.quantity())
                    .stream().filter(availableReplacementDetails::contains).findFirst()
                    .orElseThrow(() -> conflict("Falta el detalle de producto entregado en el cambio"));
            availableReplacementDetails.remove(detailId);
            jdbc.update("""
                    INSERT INTO dimension_tech.ventas_cambios_detalles
                        (id, cambio_id, tipo_linea, venta_reemplazo_detalle_id, cantidad, valor)
                    VALUES (?, ?, 'ENTREGADO', ?, ?, ?)
                    """, UUID.randomUUID(), changeId, detailId, line.quantity(), line.subtotal());
        }
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'CAMBIO_PRODUCTO_COMPLETADO', 'VENTAS', 'ventas_cambios', ?, 'EXITO', ?)
                """, UUID.randomUUID(), actor.userId(), changeId, Timestamp.from(now));
        return new ExchangeResult(changeId, changeNumber, returned.id(), replacement.id(),
                returnedValue, replacementTotal, creditApplied, differenceDue, remainingCredit);
    }

    static Settlement calculateSettlement(BigDecimal returnedValue, BigDecimal replacementValue) {
        if (returnedValue == null || replacementValue == null
                || returnedValue.signum() <= 0 || replacementValue.signum() <= 0) {
            throw new IllegalArgumentException("Los importes del cambio deben ser positivos");
        }
        BigDecimal returned = returnedValue.setScale(2, RoundingMode.HALF_UP);
        BigDecimal replacement = replacementValue.setScale(2, RoundingMode.HALF_UP);
        BigDecimal credit = returned.min(replacement);
        return new Settlement(returned, replacement, credit,
                replacement.subtract(credit).setScale(2, RoundingMode.HALF_UP),
                returned.subtract(credit).setScale(2, RoundingMode.HALF_UP));
    }

    private BigDecimal quoteReplacement(List<SalesService.SaleLineInput> lines, String currency) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (SalesService.SaleLineInput line : lines) {
            List<BigDecimal> prices = jdbc.query("""
                    SELECT precio_venta_actual FROM dimension_tech.productos
                     WHERE id = ? AND upper(estado) = 'ACTIVO'
                       AND moneda_precio_venta = ?
                     FOR SHARE
                    """, (rs,n) -> rs.getBigDecimal(1), line.productId(), currency);
            if (prices.isEmpty()) throw bad("Producto de reemplazo inexistente, inactivo o con moneda diferente");
            total = total.add(line.quantity().multiply(prices.get(0)).setScale(2, RoundingMode.HALF_UP));
        }
        return total;
    }

    private void validate(ExchangeCommand c) {
        if (c == null || c.cashSessionId() == null || c.warehouseId() == null
                || blank(c.reason()) || c.reason().trim().length() > 500
                || blank(c.idempotencyKey()) || c.idempotencyKey().trim().length() > 90
                || c.returnLines() == null || c.returnLines().isEmpty()
                || c.replacementLines() == null || c.replacementLines().isEmpty()) {
            throw bad("Para cambiar un producto se requieren caja abierta, depósito, motivo, clave y productos devueltos y de reemplazo");
        }
        Set<UUID> returnIds = new HashSet<>();
        for (SalesReturnsService.RefundLineInput line : c.returnLines()) {
            if (line == null || line.saleDetailId() == null || line.quantity() == null
                    || line.quantity().signum() <= 0 || !returnIds.add(line.saleDetailId())) {
                throw bad("Los productos devueltos deben ser únicos y tener cantidad positiva");
            }
        }
        Set<UUID> replacementIds = new HashSet<>();
        for (SalesService.SaleLineInput line : c.replacementLines()) {
            if (line == null || line.productId() == null || line.quantity() == null
                    || line.quantity().signum() <= 0 || !replacementIds.add(line.productId())) {
                throw bad("Los productos de reemplazo deben ser únicos y tener cantidad positiva");
            }
        }
        if (c.payments() != null) {
            Set<UUID> methods = new HashSet<>();
            for (PaymentInput payment : c.payments()) {
                if (payment == null || payment.paymentMethodId() == null || payment.amount() == null
                        || payment.amount().signum() <= 0 || payment.amount().scale() > 2
                        || !methods.add(payment.paymentMethodId())) {
                    throw bad("Los medios de pago de la diferencia son inválidos");
                }
            }
        }
    }

    private String payloadHash(UUID saleId, ExchangeCommand c) {
        StringBuilder value = new StringBuilder().append(saleId).append('|').append(c.cashSessionId())
                .append('|').append(c.warehouseId()).append('|').append(c.reason().trim());
        c.returnLines().stream().sorted(java.util.Comparator.comparing(x -> x.saleDetailId().toString()))
                .forEach(x -> value.append("|R:").append(x.saleDetailId()).append(':')
                        .append(x.quantity().stripTrailingZeros().toPlainString()).append(':').append(x.productCondition()));
        c.replacementLines().stream().sorted(java.util.Comparator.comparing(x -> x.productId().toString()))
                .forEach(x -> value.append("|N:").append(x.productId()).append(':')
                        .append(x.quantity().stripTrailingZeros().toPlainString()));
        if (c.payments() != null) c.payments().stream()
                .sorted(java.util.Comparator.comparing(x -> x.paymentMethodId().toString()))
                .forEach(x -> value.append("|P:").append(x.paymentMethodId()).append(':')
                        .append(x.amount().stripTrailingZeros().toPlainString())
                        .append(x.transfer() == null ? "" : x.transfer().fingerprint()));
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private void lockKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key.trim());
    }
    private boolean blank(String value) { return value == null || value.isBlank(); }
    private ResponseStatusException bad(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
    private ResponseStatusException conflict(String message) { return new ResponseStatusException(HttpStatus.CONFLICT, message); }
    private ResponseStatusException notFound(String message) { return new ResponseStatusException(HttpStatus.NOT_FOUND, message); }

    public record PaymentInput(UUID paymentMethodId, BigDecimal amount, SalesService.TransferConfirmation transfer) {
        public PaymentInput(UUID paymentMethodId, BigDecimal amount) { this(paymentMethodId, amount, null); }
    }
    public record ExchangeCommand(UUID cashSessionId, UUID warehouseId, String reason,
                                  String idempotencyKey,
                                  List<SalesReturnsService.RefundLineInput> returnLines,
                                  List<SalesService.SaleLineInput> replacementLines,
                                  List<PaymentInput> payments) {}
    public record ExchangeResult(UUID id, String number, UUID returnId, UUID replacementSaleId,
                                 BigDecimal returnedValue, BigDecimal replacementValue,
                                 BigDecimal creditApplied, BigDecimal differenceDue,
                                 BigDecimal remainingCredit) {}
    record Settlement(BigDecimal returnedValue, BigDecimal replacementValue,
                      BigDecimal creditApplied, BigDecimal differenceDue,
                      BigDecimal remainingCredit) {}
    private record SaleScope(UUID branchId, UUID customerId, String state, String currency) {}
}
