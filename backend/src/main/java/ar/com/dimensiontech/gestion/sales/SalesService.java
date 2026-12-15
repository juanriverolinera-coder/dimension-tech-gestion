package ar.com.dimensiontech.gestion.sales;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.cash.PaymentMethodPolicy;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SalesService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public SalesService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional
    public Sale createCashSale(SessionUser actor, CreateSale command) {
        return createCashSale(actor, command, false);
    }

    @Transactional
    Sale createReplacementSale(SessionUser actor, CreateSale command) {
        return createCashSale(actor, command, true);
    }

    private Sale createCashSale(SessionUser actor, CreateSale command, boolean replacement) {
        if (command == null || command.cashSessionId() == null || command.warehouseId() == null
                || command.lines() == null || command.lines().isEmpty()
                || ((command.payments() == null || command.payments().isEmpty()) && command.paymentMethodId() == null
                    && (command.creditDocumentId() == null || command.creditAmount() == null
                        || command.creditAmount().signum() <= 0))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sesión de caja, depósito, pagos y renglones son obligatorios");
        }
        for (SaleLineInput line : command.lines()) {
            if (line == null || line.productId() == null || line.quantity() == null
                    || line.quantity().signum() <= 0 || line.quantity().scale() > 4) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada renglón requiere producto y cantidad positiva");
            }
        }
        if (command.payments() != null) {
            for (PaymentAllocationInput allocation : command.payments()) {
                if (allocation == null || allocation.paymentMethodId() == null || allocation.amount() == null
                        || allocation.amount().signum() <= 0 || allocation.amount().scale() > 2) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Distribución de pagos inválida");
                }
            }
        }
        String key = normalizeKey(command.idempotencyKey());
        String payload = payloadHash(command);
        lockIdempotencyKey(key);

        CashScope cash = loadCashSessionForUpdate(command.cashSessionId());
        auth.requirePermission(actor, "ventas.crear", cash.branchId());
        if (!"ABIERTA".equals(cash.state())) throw new ResponseStatusException(HttpStatus.CONFLICT, "La sesión de caja no está abierta");
        ensureWarehouseBranch(command.warehouseId(), cash.branchId());

        // Los pagos se validan y contabilizan juntos, dentro de la misma transacción de la venta.

        List<SaleHeader> existing = jdbc.query("""
                SELECT id, numero_venta, payload_hash, estado, total, moneda
                  FROM dimension_tech.ventas WHERE idempotencia = ?
                """, (rs, row) -> new SaleHeader(rs.getObject("id", UUID.class),
                rs.getString("numero_venta"), rs.getString("payload_hash"),
                rs.getString("estado"), rs.getBigDecimal("total"), rs.getString("moneda").trim()), key);
        if (!existing.isEmpty()) {
            SaleHeader prior = existing.get(0);
            if (!payload.equals(prior.payloadHash())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave de idempotencia ya fue usada con otros datos");
            }
            return getInternal(prior.id());
        }

        UUID employeeId = loadActiveEmployee(actor.userId());
        UUID customerId = WalkInCustomer.resolve(command.customerId());
        if (!replacement && WalkInCustomer.ID.equals(customerId) && command.creditDocumentId() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleccioná un cliente para aplicar su saldo a favor");
        }
        Integer customer = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.clientes WHERE id = ? AND upper(estado) = 'ACTIVO'
                """, Integer.class, customerId);
        if (customer == null || customer == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cliente inexistente o inactivo");
        }

        List<PricedSaleLine> lines = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO.setScale(2);
        for (SaleLineInput input : command.lines()) {
            if (input == null || input.productId() == null || input.quantity() == null
                    || input.quantity().signum() <= 0 || input.quantity().scale() > 4) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada renglón requiere producto y cantidad positiva");
            }
            Product product = loadProduct(input.productId());
            if (product.price() == null || product.cost() == null || blank(product.sku())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "El producto necesita SKU, costo y precio de venta cargados");
            }
            if (!cash.currency().equals(product.currency())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La moneda del producto no coincide con la moneda de la caja");
            }
            BigDecimal lineTotal = input.quantity().multiply(product.price()).setScale(2, RoundingMode.HALF_UP);
            lines.add(new PricedSaleLine(product, input.quantity(), lineTotal));
            subtotal = subtotal.add(lineTotal);
        }
        BigDecimal discounts = BigDecimal.ZERO.setScale(2);
        BigDecimal taxes = BigDecimal.ZERO.setScale(2);
        BigDecimal total = subtotal.subtract(discounts).add(taxes).setScale(2, RoundingMode.HALF_UP);
        if (total.signum() <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El total de venta debe ser mayor a cero");
        BigDecimal creditApplied = command.creditAmount() == null
                ? BigDecimal.ZERO.setScale(2) : command.creditAmount().setScale(2, RoundingMode.HALF_UP);
        if (creditApplied.signum() < 0 || creditApplied.compareTo(total) > 0
                || (command.creditAmount() != null && command.creditAmount().scale() > 2)
                || (creditApplied.signum() > 0 && command.creditDocumentId() == null)
                || (creditApplied.signum() == 0 && command.creditDocumentId() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Aplicación de saldo a favor inválida");
        }
        CreditDocument credit = creditApplied.signum() > 0
                ? loadCreditDocumentForUpdate(command.creditDocumentId(), customerId, cash.currency())
                : null;
        BigDecimal creditAvailable = credit == null ? BigDecimal.ZERO
                : credit.amount().subtract(credit.applied());
        if (creditApplied.compareTo(creditAvailable) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El saldo a favor disponible es insuficiente");
        }
        BigDecimal amountDue = total.subtract(creditApplied).setScale(2, RoundingMode.HALF_UP);

        UUID saleId = UUID.randomUUID();
        String number = "V-" + saleId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.ventas
                    (id, numero_venta, sucursal_id, caja_id, caja_sesion_id, cliente_id,
                     vendedor_id, estado, moneda, subtotal, descuentos, impuestos, total,
                     confirmado_en, confirmado_por, creado_en, idempotencia, payload_hash)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'CONFIRMADA', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, saleId, number, cash.branchId(), cash.boxId(), command.cashSessionId(),
                customerId, employeeId, cash.currency(), subtotal, discounts, taxes, total,
                Timestamp.from(now), actor.userId(), Timestamp.from(now), key, payload);

        List<UUID> detailIds = new ArrayList<>();
        for (PricedSaleLine line : lines) {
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
            detailIds.add(detailId);
            if (line.product().controlsStock()) {
                deductStock(actor, command.warehouseId(), saleId, detailId, line);
            }
        }

        UUID documentId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.documentos_cuenta_corriente
                    (id, tipo, cliente_id, venta_id, numero_documento, creado_por,
                     fecha_emision, importe_original, moneda, estado, creado_en)
                VALUES (?, 'deuda_cliente', ?, ?, ?, ?, ?, ?, ?, 'pagado', ?)
                """, documentId, customerId, saleId, number, actor.userId(),
                LocalDate.now(), total, cash.currency(), Timestamp.from(now));
        if (creditApplied.signum() > 0) {
            String compensationKey = "sale-credit-" + keyDigest(key);
            jdbc.update("""
                    INSERT INTO dimension_tech.documentos_compensaciones
                        (id, documento_credito_id, documento_deuda_id, importe, moneda,
                         referencia_tipo, referencia_id, idempotencia, aplicado_por, aplicado_en)
                    VALUES (?, ?, ?, ?, ?, 'VENTA', ?, ?, ?, ?)
                    """, UUID.randomUUID(), credit.id(), documentId, creditApplied, cash.currency(),
                    saleId, compensationKey, actor.userId(), Timestamp.from(now));
            if (creditAvailable.compareTo(creditApplied) == 0) {
                jdbc.update("UPDATE dimension_tech.documentos_cuenta_corriente SET estado = 'consumido' WHERE id = ?",
                        credit.id());
            }
        }

        List<PaymentAllocationInput> requestedPayments;
        if (command.payments() != null && !command.payments().isEmpty()) {
            requestedPayments = command.payments();
        } else if (command.paymentMethodId() != null && amountDue.signum() > 0) {
            requestedPayments = List.of(new PaymentAllocationInput(command.paymentMethodId(), amountDue));
        } else {
            requestedPayments = List.of();
        }
        BigDecimal paymentTotal = BigDecimal.ZERO.setScale(2);
        java.util.Set<UUID> paymentMethods = new java.util.HashSet<>();
        List<ResolvedPayment> resolvedPayments = new ArrayList<>();
        for (PaymentAllocationInput allocation : requestedPayments) {
            if (allocation == null || allocation.paymentMethodId() == null || allocation.amount() == null
                    || allocation.amount().signum() <= 0 || allocation.amount().scale() > 2
                    || !paymentMethods.add(allocation.paymentMethodId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada medio de pago debe ser único y tener un importe positivo válido");
            }
            PaymentMethod method = loadPaymentMethod(allocation.paymentMethodId());
            boolean qr = "MERCADO_PAGO_QR".equals(method.code()) && "MERCADO_PAGO".equals(method.provider())
                    && !method.affectsPhysicalCash();
            if (allocation.qr() != null && (!qr || allocation.transfer() != null)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La acreditación QR solo corresponde a Mercado Pago / QR");
            }
            if (qr && (allocation.qr() == null || !allocation.qr().verified())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Verificá el ingreso del pago QR en Mercado Pago");
            }
            if (!qr && PaymentMethodPolicy.requiresExternalConfirmation(
                    method.provider(), method.code(), method.requiresConfirmation())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Este medio requiere confirmación del proveedor; no se registra como cobrado hasta integrar su confirmación");
            }
            UUID accountId = method.affectsPhysicalCash()
                    ? loadCashAccount(cash.boxId(), cash.currency())
                    : loadConfiguredPaymentAccount(method, cash.branchId(), cash.currency());
            String reference = null;
            if (qr) {
                if (!accountId.equals(allocation.qr().accountId())) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Cambió la cuenta de Mercado Pago. Actualizá la venta y verificá la acreditación");
                }
                reference = checkedReference(allocation.qr().reference());
            } else if ("TRANSFERENCIA".equalsIgnoreCase(method.code())) {
                var transfer = allocation.transfer();
                if (transfer == null || !transfer.verified()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Verificá el ingreso del dinero en la cuenta bancaria antes de confirmar la venta");
                }
                if (!accountId.equals(transfer.accountId()) || method.affectsPhysicalCash()) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "La cuenta de transferencia cambió. Actualizá la venta y verificá la acreditación");
                }
                reference = checkedReference(transfer.reference());
            } else if (allocation.transfer() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La verificación bancaria solo corresponde a transferencias");
            }
            resolvedPayments.add(new ResolvedPayment(method, accountId,
                    allocation.amount().setScale(2, RoundingMode.HALF_UP), reference));
            paymentTotal = paymentTotal.add(allocation.amount());
        }
        if (paymentTotal.compareTo(amountDue) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La suma de los medios de pago debe coincidir con el saldo pendiente después del saldo a favor");
        }
        int paymentIndex = 0;
        for (ResolvedPayment allocation : resolvedPayments) {
            UUID paymentId = UUID.randomUUID();
            UUID treasuryMovementId = UUID.randomUUID();
            String paymentKey = "sale-payment-" + keyDigest(key) + "-" + paymentIndex++;
            String paymentReference = number + "-P" + paymentIndex;
            jdbc.update("""
                    INSERT INTO dimension_tech.operaciones_pago
                        (id, tipo_operacion, estado, medio_pago_id, cuenta_tesoreria_id,
                         proveedor, ambiente, referencia_interna, clave_idempotencia,
                         importe, moneda, iniciado_en, confirmado_en, creado_por, creado_en, actualizado_en)
                    VALUES (?, 'COBRO_VENTA', 'CONFIRMADA', ?, ?, 'INTERNO', 'produccion',
                            ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, paymentId, allocation.method().id(), allocation.accountId(), paymentReference, paymentKey,
                    allocation.amount(), cash.currency(), Timestamp.from(now), Timestamp.from(now),
                    actor.userId(), Timestamp.from(now), Timestamp.from(now));
            jdbc.update("""
                    INSERT INTO dimension_tech.pagos_aplicaciones
                        (id, operacion_pago_id, documento_cuenta_corriente_id,
                         importe_aplicado_pago, moneda_pago, importe_aplicado_documento,
                         moneda_documento, aplicado_en, aplicado_por)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), paymentId, documentId, allocation.amount(), cash.currency(),
                    allocation.amount(), cash.currency(), Timestamp.from(now), actor.userId());
            jdbc.update("""
                    INSERT INTO dimension_tech.tesoreria_movimientos
                        (id, cuenta_tesoreria_id, operacion_pago_id, tipo_movimiento, sentido,
                         importe, moneda, fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                    VALUES (?, ?, ?, 'COBRO_VENTA', 'ingreso', ?, ?, ?, ?, ?, ?, ?)
                    """, treasuryMovementId, allocation.accountId(), paymentId, allocation.amount(), cash.currency(),
                    Timestamp.from(now), allocation.reference() == null ? number : allocation.reference(),
                    actor.userId(), Timestamp.from(now), paymentKey);
            jdbc.update("""
                    INSERT INTO dimension_tech.caja_movimientos
                        (id, caja_id, caja_sesion_id, tesoreria_movimiento_id, tipo_movimiento, creado_en, medio_pago_id)
                    VALUES (?, ?, ?, ?, 'VENTA_PAGO', ?, ?)
                    """, UUID.randomUUID(), cash.boxId(), command.cashSessionId(), treasuryMovementId,
                    Timestamp.from(now), allocation.method().id());
        }
        audit(actor.userId(), "VENTA_CONFIRMADA", saleId);
        return getInternal(saleId);
    }

    @Transactional(readOnly = true)
    public List<CustomerCredit> availableCustomerCredits(SessionUser actor, UUID customerId,
                                                           UUID cashSessionId) {
        if (customerId == null || cashSessionId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Cliente y sesión de caja son obligatorios para consultar saldos a favor");
        }
        CashScope cash = loadCashSessionScope(cashSessionId);
        auth.requirePermission(actor, "ventas.crear", cash.branchId());
        if (WalkInCustomer.ID.equals(customerId)) return List.of();
        if (!"ABIERTA".equalsIgnoreCase(cash.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La consulta de saldo a favor requiere una sesión de caja abierta");
        }
        Integer customer = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.clientes
                 WHERE id = ? AND upper(estado) = 'ACTIVO'
                """, Integer.class, customerId);
        if (customer == null || customer == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente inexistente o inactivo");
        }
        return jdbc.query("""
                SELECT d.id, d.numero_documento, d.fecha_emision, d.importe_original, d.moneda,
                       COALESCE(ap.aplicado, 0) AS aplicado,
                       COALESCE(rv.reversado, 0) AS reversado
                  FROM dimension_tech.documentos_cuenta_corriente d
                  LEFT JOIN LATERAL (
                      SELECT SUM(c.importe) AS aplicado
                        FROM dimension_tech.documentos_compensaciones c
                       WHERE c.documento_credito_id = d.id
                  ) ap ON true
                  LEFT JOIN LATERAL (
                      SELECT SUM(r.importe) AS reversado
                        FROM dimension_tech.documentos_compensaciones_reversas r
                        JOIN dimension_tech.documentos_compensaciones c ON c.id = r.compensacion_id
                       WHERE c.documento_credito_id = d.id
                  ) rv ON true
                 WHERE d.tipo = 'credito_cliente'
                   AND d.cliente_id = ?
                   AND upper(d.moneda) = upper(?)
                   AND lower(d.estado) = 'vigente'
                   AND d.importe_original - COALESCE(ap.aplicado, 0)
                       + COALESCE(rv.reversado, 0) > 0
                 ORDER BY d.fecha_emision, d.creado_en, d.id
                """, (rs, row) -> {
                    BigDecimal original = rs.getBigDecimal("importe_original");
                    BigDecimal applied = rs.getBigDecimal("aplicado");
                    BigDecimal reversed = rs.getBigDecimal("reversado");
                    BigDecimal available = calculateAvailableCredit(original, applied, reversed);
                    return new CustomerCredit(rs.getObject("id", UUID.class),
                            rs.getString("numero_documento"), rs.getObject("fecha_emision", LocalDate.class),
                            original, applied.subtract(reversed).setScale(2, RoundingMode.HALF_UP),
                            available, rs.getString("moneda").trim());
                }, customerId, cash.currency());
    }

    @Transactional(readOnly = true)
    public Sale get(SessionUser actor, UUID saleId) {
        SaleScope scope = loadSale(saleId);
        auth.requirePermission(actor, "ventas.ver", scope.branchId());
        return getInternal(saleId);
    }

    private void deductStock(SessionUser actor, UUID warehouseId, UUID saleId,
                             UUID detailId, PricedSaleLine line) {
        lockInventoryPosition(line.product().id(), warehouseId);
        List<Stock> rows = jdbc.query("""
                SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                       cantidad_disponible, version
                  FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ? FOR UPDATE
                """, (rs, row) -> new Stock(rs.getBigDecimal("cantidad_fisica"),
                rs.getBigDecimal("cantidad_reservada"), rs.getBigDecimal("cantidad_bloqueada"),
                rs.getBigDecimal("cantidad_disponible"), rs.getLong("version")),
                line.product().id(), warehouseId);
        if (rows.isEmpty() || rows.get(0).available().compareTo(line.quantity()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock disponible insuficiente para completar la venta");
        }
        Stock stock = rows.get(0);
        BigDecimal physical = stock.physical().subtract(line.quantity());
        BigDecimal available = stock.available().subtract(line.quantity());
        jdbc.update("""
                UPDATE dimension_tech.inventario_salon_saldos
                   SET cantidad = greatest(0, cantidad - ?)
                 WHERE producto_id = ? AND deposito_id = ? AND cantidad > 0
                """, line.quantity(), line.product().id(), warehouseId);
        int updated = jdbc.update("""
                UPDATE dimension_tech.inventario_existencias
                   SET cantidad_fisica = ?, cantidad_disponible = ?, actualizado_en = now(), version = version + 1
                 WHERE producto_id = ? AND deposito_id = ? AND version = ?
                """, physical, available, line.product().id(), warehouseId, stock.version());
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "El stock cambió; volvé a intentar la venta");
        UUID locationId = findActiveStorageLocation(line.product().id(), warehouseId);
        if (locationId != null) updateLocationBalance(locationId, line.quantity());
        UUID movementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_movimientos
                    (id, producto_id, deposito_id, ubicacion_id, tipo_movimiento, cantidad, sentido,
                     costo_unitario_snapshot, moneda_costo, venta_detalle_id, referencia,
                     confirmado_por, confirmado_en, idempotencia)
                VALUES (?, ?, ?, ?, 'venta', ?, 'salida', ?, ?, ?, ?, ?, now(), ?)
                """, movementId, line.product().id(), warehouseId, locationId, line.quantity(),
                line.product().cost(), line.product().currency(), detailId, saleId.toString(),
                actor.userId(), "sale-stock-" + detailId);
        jdbc.update("UPDATE dimension_tech.ventas_detalles SET movimiento_stock_id = ? WHERE id = ?",
                movementId, detailId);
    }

    private Product loadProduct(UUID productId) {
        List<Product> rows = jdbc.query("""
                SELECT id, sku, nombre, precio_venta_actual, costo_referencia_actual,
                       moneda_precio_venta, controla_stock
                  FROM dimension_tech.productos
                 WHERE id = ? AND upper(estado) = 'ACTIVO'
                """, (rs, row) -> new Product(rs.getObject("id", UUID.class), rs.getString("sku"),
                rs.getString("nombre"), rs.getBigDecimal("precio_venta_actual"),
                rs.getBigDecimal("costo_referencia_actual"),
                rs.getString("moneda_precio_venta") == null ? null : rs.getString("moneda_precio_venta").trim(),
                rs.getBoolean("controla_stock")), productId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Producto inexistente o inactivo");
        return rows.get(0);
    }

    private CashScope loadCashSessionScope(UUID sessionId) {
        List<CashScope> rows = jdbc.query("""
                SELECT s.caja_id, s.estado, s.moneda, c.sucursal_id
                  FROM dimension_tech.caja_sesiones s
                  JOIN dimension_tech.cajas c ON c.id = s.caja_id
                 WHERE s.id = ?
                """, (rs, row) -> new CashScope(rs.getObject("caja_id", UUID.class),
                rs.getString("estado"), rs.getString("moneda").trim(),
                rs.getObject("sucursal_id", UUID.class)), sessionId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Sesión de caja no encontrada");
        return rows.get(0);
    }

    private CashScope loadCashSessionForUpdate(UUID sessionId) {
        List<CashScope> rows = jdbc.query("""
                SELECT s.caja_id, s.estado, s.moneda, c.sucursal_id
                  FROM dimension_tech.caja_sesiones s
                  JOIN dimension_tech.cajas c ON c.id = s.caja_id
                 WHERE s.id = ? FOR UPDATE OF s
                """, (rs, row) -> new CashScope(rs.getObject("caja_id", UUID.class),
                rs.getString("estado"), rs.getString("moneda").trim(),
                rs.getObject("sucursal_id", UUID.class)), sessionId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sesión de caja no encontrada");
        return rows.get(0);
    }

    private PaymentMethod loadPaymentMethod(UUID id) {
        List<PaymentMethod> rows = jdbc.query("""
                SELECT id, codigo, proveedor, requiere_confirmacion, afecta_caja_fisica
                  FROM dimension_tech.medios_pago WHERE id = ? AND activo = true
                """, (rs, row) -> new PaymentMethod(rs.getObject("id", UUID.class), rs.getString("codigo"),
                rs.getString("proveedor"), rs.getBoolean("requiere_confirmacion"),
                rs.getBoolean("afecta_caja_fisica")), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Medio de pago inexistente o inactivo");
        return rows.get(0);
    }

    private UUID loadActiveEmployee(UUID userId) {
        List<UUID> rows = jdbc.query("""
                SELECT e.id FROM dimension_tech.usuarios u
                  JOIN dimension_tech.empleados e ON e.id = u.empleado_id
                 WHERE u.id = ? AND upper(u.estado) = 'ACTIVO'
                   AND e.fecha_egreso IS NULL AND upper(e.estado_laboral) = 'ACTIVO'
                """, (rs, row) -> rs.getObject(1, UUID.class), userId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El vendedor debe ser un empleado vigente");
        return rows.get(0);
    }

    private void lockInventoryPosition(UUID productId, UUID warehouseId) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; },
                "inventory-position:" + warehouseId + ":" + productId);
    }

    private UUID findActiveStorageLocation(UUID productId, UUID warehouseId) {
        return jdbc.query("""
                SELECT id FROM dimension_tech.inventario_ubicaciones
                 WHERE producto_id = ? AND deposito_id = ? AND estado = 'ACTIVA'
                   AND zona = 'ALMACENAMIENTO'
                """, (rs, row) -> rs.getObject(1, UUID.class), productId, warehouseId)
                .stream().findFirst().orElse(null);
    }

    private void updateLocationBalance(UUID locationId, BigDecimal quantity) {
        List<Stock> rows = jdbc.query("""
                SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                       cantidad_disponible, version
                  FROM dimension_tech.inventario_ubicacion_existencias
                 WHERE ubicacion_id = ? FOR UPDATE
                """, (rs, row) -> new Stock(rs.getBigDecimal("cantidad_fisica"),
                rs.getBigDecimal("cantidad_reservada"), rs.getBigDecimal("cantidad_bloqueada"),
                rs.getBigDecimal("cantidad_disponible"), rs.getLong("version")), locationId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El compartimiento de almacenamiento no tiene saldo inicial");
        Stock stock = rows.get(0);
        if (stock.physical().compareTo(quantity) < 0 || stock.available().compareTo(quantity) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El saldo del compartimiento no alcanza para completar la venta");
        }
        int updated = jdbc.update("""
                UPDATE dimension_tech.inventario_ubicacion_existencias
                   SET cantidad_fisica = cantidad_fisica - ?,
                       cantidad_disponible = cantidad_disponible - ?,
                       actualizado_en = now(), version = version + 1
                 WHERE ubicacion_id = ? AND version = ?
                """, quantity, quantity, locationId, stock.version());
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El saldo del compartimiento cambió durante la venta");
    }

    private void ensureWarehouseBranch(UUID warehouseId, UUID branchId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.depositos
                 WHERE id = ? AND sucursal_id = ? AND activo = true
                """, Integer.class, warehouseId, branchId);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El depósito no pertenece a la sucursal o está inactivo");
    }

    private CreditDocument loadCreditDocumentForUpdate(UUID documentId, UUID customerId, String currency) {
        List<CreditDocument> rows = jdbc.query("""
                SELECT id, cliente_id, importe_original, moneda, estado
                  FROM dimension_tech.documentos_cuenta_corriente
                 WHERE id = ? AND tipo = 'credito_cliente'
                 FOR UPDATE
                """, (rs, row) -> new CreditDocument(rs.getObject("id", UUID.class),
                rs.getObject("cliente_id", UUID.class), rs.getBigDecimal("importe_original"),
                rs.getString("moneda").trim(), rs.getString("estado")), documentId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Saldo a favor inexistente");
        CreditDocument credit = rows.get(0);
        if (customerId == null || !customerId.equals(credit.customerId())
                || !currency.equalsIgnoreCase(credit.currency())
                || !"vigente".equalsIgnoreCase(credit.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El saldo a favor no corresponde al cliente, moneda o estado de la operación");
        }
        CreditUsage usage = jdbc.queryForObject("""
                SELECT
                    COALESCE((SELECT SUM(importe) FROM dimension_tech.documentos_compensaciones
                               WHERE documento_credito_id = ?), 0) AS aplicado,
                    COALESCE((SELECT SUM(r.importe)
                                  FROM dimension_tech.documentos_compensaciones_reversas r
                                  JOIN dimension_tech.documentos_compensaciones c ON c.id = r.compensacion_id
                                 WHERE c.documento_credito_id = ?), 0) AS reversado
                """, (rs, row) -> new CreditUsage(rs.getBigDecimal("aplicado"),
                rs.getBigDecimal("reversado")), documentId, documentId);
        BigDecimal available = calculateAvailableCredit(credit.amount(),
                usage.applied(), usage.reversed());
        BigDecimal applied = credit.amount().subtract(available).setScale(2, RoundingMode.HALF_UP);
        return new CreditDocument(credit.id(), credit.customerId(), credit.amount(),
                credit.currency(), credit.state(), applied);
    }

    static BigDecimal calculateAvailableCredit(BigDecimal original, BigDecimal applied,
                                                  BigDecimal reversed) {
        if (original == null || applied == null || reversed == null
                || original.signum() < 0 || applied.signum() < 0 || reversed.signum() < 0) {
            throw new IllegalArgumentException("Los importes del saldo a favor no pueden ser negativos o nulos");
        }
        BigDecimal netApplied = applied.subtract(reversed).setScale(2, RoundingMode.HALF_UP);
        BigDecimal available = original.subtract(netApplied).setScale(2, RoundingMode.HALF_UP);
        if (netApplied.signum() < 0 || available.signum() < 0) {
            throw new IllegalStateException("Las aplicaciones y reversiones exceden el saldo a favor original");
        }
        return available;
    }

    private static String checkedReference(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String reference = raw.strip();
        if (reference.length() > 128 || reference.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Referencia de pago inválida");
        }
        return reference;
    }

    private UUID loadConfiguredPaymentAccount(PaymentMethod method, UUID branchId, String currency) {
        List<UUID> rows = jdbc.query("""
                SELECT mpc.cuenta_tesoreria_id
                  FROM dimension_tech.medios_pago_cuentas mpc
                  JOIN dimension_tech.tesoreria_cuentas tc ON tc.id = mpc.cuenta_tesoreria_id
                 WHERE mpc.medio_pago_id = ? AND mpc.sucursal_id = ? AND mpc.moneda = ?
                   AND mpc.activo = true AND tc.activa = true
                   AND tc.moneda = mpc.moneda
                   AND (tc.sucursal_id IS NULL OR tc.sucursal_id = mpc.sucursal_id)
                   AND (upper(?) <> 'TRANSFERENCIA' OR upper(tc.tipo) = 'BANCO')
                   AND (? <> 'MERCADO_PAGO_QR' OR upper(tc.tipo) <> 'CAJA')
                 FOR SHARE OF mpc, tc
                """, (rs, row) -> rs.getObject(1, UUID.class), method.id(), branchId, currency, method.code(), method.code());
        if (rows.size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El medio de pago no tiene una única cuenta de tesorería configurada para esta sucursal y moneda");
        }
        return rows.get(0);
    }

    private UUID loadCashAccount(UUID boxId, String currency) {
        List<UUID> rows = jdbc.query("""
                SELECT t.id FROM dimension_tech.cajas c
                  JOIN dimension_tech.tesoreria_cuentas t ON t.codigo = 'CAJA-' || c.codigo
                 WHERE c.id = ? AND t.moneda = ? AND t.activa
                   AND (t.sucursal_id IS NULL OR t.sucursal_id = c.sucursal_id)
                """, (rs, row) -> rs.getObject(1, UUID.class), boxId, currency);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No existe la cuenta de tesorería de caja");
        return rows.get(0);
    }

    private Sale getInternal(UUID saleId) {
        List<SaleHeader> rows = jdbc.query("""
                SELECT id, numero_venta, estado, moneda, subtotal, descuentos, impuestos, total, sucursal_id, payload_hash
                  FROM dimension_tech.ventas WHERE id = ?
                """, (rs, row) -> new SaleHeader(rs.getObject("id", UUID.class),
                rs.getString("numero_venta"), rs.getString("payload_hash"), rs.getString("estado"),
                rs.getBigDecimal("total"), rs.getString("moneda").trim()), saleId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Venta no encontrada");
        SaleHeader h = rows.get(0);
        List<SaleLine> lines = jdbc.query("""
                SELECT id, producto_id, descripcion_snapshot, sku_snapshot, cantidad,
                       precio_unitario, subtotal
                  FROM dimension_tech.ventas_detalles WHERE venta_id = ?
                 ORDER BY id
                """, (rs, row) -> new SaleLine(rs.getObject("id", UUID.class),
                rs.getObject("producto_id", UUID.class), rs.getString("descripcion_snapshot"),
                rs.getString("sku_snapshot"), rs.getBigDecimal("cantidad"),
                rs.getBigDecimal("precio_unitario"), rs.getBigDecimal("subtotal")), saleId);
        return new Sale(h.id(), h.number(), h.state(), h.total(), h.currency(), lines);
    }

    private SaleScope loadSale(UUID saleId) {
        List<SaleScope> rows = jdbc.query("""
                SELECT sucursal_id FROM dimension_tech.ventas WHERE id = ?
                """, (rs, row) -> new SaleScope(rs.getObject(1, UUID.class)), saleId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Venta no encontrada");
        return rows.get(0);
    }

    private String payloadHash(CreateSale command) {
        StringBuilder value = new StringBuilder().append(command.cashSessionId()).append('|')
                .append(command.warehouseId()).append('|').append(command.customerId()).append('|')
                .append(command.creditDocumentId()).append('|')
                .append(command.creditAmount() == null ? "0" : command.creditAmount().stripTrailingZeros().toPlainString()).append('|');
        if (command.payments() == null || command.payments().isEmpty()) {
            value.append(command.paymentMethodId());
        } else {
            command.payments().stream().sorted(java.util.Comparator.comparing(p -> p.paymentMethodId().toString()))
                    .forEach(p -> value.append('|').append(p.paymentMethodId()).append(':')
                            .append(p.amount().stripTrailingZeros().toPlainString())
                            .append(p.transfer() == null ? "" : p.transfer().fingerprint())
                            .append(p.qr() == null ? "" : p.qr().fingerprint()));
        }
        for (SaleLineInput line : command.lines().stream()
                .sorted(java.util.Comparator.comparing(item -> item.productId().toString())).toList()) {
            value.append('|').append(line.productId()).append(':')
                    .append(line.quantity().stripTrailingZeros().toPlainString());
        }
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }

    private void lockIdempotencyKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key);
    }
    private String keyDigest(String key) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }

    private String normalizeKey(String key) {
        if (blank(key) || key.trim().length() > 128) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Clave de idempotencia obligatoria (máximo 128 caracteres)");
        return key.trim();
    }
    private void audit(UUID actor, String action, UUID saleId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'VENTAS', 'ventas', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, saleId);
    }
    private boolean blank(String value) { return value == null || value.isBlank(); }

    private record CreditUsage(BigDecimal applied, BigDecimal reversed) {}
    public record CustomerCredit(UUID id, String documentNumber, LocalDate issueDate,
                                 BigDecimal originalAmount, BigDecimal netApplied,
                                 BigDecimal availableAmount, String currency) {}
    private record CreditDocument(UUID id, UUID customerId, BigDecimal amount, String currency,
                                  String state, BigDecimal applied) {
        private CreditDocument(UUID id, UUID customerId, BigDecimal amount, String currency, String state) {
            this(id, customerId, amount, currency, state, BigDecimal.ZERO);
        }
    }
    private record CashScope(UUID boxId, String state, String currency, UUID branchId) {}
    private record PaymentMethod(UUID id, String code, String provider, boolean requiresConfirmation, boolean affectsPhysicalCash) {}
    private record ResolvedPayment(PaymentMethod method, UUID accountId, BigDecimal amount, String reference) {}
    private record Product(UUID id, String sku, String name, BigDecimal price, BigDecimal cost,
                           String currency, boolean controlsStock) {}
    private record PricedSaleLine(Product product, BigDecimal quantity, BigDecimal subtotal) {}
    private record Stock(BigDecimal physical, BigDecimal reserved, BigDecimal blocked,
                         BigDecimal available, long version) {}
    private record SaleHeader(UUID id, String number, String payloadHash, String state,
                              BigDecimal total, String currency) {}
    private record SaleScope(UUID branchId) {}
    public record SaleLineInput(UUID productId, BigDecimal quantity) {}
    public record TransferConfirmation(UUID accountId, boolean verified,
            @jakarta.validation.constraints.Size(max = 128) String reference) {
        String fingerprint() {
            return ":transfer:" + accountId + ":" + verified + ":" + (reference == null ? "" : reference.strip());
        }
    }
    public record QrConfirmation(UUID accountId, boolean verified,
            @jakarta.validation.constraints.Size(max = 128) String reference) {
        String fingerprint() {
            return ":qr:" + accountId + ":" + verified + ":" + (reference == null ? "" : reference.strip());
        }
    }
    public record PaymentAllocationInput(UUID paymentMethodId, BigDecimal amount, TransferConfirmation transfer,
                                         QrConfirmation qr) {
        public PaymentAllocationInput(UUID paymentMethodId, BigDecimal amount, TransferConfirmation transfer) {
            this(paymentMethodId, amount, transfer, null);
        }
        public PaymentAllocationInput(UUID paymentMethodId, BigDecimal amount) { this(paymentMethodId, amount, null); }
    }
    public record CreateSale(UUID cashSessionId, UUID warehouseId, UUID customerId,
                             UUID paymentMethodId, String idempotencyKey, List<SaleLineInput> lines,
                             List<PaymentAllocationInput> payments, UUID creditDocumentId, BigDecimal creditAmount) {
        public CreateSale(UUID cashSessionId, UUID warehouseId, UUID customerId,
                          UUID paymentMethodId, String idempotencyKey, List<SaleLineInput> lines) {
            this(cashSessionId, warehouseId, customerId, paymentMethodId, idempotencyKey, lines, null, null, null);
        }
        public CreateSale(UUID cashSessionId, UUID warehouseId, UUID customerId,
                          UUID paymentMethodId, String idempotencyKey, List<SaleLineInput> lines,
                          List<PaymentAllocationInput> payments) {
            this(cashSessionId, warehouseId, customerId, paymentMethodId, idempotencyKey, lines, payments, null, null);
        }
    }
    public record SaleLine(UUID id, UUID productId, String description, String sku,
                           BigDecimal quantity, BigDecimal price, BigDecimal subtotal) {}
    public record Sale(UUID id, String number, String state, BigDecimal total,
                       String currency, List<SaleLine> lines) {}
}
