package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderPaymentService {
    private static final String INTERNAL_ACCOUNT_REFERENCE = "DIMENSION_TECH_ORDENES";
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public OrderPaymentService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional(readOnly = true)
    public OrderPaymentSummary summary(SessionUser actor, UUID orderId) {
        OrderScope order = loadOrder(orderId, false);
        List<String> permissions = auth.effectivePermissions(actor, order.branchId());
        if (!permissions.contains("ordenes.ver") && !permissions.contains("ventas.ver") && !permissions.contains("ventas.crear")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "No tenés permiso para consultar cobros de esta orden");
        }
        return summaryInternal(orderId);
    }

    @Transactional
    public OrderPaymentResult collect(SessionUser actor, UUID orderId, CollectCommand command) {
        if (command == null || command.cashSessionId() == null || command.paymentMethodId() == null
                || command.amount() == null || command.amount().signum() <= 0
                || command.amount().scale() > 2 || blank(command.idempotencyKey())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Sesión de caja, medio de pago, importe positivo y clave idempotente son obligatorios");
        }
        String key = normalizeKey(command.idempotencyKey());
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, "order-payment:" + key);

        OrderScope order = loadOrder(orderId, true);
        auth.requirePermission(actor, "ventas.crear", order.branchId());
        auth.requirePermission(actor, "caja.ver", order.branchId());

        CashScope cash = loadCashSession(command.cashSessionId());
        if (!order.branchId().equals(cash.branchId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La sesión de caja y la orden deben pertenecer a la misma sucursal");
        }

        DebtDocument document = loadOrderDebt(orderId, true);
        if (document == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El presupuesto debe estar autorizado antes de registrar una seña o un cobro");
        }
        if (!order.customerId().equals(document.customerId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El documento de deuda no corresponde al cliente de la orden");
        }

        if (!cash.currency().equalsIgnoreCase(document.currency())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La moneda de la caja no coincide con la moneda del presupuesto");
        }

        PriorPayment prior = loadPriorPayment(key);
        if (prior != null) {
            if (!prior.orderId().equals(orderId) || !prior.documentId().equals(document.id())
                    || !prior.cashSessionId().equals(command.cashSessionId())
                    || !prior.paymentMethodId().equals(command.paymentMethodId())
                    || prior.amount().compareTo(command.amount()) != 0
                    || !prior.currency().equalsIgnoreCase(cash.currency())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La clave idempotente ya fue utilizada con otro cobro");
            }
            return new OrderPaymentResult(prior.operationId(), true, summaryInternal(orderId));
        }
        if (List.of("CANCELADA", "CANCELADO", "ANULADA", "ANULADO").contains(order.statusCode().toUpperCase())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede cobrar una orden cancelada");
        }
        if (!"ABIERTA".equalsIgnoreCase(cash.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La sesión de caja no está abierta");
        }

        PaymentMethod method = loadPaymentMethod(command.paymentMethodId());
        String methodIdentity = ((method.provider() == null ? "" : method.provider()) + " " + method.code()).toUpperCase();
        if (method.requiresConfirmation() || methodIdentity.contains("MERCADO_PAGO")
                || methodIdentity.contains("MERCADOPAGO") || methodIdentity.contains("POINT")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Este medio requiere confirmación externa y no puede registrarse como cobrado por este formulario");
        }
        UUID accountId = method.affectsPhysicalCash()
                ? loadCashAccount(cash.boxCode(), cash.currency(), cash.branchId())
                : loadConfiguredPaymentAccount(method.id(), cash.branchId(), cash.currency());

        BigDecimal paid = netApplied(document.id());
        BigDecimal outstanding = document.originalAmount().subtract(paid).setScale(2, RoundingMode.HALF_UP);
        if (outstanding.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La orden ya está totalmente cobrada");
        }
        BigDecimal amount = command.amount().setScale(2, RoundingMode.HALF_UP);
        if (amount.compareTo(outstanding) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El importe supera el saldo pendiente de la orden");
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El importe debe ser positivo");
        }

        UUID operationId = UUID.randomUUID();
        UUID treasuryMovementId = UUID.randomUUID();
        Instant now = Instant.now();
        String reference = "OC-" + order.orderNumber() + "-" + operationId.toString().substring(0, 8);
        String movementKey = "order-payment-" + digest(key);

        jdbc.update("""
                INSERT INTO dimension_tech.operaciones_pago
                    (id, tipo_operacion, estado, medio_pago_id, cuenta_tesoreria_id,
                     proveedor, ambiente, cuenta_proveedor_ref, referencia_interna,
                     clave_idempotencia, importe, moneda, iniciado_en, confirmado_en,
                     creado_por, creado_en, actualizado_en, caja_sesion_id)
                VALUES (?, 'COBRO_ORDEN', 'CONFIRMADA', ?, ?, 'INTERNO', 'produccion',
                        ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, operationId, method.id(), accountId, INTERNAL_ACCOUNT_REFERENCE,
                reference, key, amount, cash.currency(), Timestamp.from(now), Timestamp.from(now),
                actor.userId(), Timestamp.from(now), Timestamp.from(now), command.cashSessionId());

        jdbc.update("""
                INSERT INTO dimension_tech.pagos_aplicaciones
                    (id, operacion_pago_id, documento_cuenta_corriente_id,
                     importe_aplicado_pago, moneda_pago, importe_aplicado_documento,
                     moneda_documento, aplicado_en, aplicado_por)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), operationId, document.id(), amount, cash.currency(),
                amount, document.currency(), Timestamp.from(now), actor.userId());

        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, operacion_pago_id, tipo_movimiento, sentido,
                     importe, moneda, fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, ?, 'COBRO_ORDEN', 'ingreso', ?, ?, ?, ?, ?, ?, ?)
                """, treasuryMovementId, accountId, operationId, amount, cash.currency(),
                Timestamp.from(now), reference, actor.userId(), Timestamp.from(now), movementKey);

        jdbc.update("""
                INSERT INTO dimension_tech.caja_movimientos
                    (id, caja_id, caja_sesion_id, tesoreria_movimiento_id,
                     tipo_movimiento, creado_en, medio_pago_id)
                VALUES (?, ?, ?, ?, 'COBRO_ORDEN', ?, ?)
                """, UUID.randomUUID(), cash.boxId(), command.cashSessionId(),
                treasuryMovementId, Timestamp.from(now), method.id());

        BigDecimal newPaid = paid.add(amount).setScale(2, RoundingMode.HALF_UP);
        String documentState = newPaid.compareTo(document.originalAmount()) >= 0
                ? "pagado" : "parcial";
        jdbc.update("UPDATE dimension_tech.documentos_cuenta_corriente SET estado = ? WHERE id = ?",
                documentState, document.id());

        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'COBRO_ORDEN_REGISTRADO', 'ORDENES', 'documentos_cuenta_corriente', ?, 'EXITO', ?)
                """, UUID.randomUUID(), actor.userId(), document.id(), Timestamp.from(now));

        return new OrderPaymentResult(operationId, false, summaryInternal(orderId));
    }

    private OrderPaymentSummary summaryInternal(UUID orderId) {
        DebtDocument document = loadOrderDebt(orderId, false);
        if (document == null) {
            List<BudgetStatus> budgets = jdbc.query("""
                    SELECT p.estado, v.total, v.moneda
                      FROM dimension_tech.presupuestos p
                      JOIN dimension_tech.presupuesto_versiones v ON v.id = p.version_actual_id
                     WHERE p.orden_id = ?
                     ORDER BY p.creado_en DESC LIMIT 1
                    """, (rs, row) -> new BudgetStatus(rs.getString("estado"),
                    rs.getBigDecimal("total"), rs.getString("moneda").trim()), orderId);
            if (!budgets.isEmpty() && "AUTORIZADO".equalsIgnoreCase(budgets.get(0).state())
                    && budgets.get(0).total().signum() == 0) {
                return new OrderPaymentSummary(orderId, null, null, budgets.get(0).currency(),
                        BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, "SIN_CARGO", List.of());
            }
            return new OrderPaymentSummary(orderId, null, null, null, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, "SIN_PRESUPUESTO", List.of());
        }
        BigDecimal paid = netApplied(document.id());
        BigDecimal outstanding = document.originalAmount().subtract(paid).setScale(2, RoundingMode.HALF_UP);
        if (outstanding.signum() < 0) {
            throw new IllegalStateException("Los cobros aplicados superan el importe original de la orden");
        }
        String state = outstanding.signum() == 0 ? "PAGADO" : paid.signum() > 0 ? "PARCIAL" : "PENDIENTE";
        List<OrderPaymentLine> payments = jdbc.query("""
                SELECT op.id,
                       pa.importe_aplicado_documento - COALESCE((
                           SELECT SUM(reversa.importe_aplicado_documento)
                             FROM dimension_tech.pagos_aplicaciones reversa
                            WHERE reversa.reversa_de_id = pa.id
                       ), 0) AS importe_neto,
                       pa.moneda_documento AS moneda, op.referencia_interna,
                       op.confirmado_en, COALESCE(mp.nombre, mp.codigo, 'Medio de pago') AS payment_method
                  FROM dimension_tech.pagos_aplicaciones pa
                  JOIN dimension_tech.operaciones_pago op ON op.id = pa.operacion_pago_id
                  LEFT JOIN dimension_tech.medios_pago mp ON mp.id = op.medio_pago_id
                 WHERE pa.documento_cuenta_corriente_id = ? AND pa.reversa_de_id IS NULL
                 ORDER BY op.confirmado_en DESC, op.creado_en DESC
                """, (rs, row) -> new OrderPaymentLine(
                rs.getObject("id", UUID.class), rs.getBigDecimal("importe_neto"),
                rs.getString("moneda").trim(), rs.getString("referencia_interna"),
                rs.getTimestamp("confirmado_en") == null ? null : rs.getTimestamp("confirmado_en").toInstant(),
                rs.getString("payment_method")), document.id());
        return new OrderPaymentSummary(orderId, document.id(), document.number(),
                document.currency(), document.originalAmount(), paid, outstanding, state, payments);
    }

    private BigDecimal netApplied(UUID documentId) {
        BigDecimal value = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN reversa_de_id IS NULL
                                         THEN importe_aplicado_documento
                                         ELSE -importe_aplicado_documento END), 0)
                  FROM dimension_tech.pagos_aplicaciones
                 WHERE documento_cuenta_corriente_id = ?
                """, BigDecimal.class, documentId);
        return value == null ? BigDecimal.ZERO.setScale(2) : value.setScale(2, RoundingMode.HALF_UP);
    }

    private DebtDocument loadOrderDebt(UUID orderId, boolean forUpdate) {
        String sql = """
                SELECT id, cliente_id, numero_documento, importe_original, moneda, estado
                  FROM dimension_tech.documentos_cuenta_corriente
                 WHERE orden_id = ? AND tipo = 'deuda_cliente' AND lower(estado) <> 'anulado'
                 ORDER BY creado_en DESC LIMIT 1
                """ + (forUpdate ? " FOR UPDATE" : "");
        return jdbc.query(sql, (rs, row) -> new DebtDocument(
                rs.getObject("id", UUID.class), rs.getObject("cliente_id", UUID.class),
                rs.getString("numero_documento"), rs.getBigDecimal("importe_original"),
                rs.getString("moneda").trim(), rs.getString("estado")), orderId)
                .stream().findFirst().orElse(null);
    }

    private OrderScope loadOrder(UUID orderId, boolean forUpdate) {
        String sql = """
                SELECT o.id, o.numero_orden, o.cliente_id, o.sucursal_id, eo.codigo AS status_code
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE o.id = ?
                """ + (forUpdate ? " FOR UPDATE OF o" : "");
        return jdbc.query(sql, (rs, row) -> new OrderScope(
                rs.getObject("id", UUID.class), rs.getString("numero_orden"),
                rs.getObject("cliente_id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                rs.getString("status_code")), orderId)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada"));
    }

    private CashScope loadCashSession(UUID sessionId) {
        return jdbc.query("""
                SELECT s.caja_id, s.estado, s.moneda, c.sucursal_id, c.codigo AS box_code
                  FROM dimension_tech.caja_sesiones s
                  JOIN dimension_tech.cajas c ON c.id = s.caja_id
                 WHERE s.id = ? FOR UPDATE OF s
                """, (rs, row) -> new CashScope(rs.getObject("caja_id", UUID.class),
                rs.getString("estado"), rs.getString("moneda").trim(),
                rs.getObject("sucursal_id", UUID.class), rs.getString("box_code")), sessionId)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Sesión de caja no encontrada"));
    }

    private PaymentMethod loadPaymentMethod(UUID id) {
        return jdbc.query("""
                SELECT id, codigo, proveedor, requiere_confirmacion, afecta_caja_fisica
                  FROM dimension_tech.medios_pago WHERE id = ? AND activo = true
                """, (rs, row) -> new PaymentMethod(rs.getObject("id", UUID.class),
                rs.getString("codigo"), rs.getString("proveedor"), rs.getBoolean("requiere_confirmacion"),
                rs.getBoolean("afecta_caja_fisica")), id)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.BAD_REQUEST, "Medio de pago inexistente o inactivo"));
    }

    private UUID loadCashAccount(String boxCode, String currency, UUID branchId) {
        List<UUID> rows = jdbc.query("""
                SELECT id FROM dimension_tech.tesoreria_cuentas
                 WHERE codigo = ? AND moneda = ? AND activa = true
                   AND lower(tipo) = 'caja' AND sucursal_id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), "CAJA-" + boxCode, currency, branchId);
        if (rows.size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No existe una única cuenta de tesorería de caja activa para esta sucursal y moneda");
        }
        return rows.get(0);
    }

    private UUID loadConfiguredPaymentAccount(UUID paymentMethodId, UUID branchId, String currency) {
        List<UUID> rows = jdbc.query("""
                SELECT mpc.cuenta_tesoreria_id
                  FROM dimension_tech.medios_pago_cuentas mpc
                  JOIN dimension_tech.tesoreria_cuentas tc ON tc.id = mpc.cuenta_tesoreria_id
                 WHERE mpc.medio_pago_id = ? AND mpc.sucursal_id = ? AND mpc.moneda = ?
                   AND mpc.activo = true AND tc.activa = true
                   AND tc.moneda = mpc.moneda
                   AND (tc.sucursal_id IS NULL OR tc.sucursal_id = mpc.sucursal_id)
                """, (rs, row) -> rs.getObject(1, UUID.class), paymentMethodId, branchId, currency);
        if (rows.size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El medio de pago no tiene una única cuenta de tesorería configurada para esta sucursal y moneda");
        }
        return rows.get(0);
    }

    private PriorPayment loadPriorPayment(String key) {
        return jdbc.query("""
                SELECT op.id, op.importe, op.moneda, op.caja_sesion_id, op.medio_pago_id,
                       pa.documento_cuenta_corriente_id, d.orden_id
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.pagos_aplicaciones pa ON pa.operacion_pago_id = op.id
                  JOIN dimension_tech.documentos_cuenta_corriente d
                    ON d.id = pa.documento_cuenta_corriente_id
                 WHERE op.proveedor = 'INTERNO' AND op.cuenta_proveedor_ref = ?
                   AND op.ambiente = 'produccion' AND op.clave_idempotencia = ?
                   AND pa.reversa_de_id IS NULL
                 LIMIT 1
                """, (rs, row) -> new PriorPayment(rs.getObject("id", UUID.class),
                rs.getBigDecimal("importe"), rs.getString("moneda").trim(),
                rs.getObject("caja_sesion_id", UUID.class), rs.getObject("medio_pago_id", UUID.class),
                rs.getObject("documento_cuenta_corriente_id", UUID.class),
                rs.getObject("orden_id", UUID.class)), INTERNAL_ACCOUNT_REFERENCE, key)
                .stream().findFirst().orElse(null);
    }

    private String normalizeKey(String value) {
        String key = value.trim();
        if (key.isBlank() || key.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La clave idempotente debe tener entre 1 y 128 caracteres");
        }
        return key;
    }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }

    private record BudgetStatus(String state, BigDecimal total, String currency) {}
    private record OrderScope(UUID id, String orderNumber, UUID customerId, UUID branchId, String statusCode) {}
    private record CashScope(UUID boxId, String state, String currency, UUID branchId, String boxCode) {}
    private record DebtDocument(UUID id, UUID customerId, String number, BigDecimal originalAmount,
                                String currency, String state) {}
    private record PaymentMethod(UUID id, String code, String provider, boolean requiresConfirmation, boolean affectsPhysicalCash) {}
    private record PriorPayment(UUID operationId, BigDecimal amount, String currency, UUID cashSessionId,
                                UUID paymentMethodId, UUID documentId, UUID orderId) {}

    public record CollectCommand(UUID cashSessionId, UUID paymentMethodId, BigDecimal amount, String idempotencyKey) {}
    public record OrderPaymentLine(UUID id, BigDecimal amount, String currency, String reference,
                                   Instant confirmedAt, String paymentMethod) {}
    public record OrderPaymentSummary(UUID orderId, UUID documentId, String documentNumber, String currency,
                                      BigDecimal total, BigDecimal paid, BigDecimal outstanding,
                                      String state, List<OrderPaymentLine> payments) {}
    public record OrderPaymentResult(UUID operationId, boolean replayed, OrderPaymentSummary summary) {}
}
