package ar.com.dimensiontech.gestion.integrations.mercadopago;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Posts a verified Point payment to the existing payment, account and cash ledgers.
 * A row lock and the unique treasury-operation index make the posting idempotent.
 */
@Service
public class PointPaymentSettlementService {
    private final JdbcTemplate jdbc;

    public PointPaymentSettlementService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public UUID findOperationId(String accountReference, String providerOrderId) {
        List<UUID> ids = jdbc.query("""
                SELECT op.id
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.terminal_operaciones terminal
                    ON terminal.id = op.terminal_operacion_id
                 WHERE op.proveedor = 'MERCADO_PAGO'
                   AND op.ambiente = 'sandbox'
                   AND op.cuenta_proveedor_ref = ?
                   AND terminal.orden_externa_id = ?
                 ORDER BY op.creado_en DESC
                 LIMIT 2
                """, (rs, row) -> rs.getObject(1, UUID.class), accountReference, providerOrderId);
        if (ids.size() != 1) {
            throw new IllegalStateException(ids.isEmpty()
                    ? "La orden Point no está vinculada a un cobro interno"
                    : "La orden Point está vinculada a más de un cobro interno");
        }
        return ids.get(0);
    }

    @Transactional
    public boolean confirm(UUID operationId, String accountReference,
            PointOrderGateway.PointOrder order) {
        List<Payment> rows = jdbc.query("""
                SELECT op.id, op.estado, op.proveedor, op.ambiente,
                       op.cuenta_proveedor_ref, op.referencia_interna,
                       op.importe, op.moneda, op.medio_pago_id,
                       op.cuenta_tesoreria_id, op.venta_id, op.caja_sesion_id,
                       op.terminal_operacion_id, op.creado_por,
                       terminal.orden_externa_id, terminal.terminal_id_externo,
                       terminal.importe AS importe_terminal, terminal.moneda AS moneda_terminal,
                       sale.numero_venta, sale.total AS total_venta, sale.moneda AS moneda_venta,
                       sale.caja_id, document.id AS documento_id
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.terminal_operaciones terminal
                    ON terminal.id = op.terminal_operacion_id
                  JOIN dimension_tech.ventas sale ON sale.id = op.venta_id
                  JOIN dimension_tech.caja_sesiones session ON session.id = op.caja_sesion_id
                  JOIN dimension_tech.documentos_cuenta_corriente document
                    ON document.venta_id = sale.id AND document.tipo = 'deuda_cliente'
                 WHERE op.id = ?
                 FOR UPDATE OF op, terminal, session
                """, (rs, row) -> new Payment(
                rs.getObject("id", UUID.class), rs.getString("estado"),
                rs.getString("proveedor"), rs.getString("ambiente"),
                rs.getString("cuenta_proveedor_ref"), rs.getString("referencia_interna"),
                rs.getBigDecimal("importe"), rs.getString("moneda").trim(),
                rs.getObject("medio_pago_id", UUID.class),
                rs.getObject("cuenta_tesoreria_id", UUID.class),
                rs.getObject("venta_id", UUID.class),
                rs.getObject("caja_sesion_id", UUID.class),
                rs.getObject("terminal_operacion_id", UUID.class),
                rs.getObject("creado_por", UUID.class),
                rs.getString("orden_externa_id"), rs.getString("terminal_id_externo"),
                rs.getBigDecimal("importe_terminal"), rs.getString("moneda_terminal").trim(),
                rs.getString("numero_venta"), rs.getBigDecimal("total_venta"),
                rs.getString("moneda_venta").trim(), rs.getObject("caja_id", UUID.class),
                rs.getObject("documento_id", UUID.class)), operationId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "El cobro pendiente no tiene todos sus vínculos internos");
        }
        Payment payment = rows.get(0);
        if ("CONFIRMADA".equalsIgnoreCase(payment.state())) return true;
        if (payment.treasuryAccountId() == null || payment.paymentMethodId() == null
                || payment.createdBy() == null) {
            throw new IllegalStateException("El cobro no tiene medio, cuenta de tesorería o usuario configurado");
        }
        if (!"PENDIENTE_CONFIRMACION".equalsIgnoreCase(payment.state())
                && !"RESULTADO_INCIERTO".equalsIgnoreCase(payment.state())) {
            throw new IllegalStateException("El cobro no está pendiente de confirmación");
        }

        requireEquals("MERCADO_PAGO", payment.provider(), "proveedor");
        requireEquals("sandbox", payment.environment(), "ambiente");
        requireEquals(accountReference, payment.accountReference(), "cuenta del proveedor");
        requireEquals(payment.providerOrderId(), order.id(), "orden externa");
        requireEquals(payment.internalReference(), order.externalReference(), "referencia interna");
        requireEquals(payment.terminalId(), order.terminalId(), "terminal");
        requireAmount(payment.amount(), payment.terminalAmount(), "importe de la orden interna");
        requireAmount(payment.amount(), order.amount(), "importe informado por Mercado Pago");
        requireEquals(payment.currency(), payment.terminalCurrency(), "moneda de la orden interna");
        requireEquals(payment.currency(), order.currency(), "moneda informada por Mercado Pago");

        // Do not credit a pending, cancelled, rejected or otherwise non-final order.
        if (!"processed".equalsIgnoreCase(order.status())
                || !"accredited".equalsIgnoreCase(order.statusDetail())) {
            throw new IllegalStateException("Mercado Pago todavía no informa un cobro acreditado");
        }

        Integer alreadyApplied = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.pagos_aplicaciones
                 WHERE operacion_pago_id = ? AND reversa_de_id IS NULL
                """, Integer.class, operationId);
        if (alreadyApplied == null || alreadyApplied == 0) {
            jdbc.update("""
                    INSERT INTO dimension_tech.pagos_aplicaciones
                        (id, operacion_pago_id, documento_cuenta_corriente_id,
                         importe_aplicado_pago, moneda_pago, importe_aplicado_documento,
                         moneda_documento, aplicado_en, aplicado_por)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), operationId, payment.documentId(),
                    payment.amount(), payment.currency(), payment.amount(), payment.currency(),
                    Timestamp.from(Instant.now()), payment.createdBy());
        }

        jdbc.update("""
                UPDATE dimension_tech.operaciones_pago
                   SET estado = 'CONFIRMADA', id_externo = ?, confirmado_en = now(),
                       actualizado_en = now()
                 WHERE id = ?
                """, order.id(), operationId);

        jdbc.update("""
                UPDATE dimension_tech.terminal_operaciones
                   SET estado = 'CONFIRMADA', orden_externa_id = ?, actualizado_en = now()
                 WHERE id = ?
                """, order.id(), payment.terminalOperationId());

        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, operacion_pago_id, tipo_movimiento, sentido,
                     importe, moneda, fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, ?, 'ingreso_bruto', 'ingreso', ?, ?, now(), ?, ?, now(), ?)
                ON CONFLICT DO NOTHING
                """, UUID.randomUUID(), payment.treasuryAccountId(), operationId,
                payment.amount(), payment.currency(), order.id(), "point-settlement-" + operationId);

        UUID treasuryMovementId = jdbc.queryForObject("""
                SELECT id FROM dimension_tech.tesoreria_movimientos
                 WHERE operacion_pago_id = ? AND tipo_movimiento = 'ingreso_bruto'
                   AND sentido = 'ingreso'
                """, UUID.class, operationId);
        jdbc.update("""
                INSERT INTO dimension_tech.caja_movimientos
                    (id, caja_id, caja_sesion_id, tesoreria_movimiento_id,
                     tipo_movimiento, creado_en, medio_pago_id)
                SELECT ?, ?, ?, ?, 'VENTA_PAGO', now(), ?
                 WHERE NOT EXISTS (
                     SELECT 1 FROM dimension_tech.caja_movimientos
                      WHERE tesoreria_movimiento_id = ?
                 )
                """, UUID.randomUUID(), payment.cashBoxId(), payment.cashSessionId(),
                treasuryMovementId, payment.paymentMethodId(), treasuryMovementId);

        BigDecimal appliedTotal = jdbc.queryForObject("""
                SELECT
                    COALESCE((SELECT SUM(importe_aplicado_documento)
                                FROM dimension_tech.pagos_aplicaciones
                               WHERE documento_cuenta_corriente_id = ? AND reversa_de_id IS NULL), 0)
                  + COALESCE((SELECT SUM(importe)
                                FROM dimension_tech.documentos_compensaciones
                               WHERE documento_deuda_id = ?), 0)
                """, BigDecimal.class, payment.documentId(), payment.documentId());
        String documentState = appliedTotal.compareTo(payment.saleTotal()) >= 0
                ? "pagado" : appliedTotal.signum() > 0 ? "parcial" : "pendiente";
        jdbc.update("UPDATE dimension_tech.documentos_cuenta_corriente SET estado = ? WHERE id = ?",
                documentState, payment.documentId());

        jdbc.update("""
                UPDATE dimension_tech.ventas
                   SET estado = CASE WHEN ? >= total THEN 'CONFIRMADA' ELSE 'PENDIENTE_PAGO' END,
                       confirmado_en = CASE WHEN ? >= total THEN now() ELSE NULL END
                 WHERE id = ? AND estado = 'PENDIENTE_PAGO'
                """, appliedTotal, appliedTotal, payment.saleId());
        return true;
    }

    private static void requireEquals(String expected, String actual, String field) {
        if (expected == null || actual == null || !expected.equalsIgnoreCase(actual)) {
            throw new IllegalStateException("No coincide " + field + " entre el cobro interno y Mercado Pago");
        }
    }

    private static void requireAmount(BigDecimal expected, BigDecimal actual, String field) {
        if (expected == null || actual == null || expected.compareTo(actual) != 0) {
            throw new IllegalStateException("No coincide el " + field + " con el cobro interno");
        }
    }

    private record Payment(UUID id, String state, String provider, String environment,
            String accountReference, String internalReference, BigDecimal amount, String currency,
            UUID paymentMethodId, UUID treasuryAccountId, UUID saleId, UUID cashSessionId,
            UUID terminalOperationId, UUID createdBy, String providerOrderId, String terminalId,
            BigDecimal terminalAmount, String terminalCurrency, String saleNumber,
            BigDecimal saleTotal, String saleCurrency, UUID cashBoxId, UUID documentId) {}
}
