package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.mercadopago.PointOrderGateway.Scope;
import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.RestClientResponseException;

/**
 * POS Point orchestration. The local intent commits before the provider is called.
 * Retrying an uncertain create always reuses the persisted provider idempotency key.
 */
@Service
public class PointPosService {
    private static final Logger log = LoggerFactory.getLogger(PointPosService.class);
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final IntegrationProperties.MercadoPago properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MercadoPagoInstallation installation;

    private IntegrationProperties.MercadoPago settings() {
        return installation == null ? properties : installation.resolve(properties);
    }
    private final PointOrderGateway gateway;
    private final PointPaymentSettlementService settlement;
    private final TransactionTemplate tx;

    public PointPosService(JdbcTemplate jdbc, AuthService auth, IntegrationProperties properties,
            PointOrderGateway gateway, PointPaymentSettlementService settlement,
            PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.properties = properties.mercadoPago();
        this.gateway = gateway;
        this.settlement = settlement;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public StartResult start(SessionUser actor, StartCommand command) {
        Intent intent = tx.execute(status -> {
            lockConfiguration();
            return persistIntent(actor, command, requireScope());
        });
        if (intent == null) throw new IllegalStateException("No se pudo persistir la intención Point");
        if ("CONFIRMADA".equalsIgnoreCase(intent.operationState())) return result(intent, "CONFIRMADA");
        if (intent.providerOrderId() != null) return reconcile(intent);
        try {
            PointOrderGateway.PointOrder order = gateway.create(new PointOrderGateway.CreatePointOrder(
                    intent.operationId(), intent.terminalId(), intent.amount(), intent.currency(),
                    intent.externalReference(), intent.providerIdempotencyKey()), intent.scope());
            if (order == null || order.id() == null || order.id().isBlank()
                    || !intent.externalReference().equals(order.externalReference())
                    || order.amount() == null || order.amount().compareTo(intent.amount()) != 0
                    || !intent.currency().equalsIgnoreCase(order.currency())
                    || !intent.terminalId().equals(order.terminalId())) {
                throw new IllegalStateException("La respuesta de Point no coincide con la intención local");
            }
            settlement.attachOrder(intent.operationId(), intent.scope(), order);
            Intent attached = intent.withOrder(order.id());
            if ("processed".equalsIgnoreCase(order.status())
                    && "accredited".equalsIgnoreCase(order.statusDetail())) {
                settlement.confirm(intent.operationId(), intent.scope(), order);
                return result(attached, "CONFIRMADA");
            }
            if (settlement.resolveFinalNonPayment(intent.operationId(), intent.scope(), order)) {
                return result(attached, "failed".equalsIgnoreCase(order.status()) || "rejected".equalsIgnoreCase(order.status())
                        ? "RECHAZADA" : "CANCELADA", PointFailure.clean(order.statusDetail()));
            }
            return result(attached, "PENDIENTE_CONFIRMACION");
        } catch (RestClientResponseException failure) {
            int statusCode = failure.getStatusCode().value();
            if (java.util.Set.of(400, 401, 403, 404, 422).contains(statusCode)) {
                try {
                    settlement.rejectUncreatedOperation(intent.operationId(),
                            intent.scope(), statusCode, PointFailure.describe(failure));
                    return result(intent, "RECHAZADA", PointFailure.describe(failure));
                } catch (RuntimeException unresolved) {
                    settlement.markUncertain(intent.operationId(), PointFailure.describe(failure));
                    return result(intent, "RESULTADO_INCIERTO", PointFailure.describe(failure));
                }
            }
            settlement.markUncertain(intent.operationId(), PointFailure.describe(failure));
            return result(intent, "RESULTADO_INCIERTO", PointFailure.describe(failure));
        } catch (RuntimeException failure) {
            settlement.markUncertain(intent.operationId(), PointFailure.describe(failure));
            return result(intent, "RESULTADO_INCIERTO", PointFailure.describe(failure));
        }
    }

    public PaymentStatus statusBySaleNumber(SessionUser actor, UUID branchId, String number) {
        List<String> permissions = auth.effectivePermissions(actor, branchId);
        if (!permissions.contains("ventas.ver") && !permissions.contains("ventas.crear")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tenés permiso para consultar cobros de esta sucursal");
        }
        UUID id = jdbc.query("""
                SELECT op.id FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.ventas v ON v.id = op.venta_id
                 WHERE v.sucursal_id = ? AND v.numero_venta = upper(?)
                   AND upper(op.proveedor) = 'MERCADO_PAGO' AND op.terminal_operacion_id IS NOT NULL
                 ORDER BY op.creado_en DESC LIMIT 1
                """, (rs, row) -> rs.getObject(1, UUID.class), branchId, number.strip()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No hay un cobro Point para ese número de venta"));
        return status(actor, id);
    }

    public PaymentStatus status(SessionUser actor, UUID operationId) {
        PaymentStatus status = jdbc.query("""
                SELECT op.id, op.venta_id, sale.estado AS sale_state, op.estado,
                       op.id_externo, op.importe, op.moneda, op.actualizado_en,
                       sale.sucursal_id, sale.numero_venta, terminal.response_saneada ->> 'diagnostic' AS diagnostic
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.terminal_operaciones terminal ON terminal.id = op.terminal_operacion_id
                  JOIN dimension_tech.ventas sale ON sale.id = op.venta_id
                 WHERE op.id = ? AND upper(op.proveedor) = 'MERCADO_PAGO'
                   AND op.terminal_operacion_id IS NOT NULL
                """, (rs, n) -> new PaymentStatus(
                rs.getObject("id", UUID.class), rs.getObject("venta_id", UUID.class),
                rs.getString("sale_state"), rs.getString("estado"), rs.getString("id_externo"),
                rs.getBigDecimal("importe"), rs.getString("moneda"),
                rs.getTimestamp("actualizado_en").toInstant(),
                rs.getObject("sucursal_id", UUID.class), rs.getString("numero_venta"), rs.getString("diagnostic")), operationId)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Operación Point no encontrada"));
        List<String> permissions = auth.effectivePermissions(actor, status.branchId());
        if (!permissions.contains("ventas.ver") && !permissions.contains("ventas.crear")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tenés permiso para consultar cobros de esta sucursal");
        }
        return status;
    }

    public CancelResult cancel(SessionUser actor, UUID operationId, CancelCommand command) {
        CancelIntent intent = tx.execute(status -> {
            lockConfiguration();
            return persistCancel(actor, operationId, command, requireScope());
        });
        if (intent == null) throw new IllegalStateException("No se pudo persistir la solicitud de cancelación Point");
        if ("CONFIRMADA".equalsIgnoreCase(intent.operationState())) {
            return new CancelResult(operationId, intent.providerOrderId(), "CONFIRMADA");
        }
        if ("CANCELADA".equalsIgnoreCase(intent.operationState())) {
            return new CancelResult(operationId, intent.providerOrderId(), "CANCELADA");
        }
        if ("RECHAZADA".equalsIgnoreCase(intent.operationState())) {
            return new CancelResult(operationId, intent.providerOrderId(), "RECHAZADA");
        }
        try {
            PointOrderGateway.PointOrder current = gateway.get(intent.providerOrderId(), intent.scope());
            if (current == null || !intent.providerOrderId().equals(current.id())) {
                throw new IllegalStateException("No se pudo verificar la orden antes de cancelarla");
            }
            if ("processed".equalsIgnoreCase(current.status())
                    && "accredited".equalsIgnoreCase(current.statusDetail())) {
                settlement.confirm(operationId, intent.scope(), current);
                return new CancelResult(operationId, intent.providerOrderId(), "CONFIRMADA");
            }
            if (settlement.resolveFinalNonPayment(operationId, intent.scope(), current)) {
                return new CancelResult(operationId, intent.providerOrderId(),
                        "failed".equalsIgnoreCase(current.status()) ? "RECHAZADA" : "CANCELADA");
            }
            String providerState = current.status() == null ? "" : current.status().toLowerCase(java.util.Locale.ROOT);
            if (!"created".equals(providerState) && !"at_terminal".equals(providerState)) {
                return new CancelResult(operationId, intent.providerOrderId(), "PENDIENTE_CONFIRMACION");
            }
            PointOrderGateway.PointOrder response = gateway.cancel(intent.providerOrderId(),
                    intent.providerCancelKey(), "at_terminal".equals(providerState), intent.scope());
            if (response == null || !intent.providerOrderId().equals(response.id())) {
                throw new IllegalStateException("La respuesta de cancelación no coincide con la orden Point");
            }
            tx.executeWithoutResult(status -> saveCancelResponse(operationId, response));
            if ("processed".equalsIgnoreCase(response.status())
                    && "accredited".equalsIgnoreCase(response.statusDetail())) {
                settlement.confirm(operationId, intent.scope(), response);
                return new CancelResult(operationId, intent.providerOrderId(), "CONFIRMADA");
            }
            if (settlement.resolveFinalNonPayment(operationId, intent.scope(), response)) {
                return new CancelResult(operationId, intent.providerOrderId(),
                        "failed".equalsIgnoreCase(response.status()) ? "RECHAZADA" : "CANCELADA");
            }
            return new CancelResult(operationId, intent.providerOrderId(), "PENDIENTE_CONFIRMACION");
        } catch (RuntimeException failure) {
            tx.executeWithoutResult(status -> markCancelUncertain(operationId));
            return new CancelResult(operationId, intent.providerOrderId(), "RESULTADO_INCIERTO");
        }
    }

    private CancelIntent persistCancel(SessionUser actor, UUID operationId, CancelCommand command, Scope scope) {
        if (operationId == null || command == null || command.idempotencyKey() == null
                || command.idempotencyKey().isBlank() || command.idempotencyKey().trim().length() > 128
                || command.reason() == null || command.reason().isBlank()
                || command.reason().trim().length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Motivo y clave de idempotencia de cancelación obligatorios");
        }
        List<CancelIntent> rows = jdbc.query("""
                SELECT op.id, op.estado, op.proveedor, op.ambiente, op.cuenta_proveedor_ref,
                       op.id_externo, terminal.id AS terminal_operation_id,
                       terminal.cancel_idempotency_key, terminal.cancel_payload_hash,
                       sale.id AS sale_id, sale.sucursal_id
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.terminal_operaciones terminal ON terminal.id = op.terminal_operacion_id
                  JOIN dimension_tech.ventas sale ON sale.id = op.venta_id
                 WHERE op.id = ? FOR UPDATE OF op, terminal, sale
                """, (rs, n) -> new CancelIntent(rs.getObject("id", UUID.class),
                rs.getString("estado"), rs.getString("proveedor"), rs.getString("ambiente"),
                rs.getString("cuenta_proveedor_ref"), rs.getString("id_externo"),
                rs.getObject("terminal_operation_id", UUID.class),
                rs.getString("cancel_idempotency_key"), rs.getString("cancel_payload_hash"),
                rs.getObject("sale_id", UUID.class), rs.getObject("sucursal_id", UUID.class)), operationId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Operación Point no encontrada");
        CancelIntent prior = rows.get(0);
        auth.requirePermission(actor, "ventas.crear", prior.branchId());
        if (!"MERCADO_PAGO".equalsIgnoreCase(prior.provider())
                || !scope.equals(prior.scope())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La operación no pertenece a la cuenta y al entorno Point activos");
        }
        if ("CONFIRMADA".equalsIgnoreCase(prior.operationState())
                || "CANCELADA".equalsIgnoreCase(prior.operationState())
                || "RECHAZADA".equalsIgnoreCase(prior.operationState())) return prior;
        if (!"PENDIENTE_CONFIRMACION".equalsIgnoreCase(prior.operationState())
                && !"RESULTADO_INCIERTO".equalsIgnoreCase(prior.operationState())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La operación no admite cancelación en su estado actual");
        }
        if (prior.providerOrderId() == null || prior.providerOrderId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La orden todavía no tiene identificador del proveedor; primero debe resolverse su creación idempotente");
        }
        String requestHash = digest(operationId + "|" + command.idempotencyKey().trim()
                + "|" + command.reason().trim());
        String providerKey = "point-cancel-" + digest(operationId + "|" + command.idempotencyKey().trim()).substring(0, 48);
        if (prior.cancelIdempotencyKey() != null) {
            if (!requestHash.equals(prior.cancelPayloadHash())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La cancelación ya fue solicitada con otra clave o motivo");
            }
            return prior.withProviderCancelKey(prior.cancelIdempotencyKey());
        }
        jdbc.update("""
                UPDATE dimension_tech.terminal_operaciones
                   SET cancel_idempotency_key = ?, cancel_payload_hash = ?,
                       cancel_requested_en = now(), cancel_reason = ?, actualizado_en = now()
                 WHERE id = ?
                """, providerKey, requestHash, command.reason().trim(), prior.terminalOperationId());
        audit(actor.userId(), "CANCELACION_POINT_SOLICITADA", prior.saleId());
        return prior.withProviderCancelKey(providerKey);
    }

    private void saveCancelResponse(UUID operationId, PointOrderGateway.PointOrder response) {
        jdbc.update("""
                UPDATE dimension_tech.terminal_operaciones
                   SET cancel_response_saneada = jsonb_build_object(
                           'id', ?, 'status', ?, 'statusDetail', ?),
                       actualizado_en = now()
                 WHERE id = (SELECT terminal_operacion_id
                               FROM dimension_tech.operaciones_pago WHERE id = ?)
                """, response.id(), response.status(), response.statusDetail(), operationId);
    }

    private void markCancelUncertain(UUID operationId) {
        jdbc.update("""
                UPDATE dimension_tech.terminal_operaciones
                   SET actualizado_en = now()
                 WHERE id = (SELECT terminal_operacion_id
                               FROM dimension_tech.operaciones_pago WHERE id = ?)
                """, operationId);
    }

    private StartResult reconcile(Intent intent) {
        try {
            PointOrderGateway.PointOrder current = gateway.get(intent.providerOrderId(), intent.scope());
            if (current == null || !intent.providerOrderId().equals(current.id())) {
                throw new IllegalStateException("La consulta de Point no devolvió la orden persistida");
            }
            if ("processed".equalsIgnoreCase(current.status())
                    && "accredited".equalsIgnoreCase(current.statusDetail())) {
                settlement.confirm(intent.operationId(), intent.scope(), current);
                return result(intent, "CONFIRMADA");
            }
            if (settlement.resolveFinalNonPayment(intent.operationId(), intent.scope(), current)) {
                return result(intent, "failed".equalsIgnoreCase(current.status()) || "rejected".equalsIgnoreCase(current.status())
                        ? "RECHAZADA" : "CANCELADA", PointFailure.clean(current.statusDetail()));
            }
            return result(intent, "PENDIENTE_CONFIRMACION");
        } catch (RuntimeException failure) {
            log.warn("No se pudo conciliar la operación Point {} · {}", intent.operationId(), PointFailure.describe(failure));
            settlement.markUncertain(intent.operationId(), PointFailure.describe(failure));
            return result(intent, "RESULTADO_INCIERTO", PointFailure.describe(failure));
        }
    }

    private Intent persistIntent(SessionUser actor, StartCommand command, Scope scope) {
        validate(command);
        String key = command.idempotencyKey().trim();
        String payloadHash = payloadHash(command);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key);

        List<Intent> prior = jdbc.query("""
                SELECT op.id, sale.id AS sale_id, sale.caja_sesion_id, op.importe, op.moneda,
                       op.referencia_interna, op.clave_idempotencia, terminal.terminal_id_externo,
                       terminal.orden_externa_id, sale.estado, op.estado AS operation_state, op.ambiente, op.cuenta_proveedor_ref
                  FROM dimension_tech.ventas sale
                  JOIN dimension_tech.operaciones_pago op ON op.venta_id = sale.id
                  JOIN dimension_tech.terminal_operaciones terminal
                    ON terminal.id = op.terminal_operacion_id
                 WHERE sale.idempotencia = ?
                """, (rs, n) -> new Intent(rs.getObject("id", UUID.class),
                rs.getBigDecimal("importe"), rs.getString("moneda").trim(),
                rs.getString("referencia_interna"), rs.getString("clave_idempotencia"),
                rs.getString("terminal_id_externo"), rs.getString("orden_externa_id"),
                rs.getObject("sale_id", UUID.class), rs.getObject("caja_sesion_id", UUID.class),
                rs.getString("estado"), rs.getString("operation_state"),
                new Scope(PointEnvironment.from(rs.getString("ambiente")), rs.getString("cuenta_proveedor_ref"))), key);
        if (!prior.isEmpty()) {
            Intent existing = prior.get(0);
            UUID existingBranch = jdbc.queryForObject(
                    "SELECT sucursal_id FROM dimension_tech.ventas WHERE id = ?",
                    UUID.class, existing.saleId());
            auth.requirePermission(actor, "ventas.crear", existingBranch);
            if (!scope.equals(existing.scope())) throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La venta pertenece a otra cuenta o entorno de Mercado Pago");
            String storedHash = jdbc.queryForObject(
                    "SELECT payload_hash FROM dimension_tech.ventas WHERE idempotencia = ?",
                    String.class, key);
            if (!payloadHash.equals(storedHash)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La clave de idempotencia ya fue usada con otros datos");
            }
            if ("ANULADA".equalsIgnoreCase(existing.saleState())
                    || "CANCELADA".equalsIgnoreCase(existing.operationState())
                    || "RECHAZADA".equalsIgnoreCase(existing.operationState())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La operación Point ya fue cancelada o rechazada y no puede reintentarse");
            }
            return existing;
        }

        CashScope cash = jdbc.query("""
                SELECT s.caja_id, s.estado, s.moneda, c.sucursal_id
                  FROM dimension_tech.caja_sesiones s
                  JOIN dimension_tech.cajas c ON c.id = s.caja_id
                 WHERE s.id = ? FOR UPDATE OF s
                """, (rs, n) -> new CashScope(rs.getObject("caja_id", UUID.class),
                rs.getString("estado"), rs.getString("moneda").trim(),
                rs.getObject("sucursal_id", UUID.class)), command.cashSessionId())
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Sesión de caja no encontrada"));
        auth.requirePermission(actor, "ventas.crear", cash.branchId());
        if (!"ABIERTA".equalsIgnoreCase(cash.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La sesión de caja no está abierta");
        }
        Integer warehouse = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.depositos
                 WHERE id = ? AND sucursal_id = ? AND activo = true
                """, Integer.class, command.warehouseId(), cash.branchId());
        if (warehouse == null || warehouse == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El depósito no pertenece a la sucursal o está inactivo");
        }
        UUID employeeId = jdbc.query("""
                SELECT e.id FROM dimension_tech.usuarios u
                  JOIN dimension_tech.empleados e ON e.id = u.empleado_id
                 WHERE u.id = ? AND upper(u.estado) = 'ACTIVO'
                   AND e.fecha_egreso IS NULL AND upper(e.estado_laboral) = 'ACTIVO'
                """, (rs, n) -> rs.getObject(1, UUID.class), actor.userId())
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.FORBIDDEN, "El vendedor debe ser un empleado vigente"));
        UUID customerId = ar.com.dimensiontech.gestion.sales.WalkInCustomer.resolve(command.customerId());
        Integer customer = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.clientes
                 WHERE id = ? AND upper(estado) = 'ACTIVO'
                """, Integer.class, customerId);
        if (customer == null || customer == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cliente inexistente o inactivo");
        }

        PaymentConfig payment = jdbc.query("""
                SELECT m.id, m.proveedor, m.requiere_confirmacion, m.activo, mpc.cuenta_tesoreria_id
                  FROM dimension_tech.medios_pago m
                  JOIN dimension_tech.medios_pago_cuentas mpc ON mpc.medio_pago_id = m.id
                  JOIN dimension_tech.tesoreria_cuentas tc ON tc.id = mpc.cuenta_tesoreria_id
                 WHERE m.id = ? AND m.activo = true AND mpc.sucursal_id = ?
                   AND mpc.moneda = ? AND mpc.activo = true AND tc.activa = true
                   AND tc.moneda = mpc.moneda
                   AND (tc.sucursal_id IS NULL OR tc.sucursal_id = mpc.sucursal_id)
                """, (rs, n) -> new PaymentConfig(rs.getObject("id", UUID.class),
                rs.getString("proveedor"), rs.getBoolean("requiere_confirmacion"),
                rs.getBoolean("activo"), rs.getObject("cuenta_tesoreria_id", UUID.class)),
                command.paymentMethodId(), cash.branchId(), cash.currency())
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.CONFLICT,
                                "El medio Point no tiene una cuenta de tesorería activa para esta sucursal y moneda"));
        if (!payment.requiresConfirmation() || !"MERCADO_PAGO".equalsIgnoreCase(payment.provider())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El medio seleccionado no es un medio Mercado Pago Point que requiera confirmación");
        }

        List<Terminal> terminal = jdbc.query("""
                SELECT it.id, it.terminal_id_externo, ci.cuenta_externa_ref
                  FROM dimension_tech.integraciones_terminales it
                  JOIN dimension_tech.configuracion_integraciones ci
                    ON ci.id = it.configuracion_integracion_id
                 WHERE it.sucursal_id = ? AND it.caja_id = ? AND it.activo = true
                   AND upper(ci.proveedor) = 'MERCADO_PAGO'
                   AND upper(ci.producto) = 'POINT'
                   AND lower(ci.ambiente) IN (?, ?)
                   AND upper(ci.estado) IN ('ACTIVO','ACTIVA')
                   AND ci.cuenta_externa_ref = ?
                 FOR SHARE OF it
                """, (rs, n) -> new Terminal(rs.getObject("id", UUID.class),
                rs.getString("terminal_id_externo"), rs.getString("cuenta_externa_ref")),
                cash.branchId(), cash.boxId(), scope.environment().apiName, scope.environment().databaseName, scope.account());
        if (terminal.size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Debe existir una única terminal Point activa y vinculada a esta caja en el entorno seleccionado");
        }
        if (!"ARS".equals(cash.currency())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mercado Pago Point solo admite cobros en pesos argentinos");
        }
        Terminal selectedTerminal = terminal.get(0);
        if (command.expectedTerminalId() != null && !command.expectedTerminalId().equals(selectedTerminal.terminalId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cambió la terminal Point de la caja. Actualizá la venta");
        }
        List<PricedLine> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (LineInput line : command.lines()) {
            Product product = jdbc.query("""
                    SELECT id, sku, nombre, precio_venta_actual, costo_referencia_actual,
                           moneda_precio_venta, controla_stock
                      FROM dimension_tech.productos
                     WHERE id = ? AND upper(estado) = 'ACTIVO'
                    """, (rs, n) -> new Product(rs.getObject("id", UUID.class),
                    rs.getString("sku"), rs.getString("nombre"),
                    rs.getBigDecimal("precio_venta_actual"), rs.getBigDecimal("costo_referencia_actual"),
                    rs.getString("moneda_precio_venta").trim(), rs.getBoolean("controla_stock")),
                    line.productId()).stream().findFirst().orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.BAD_REQUEST, "Producto inexistente o inactivo"));
            if (product.price() == null || product.cost() == null || product.sku() == null
                    || !cash.currency().equals(product.currency())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El producto necesita SKU, costo y precio en la moneda de la caja");
            }
            BigDecimal lineTotal = line.quantity().multiply(product.price()).setScale(2, RoundingMode.HALF_UP);
            lines.add(new PricedLine(product, line.quantity(), lineTotal));
            total = total.add(lineTotal);
        }
        if (total.signum() <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El total debe ser mayor a cero");
        validateExpectedAmount(command.expectedAmount(), total);

        UUID saleId = UUID.randomUUID();
        String saleNumber = "V-" + saleId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        String providerKey = "point-" + digest(key).substring(0, 58);
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.ventas
                    (id, numero_venta, sucursal_id, caja_id, caja_sesion_id, cliente_id,
                     vendedor_id, estado, moneda, subtotal, descuentos, impuestos, total,
                     creado_en, idempotencia, payload_hash)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDIENTE_PAGO', ?, ?, 0, 0, ?, ?, ?, ?)
                """, saleId, saleNumber, cash.branchId(), cash.boxId(), command.cashSessionId(),
                customerId, employeeId, cash.currency(), total, total,
                Timestamp.from(now), key, payloadHash);

        UUID documentId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.documentos_cuenta_corriente
                    (id, tipo, cliente_id, venta_id, numero_documento, creado_por,
                     fecha_emision, importe_original, moneda, estado, creado_en)
                VALUES (?, 'deuda_cliente', ?, ?, ?, ?, ?, ?, ?, 'pendiente', ?)
                """, documentId, customerId, saleId, saleNumber, actor.userId(),
                LocalDate.now(), total, cash.currency(), Timestamp.from(now));

        int lineNumber = 0;
        for (PricedLine line : lines) {
            UUID detailId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.ventas_detalles
                        (id, venta_id, producto_id, deposito_id, descripcion_snapshot, sku_snapshot,
                         cantidad, costo_unitario_snapshot, precio_unitario, descuento_unitario,
                         impuesto_unitario, subtotal)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?)
                    """, detailId, saleId, line.product().id(), command.warehouseId(),
                    line.product().name(), line.product().sku(), line.quantity(),
                    line.product().cost(), line.product().price(), line.subtotal());
            if (line.product().controlsStock()) {
                reserveStock(actor.userId(), saleId, detailId, command.warehouseId(), line);
            }
            lineNumber++;
        }

        UUID terminalOperationId = UUID.randomUUID();
        UUID operationId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.terminal_operaciones
                    (id, integracion_terminal_id, proveedor, ambiente, terminal_id_externo,
                     referencia_externa, clave_idempotencia, importe, moneda, estado,
                     solicitado_en, actualizado_en, request_saneado, venta_id, caja_sesion_id)
                VALUES (?, ?, 'MERCADO_PAGO', ?, ?, ?, ?, ?, ?, 'PENDIENTE_CONFIRMACION',
                        ?, ?, jsonb_build_object('amount', ?, 'currency', ?, 'externalReference', ?, 'terminalId', ?), ?, ?)
                """, terminalOperationId, selectedTerminal.id(), scope.environment().databaseName, selectedTerminal.terminalId(),
                saleNumber, providerKey, total, cash.currency(), Timestamp.from(now), Timestamp.from(now),
                total.toPlainString(), cash.currency(), saleNumber, selectedTerminal.terminalId(),
                saleId, command.cashSessionId());
        jdbc.update("""
                INSERT INTO dimension_tech.operaciones_pago
                    (id, tipo_operacion, estado, medio_pago_id, cuenta_tesoreria_id,
                     terminal_operacion_id, proveedor, ambiente, cuenta_proveedor_ref,
                     referencia_interna, clave_idempotencia, importe, moneda, iniciado_en,
                     creado_por, creado_en, actualizado_en, venta_id, caja_sesion_id)
                VALUES (?, 'COBRO_VENTA', 'PENDIENTE_CONFIRMACION', ?, ?, ?, 'MERCADO_PAGO',
                        ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, operationId, payment.id(), payment.treasuryAccountId(), terminalOperationId,
                scope.environment().databaseName, selectedTerminal.accountReference(), saleNumber, providerKey, total, cash.currency(),
                Timestamp.from(now), actor.userId(), Timestamp.from(now), Timestamp.from(now),
                saleId, command.cashSessionId());
        audit(actor.userId(), "VENTA_POINT_PENDIENTE", saleId);
        return new Intent(operationId, total, cash.currency(), saleNumber, providerKey,
                selectedTerminal.terminalId(), null, saleId, command.cashSessionId(), "PENDIENTE_PAGO", "PENDIENTE_CONFIRMACION", scope);
    }

    private void reserveStock(UUID actorId, UUID saleId, UUID detailId, UUID warehouseId, PricedLine line) {
        List<Stock> stocks = jdbc.query("""
                SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                       cantidad_disponible, version
                  FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ? FOR UPDATE
                """, (rs, n) -> new Stock(rs.getBigDecimal("cantidad_fisica"),
                rs.getBigDecimal("cantidad_reservada"), rs.getBigDecimal("cantidad_bloqueada"),
                rs.getBigDecimal("cantidad_disponible"), rs.getLong("version")),
                line.product().id(), warehouseId);
        if (stocks.isEmpty() || stocks.get(0).available().compareTo(line.quantity()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock disponible insuficiente");
        }
        Stock stock = stocks.get(0);
        BigDecimal reserved = stock.reserved().add(line.quantity());
        BigDecimal available = stock.physical().subtract(reserved).subtract(stock.blocked());
        int updated = jdbc.update("""
                UPDATE dimension_tech.inventario_existencias
                   SET cantidad_reservada = ?, cantidad_disponible = ?,
                       actualizado_en = now(), version = version + 1
                 WHERE producto_id = ? AND deposito_id = ? AND version = ?
                """, reserved, available, line.product().id(), warehouseId, stock.version());
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "El stock cambió; reintentá la operación");
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_reservas
                    (id, producto_id, deposito_id, cantidad, venta_id, venta_detalle_id, estado,
                     reservada_por, reservada_en, idempotencia)
                VALUES (?, ?, ?, ?, ?, ?, 'activa', ?, now(), ?)
                """, UUID.randomUUID(), line.product().id(), warehouseId, line.quantity(),
                saleId, detailId, actorId, "point-res-" + saleId + "-" + detailId);
    }


    private void lockConfiguration() {
        if (installation != null) jdbc.execute("SELECT pg_advisory_xact_lock_shared(104, 1)");
    }

    public record CheckoutTerminal(UUID boxId, String terminalId, UUID paymentMethodId) {}

    /** Cash catalog for the active account only. A missing route must not silently select manual payment. */
    public List<CheckoutTerminal> checkoutTerminals(SessionUser actor, UUID branchId) {
        auth.requirePermission(actor, "ventas.crear", branchId);
        Scope scope = Scope.active(settings());
        if (scope == null) return List.of();
        return jdbc.query("""
                SELECT it.caja_id, it.terminal_id_externo, route.id
                  FROM dimension_tech.integraciones_terminales it
                  JOIN dimension_tech.configuracion_integraciones ci ON ci.id = it.configuracion_integracion_id
                  LEFT JOIN LATERAL (
                      SELECT m.id FROM dimension_tech.medios_pago m
                        JOIN dimension_tech.medios_pago_cuentas mc ON mc.medio_pago_id = m.id
                        JOIN dimension_tech.tesoreria_cuentas tc ON tc.id = mc.cuenta_tesoreria_id
                       WHERE upper(m.proveedor) = 'MERCADO_PAGO' AND m.requiere_confirmacion AND m.activo
                         AND mc.activo AND mc.sucursal_id = it.sucursal_id AND mc.moneda = 'ARS'
                         AND tc.activa AND tc.moneda = mc.moneda
                         AND (tc.sucursal_id IS NULL OR tc.sucursal_id = mc.sucursal_id)
                       ORDER BY (m.codigo = 'MERCADO_PAGO_POINT') DESC, m.codigo LIMIT 1
                  ) route ON true
                 WHERE it.sucursal_id = ? AND it.activo AND upper(ci.proveedor) = 'MERCADO_PAGO'
                   AND upper(ci.producto) = 'POINT' AND upper(ci.estado) IN ('ACTIVO','ACTIVA')
                   AND lower(ci.ambiente) IN (?, ?) AND ci.cuenta_externa_ref = ?
                """, (rs, n) -> new CheckoutTerminal(rs.getObject(1, UUID.class), rs.getString(2),
                        rs.getObject(3, UUID.class)), branchId, scope.environment().apiName,
                scope.environment().databaseName, scope.account());
    }

    private Scope requireScope() {
        var scope = Scope.active(settings());
        if (scope == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Activá Mercado Pago Point en Configuración antes de cobrar");
        return scope;
    }

    static void validateExpectedAmount(BigDecimal expectedAmount, BigDecimal actualAmount) {
        if (expectedAmount == null || actualAmount == null || expectedAmount.signum() <= 0
                || expectedAmount.scale() > 2 || actualAmount.compareTo(expectedAmount) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El precio del producto cambió. Actualizá la venta y confirmá nuevamente el importe antes de cobrar con Point");
        }
    }

    private void validate(StartCommand command) {
        if (command == null || command.cashSessionId() == null || command.warehouseId() == null
                || command.paymentMethodId() == null
                || command.expectedAmount() == null || command.expectedAmount().signum() <= 0
                || command.expectedAmount().scale() > 2
                || command.lines() == null || command.lines().isEmpty()
                || command.idempotencyKey() == null || command.idempotencyKey().isBlank()
                || command.idempotencyKey().trim().length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Faltan datos obligatorios para iniciar el cobro Point");
        }
        for (LineInput line : command.lines()) {
            if (line == null || line.productId() == null || line.quantity() == null
                    || line.quantity().signum() <= 0 || line.quantity().scale() > 4) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada renglón requiere producto y cantidad válida");
            }
        }
    }

    private String payloadHash(StartCommand command) {
        StringBuilder raw = new StringBuilder().append(command.cashSessionId()).append('|')
                .append(command.warehouseId()).append('|').append(command.customerId()).append('|')
                .append(command.paymentMethodId()).append('|')
                .append(command.expectedAmount().setScale(2, RoundingMode.UNNECESSARY).toPlainString());
        command.lines().forEach(line -> raw.append('|').append(line.productId()).append(':')
                .append(line.quantity().stripTrailingZeros().toPlainString()));
        return digest(raw.toString());
    }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo generar la huella de idempotencia", ex);
        }
    }

    private void audit(UUID actor, String action, UUID saleId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'VENTAS', 'ventas', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, saleId);
    }

    private StartResult result(Intent intent, String state) {
        return result(intent, state, null);
    }

    private StartResult result(Intent intent, String state, String diagnostic) {
        return new StartResult(intent.saleId(), intent.operationId(), intent.externalReference(),
                intent.providerOrderId(), intent.amount(), intent.currency(), state, diagnostic);
    }

    private record CashScope(UUID boxId, String state, String currency, UUID branchId) {}
    private record PaymentConfig(UUID id, String provider, boolean requiresConfirmation,
                                 boolean active, UUID treasuryAccountId) {}
    private record Terminal(UUID id, String terminalId, String accountReference) {}
    private record Product(UUID id, String sku, String name, BigDecimal price, BigDecimal cost,
                           String currency, boolean controlsStock) {}
    private record PricedLine(Product product, BigDecimal quantity, BigDecimal subtotal) {}
    private record Stock(BigDecimal physical, BigDecimal reserved, BigDecimal blocked,
                         BigDecimal available, long version) {}
    private record Intent(UUID operationId, BigDecimal amount, String currency, String externalReference,
                          String providerIdempotencyKey, String terminalId, String providerOrderId,
                          UUID saleId, UUID cashSessionId, String saleState, String operationState, Scope scope) {
        Intent withOrder(String id) { return new Intent(operationId, amount, currency, externalReference,
                providerIdempotencyKey, terminalId, id, saleId, cashSessionId, saleState, operationState, scope); }
    }
    private record CancelIntent(UUID operationId, String operationState, String provider,
            String environment, String accountReference, String providerOrderId,
            UUID terminalOperationId, String cancelIdempotencyKey, String cancelPayloadHash,
            UUID saleId, UUID branchId, String providerCancelKey) {
        CancelIntent(UUID operationId, String operationState, String provider, String environment,
                String accountReference, String providerOrderId, UUID terminalOperationId,
                String cancelIdempotencyKey, String cancelPayloadHash, UUID saleId, UUID branchId) {
            this(operationId, operationState, provider, environment, accountReference, providerOrderId,
                    terminalOperationId, cancelIdempotencyKey, cancelPayloadHash, saleId, branchId,
                    cancelIdempotencyKey);
        }
        Scope scope() { return new Scope(PointEnvironment.from(environment), accountReference); }

        CancelIntent withProviderCancelKey(String key) {
            return new CancelIntent(operationId, operationState, provider, environment, accountReference,
                    providerOrderId, terminalOperationId, cancelIdempotencyKey, cancelPayloadHash,
                    saleId, branchId, key);
        }
    }
    public record PaymentStatus(UUID operationId, UUID saleId, String saleState, String state,
            String providerOrderId, BigDecimal amount, String currency, Instant updatedAt, UUID branchId, String saleNumber, String diagnostic) {}
    public record CancelCommand(String idempotencyKey, String reason) {}
    public record CancelResult(UUID operationId, String providerOrderId, String state) {}
    public record LineInput(UUID productId, BigDecimal quantity) {}
    public record StartCommand(UUID cashSessionId, UUID warehouseId, UUID customerId,
                               UUID paymentMethodId, BigDecimal expectedAmount,
                               String idempotencyKey, List<LineInput> lines, String expectedTerminalId) {
        public StartCommand(UUID cashSessionId, UUID warehouseId, UUID customerId, UUID paymentMethodId,
                BigDecimal expectedAmount, String idempotencyKey, List<LineInput> lines) {
            this(cashSessionId, warehouseId, customerId, paymentMethodId, expectedAmount, idempotencyKey, lines, null);
        }
    }
    public record StartResult(UUID saleId, UUID operationId, String externalReference,
                              String providerOrderId, BigDecimal amount, String currency, String state, String diagnostic) {}
}