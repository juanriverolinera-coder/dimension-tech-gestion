package ar.com.dimensiontech.gestion.sales;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Compensatory sales returns and cancellations. Original sales/payments are never edited.
 * Provider-backed payments are intentionally rejected until their refund confirmation adapter exists.
 */
@Service
public class SalesReturnsService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public SalesReturnsService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional
    public ReturnResult refund(SessionUser actor, UUID saleId, RefundCommand command) {
        return refund(actor, saleId, command, false);
    }

    @Transactional
    ReturnResult refundForExchange(SessionUser actor, UUID saleId, RefundCommand command) {
        return refund(actor, saleId, command, true);
    }

    private ReturnResult refund(SessionUser actor, UUID saleId, RefundCommand command, boolean exchange) {
        validate(command);
        lockKey(command.idempotencyKey());
        Sale sale = loadSaleForUpdate(saleId);
        auth.requirePermission(actor, "ventas.crear", sale.branchId());
        if (!"CONFIRMADA".equalsIgnoreCase(sale.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se puede devolver una venta confirmada");
        }
        String requestHash = payloadHash(saleId, command);
        List<ExistingReturn> replay = jdbc.query("""
                SELECT id, numero_devolucion, estado, tipo_reintegro, venta_id, payload_hash
                  FROM dimension_tech.ventas_devoluciones
                 WHERE idempotencia = ?
                """, (rs,n) -> new ExistingReturn(rs.getObject("id", UUID.class),
                rs.getString("numero_devolucion"), rs.getString("estado"), rs.getString("tipo_reintegro"),
                rs.getObject("venta_id", UUID.class), rs.getString("payload_hash")),
                command.idempotencyKey().trim());
        if (!replay.isEmpty()) {
            ExistingReturn prior = replay.get(0);
            if (!saleId.equals(prior.saleId()) || !prior.type().equals(command.refundType())
                    || !requestHash.equals(prior.payloadHash())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave de idempotencia ya fue usada con otros datos");
            }
            return result(prior.id(), prior.number(), prior.state(), saleId);
        }

        List<ReturnLine> lines = new ArrayList<>();
        BigDecimal amount = BigDecimal.ZERO.setScale(2);
        java.util.Set<UUID> seen = new java.util.HashSet<>();
        for (RefundLineInput input : command.lines()) {
            if (input == null || input.saleDetailId() == null || input.quantity() == null
                    || input.quantity().signum() <= 0 || input.quantity().scale() > 4
                    || input.productCondition() == null
                    || !java.util.Set.of("BUENO", "DEFECTUOSO").contains(input.productCondition())
                    || !seen.add(input.saleDetailId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Renglones de devolución inválidos");
            }
            ReturnLine line = loadReturnLine(saleId, input);
            BigDecimal already = returnedQuantity(input.saleDetailId());
            BigDecimal alreadyAmount = returnedAmount(input.saleDetailId());
            BigDecimal remainingQuantity = line.soldQuantity().subtract(already);
            if (input.quantity().compareTo(remainingQuantity) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La cantidad devuelta supera la cantidad vendida");
            }
            BigDecimal lineAmount = calculateReturnAmount(line.subtotal(), line.soldQuantity(),
                    already, alreadyAmount, input.quantity());
            lines.add(new ReturnLine(line.detailId(), line.productId(), line.warehouseId(),
                    line.description(), line.sku(), line.quantity(), line.subtotal(),
                    line.cost(), line.currency(), line.controlsStock(), input.quantity(),
                    lineAmount, input.productCondition()));
            amount = amount.add(lineAmount);
        }
        if (amount.signum() <= 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El importe a devolver debe ser mayor a cero");

        UUID originalDocumentId = originalCustomerDocument(saleId);
        if ("SALDO_FAVOR".equals(command.refundType()) && (sale.customerId() == null || (!exchange && WalkInCustomer.ID.equals(sale.customerId())))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Para emitir saldo a favor la venta debe estar identificada con un cliente");
        }
        if (!"SALDO_FAVOR".equals(command.refundType()) && !"MISMO_MEDIO".equals(command.refundType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Modalidad de reintegro inválida");
        }

        UUID returnId = UUID.randomUUID();
        String number = "D-" + returnId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.ventas_devoluciones
                    (id, venta_id, numero_devolucion, cliente_id, estado, motivo,
                     tipo_reintegro, aprobada_por, ejecutada_en, creado_en, idempotencia, payload_hash)
                VALUES (?, ?, ?, ?, 'EJECUTADA', ?, ?, ?, ?, ?, ?, ?)
                """, returnId, saleId, number, sale.customerId(), command.reason().trim(),
                command.refundType(), actor.userId(), Timestamp.from(now), Timestamp.from(now),
                command.idempotencyKey().trim(), requestHash);

        for (ReturnLine line : lines) {
            UUID detailId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.ventas_devoluciones_detalles
                        (id, devolucion_id, venta_detalle_id, cantidad, importe_reintegrado,
                         estado_producto, creado_en)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, detailId, returnId, line.detailId(), line.quantity(), line.amount(),
                    line.condition(), Timestamp.from(now));
            if (line.controlsStock()) registerInventoryReturn(actor, returnId, detailId, line, command.reason(), now);
        }

        if ("SALDO_FAVOR".equals(command.refundType())) {
            consumeRefundSources(actor, sale, returnId, amount, now);
            jdbc.update("""
                    INSERT INTO dimension_tech.documentos_cuenta_corriente
                        (id, tipo, cliente_id, numero_documento, creado_por, documento_relacionado_id,
                         fecha_emision, importe_original, moneda, estado, creado_en)
                    VALUES (?, 'credito_cliente', ?, ?, ?, ?, ?, ?, ?, 'vigente', ?)
                    """, UUID.randomUUID(), sale.customerId(), "NC-" + number, actor.userId(),
                    originalDocumentId, LocalDate.now(), amount, sale.currency(), Timestamp.from(now));
        } else {
            if (command.cashSessionId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La devolución por medios originales requiere una sesión de caja abierta");
            }
            processOriginalPaymentRefund(actor, sale, returnId, number, amount, command.cashSessionId(), now);
        }
        audit(actor.userId(), "DEVOLUCION_EJECUTADA", returnId);
        return new ReturnResult(returnId, number, "EJECUTADA", amount, command.refundType());
    }

    @Transactional(readOnly = true)
    public List<SaleCancellationLine> cancellationLines(SessionUser actor, UUID saleId) {
        List<SaleStateRow> saleRows = jdbc.query("""
                SELECT sucursal_id, estado
                  FROM dimension_tech.ventas
                 WHERE id = ?
                """, (rs, row) -> new SaleStateRow(
                rs.getObject("sucursal_id", UUID.class), rs.getString("estado")), saleId);
        if (saleRows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Venta no encontrada");
        }
        SaleStateRow sale = saleRows.get(0);
        auth.requirePermission(actor, "ventas.crear", sale.branchId());
        if (!"CONFIRMADA".equalsIgnoreCase(sale.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La venta no está en estado anulable");
        }
        return jdbc.query("""
                SELECT vd.id, vd.sku_snapshot AS sku, vd.descripcion_snapshot AS descripcion,
                       vd.cantidad - COALESCE((
                           SELECT SUM(vdd.cantidad)
                             FROM dimension_tech.ventas_devoluciones_detalles vdd
                             JOIN dimension_tech.ventas_devoluciones vdr ON vdr.id = vdd.devolucion_id
                            WHERE vdd.venta_detalle_id = vd.id AND vdr.estado = 'EJECUTADA'
                       ), 0) AS cantidad_pendiente
                  FROM dimension_tech.ventas_detalles vd
                 WHERE vd.venta_id = ?
                 ORDER BY vd.id
                """, (rs, row) -> new SaleCancellationLine(
                rs.getObject("id", UUID.class), rs.getString("sku"), rs.getString("descripcion"),
                rs.getBigDecimal("cantidad_pendiente")), saleId).stream()
                .filter(line -> line.remainingQuantity() != null && line.remainingQuantity().signum() > 0)
                .toList();
    }

    @Transactional
    public ReturnResult cancel(SessionUser actor, UUID saleId, CancelCommand command) {
        if (command == null || !validRefundType(command.refundType())
                || blank(command.reason()) || command.reason().trim().length() > 500
                || blank(command.idempotencyKey()) || command.idempotencyKey().trim().length() > 128
                || command.lines() == null || command.lines().isEmpty()
                || command.lines().stream().anyMatch(line -> line == null || line.saleDetailId() == null
                        || !validProductCondition(line.productCondition()))
                || command.lines().stream().map(CancelLineCondition::saleDetailId).distinct().count()
                        != command.lines().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Motivo, clave y condición de cada producto pendiente son obligatorios");
        }
        lockKey(command.idempotencyKey());
        String cancellationHash = cancelPayloadHash(saleId, command);
        Sale sale = loadSaleForUpdate(saleId);
        auth.requirePermission(actor, "ventas.crear", sale.branchId());
        List<ExistingReturn> cancellationReplay = jdbc.query("""
                SELECT id, numero_devolucion, estado, tipo_reintegro, venta_id, payload_hash
                  FROM dimension_tech.ventas_devoluciones WHERE idempotencia = ?
                """, (rs,n) -> new ExistingReturn(rs.getObject("id", UUID.class),
                rs.getString("numero_devolucion"), rs.getString("estado"), rs.getString("tipo_reintegro"),
                rs.getObject("venta_id", UUID.class), rs.getString("payload_hash")), command.idempotencyKey().trim());
        if (!cancellationReplay.isEmpty()) {
            ExistingReturn prior = cancellationReplay.get(0);
            if (!saleId.equals(prior.saleId()) || !prior.type().equals(command.refundType())
                    || !cancellationHash.equals(prior.payloadHash()) || !"EJECUTADA".equals(prior.state())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave de idempotencia ya fue usada con otros datos");
            }
            return result(prior.id(), prior.number(), prior.state(), saleId);
        }
        if (!"CONFIRMADA".equalsIgnoreCase(sale.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La venta no está en estado anulable");
        }
        List<RefundLineInput> remaining = jdbc.query("""
                SELECT vd.id, vd.cantidad -
                       COALESCE((SELECT SUM(vdd.cantidad)
                                   FROM dimension_tech.ventas_devoluciones_detalles vdd
                                   JOIN dimension_tech.ventas_devoluciones vdr ON vdr.id = vdd.devolucion_id
                                  WHERE vdd.venta_detalle_id = vd.id AND vdr.estado = 'EJECUTADA'), 0) AS pendiente
                  FROM dimension_tech.ventas_detalles vd
                 WHERE vd.venta_id = ?
                """, (rs,n) -> new RefundLineInput(rs.getObject("id", UUID.class),
                rs.getBigDecimal("pendiente"), null), saleId).stream()
                .filter(x -> x.quantity() != null && x.quantity().signum() > 0).toList();
        if (remaining.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "La venta ya fue devuelta en su totalidad");
        Map<UUID, String> conditions = new HashMap<>();
        command.lines().forEach(line -> conditions.put(line.saleDetailId(), line.productCondition()));
        Set<UUID> remainingIds = new HashSet<>(remaining.stream().map(RefundLineInput::saleDetailId).toList());
        if (conditions.size() != remaining.size() || !conditions.keySet().equals(remainingIds)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Debe indicar una condición para cada renglón pendiente de la venta, sin renglones adicionales");
        }
        List<RefundLineInput> classified = remaining.stream()
                .map(line -> new RefundLineInput(line.saleDetailId(), line.quantity(),
                        conditions.get(line.saleDetailId()))).toList();
        RefundCommand refund = new RefundCommand(command.refundType(), command.reason(),
                command.idempotencyKey(), command.cashSessionId(), classified);
        ReturnResult result = refund(actor, saleId, refund);
        jdbc.update("UPDATE dimension_tech.ventas_devoluciones SET payload_hash = ? WHERE id = ?",
                cancellationHash, result.id());
        jdbc.update("""
                UPDATE dimension_tech.ventas
                   SET estado = 'ANULADA', anulada_en = now(), motivo_anulacion = ?
                 WHERE id = ? AND estado = 'CONFIRMADA'
                """, command.reason().trim(), saleId);
        audit(actor.userId(), "VENTA_ANULADA", saleId);
        return result;
    }

    private List<RefundSource> loadRefundSources(UUID saleId) {
        List<OriginalPayment> originals = jdbc.query("""
                SELECT op.id, op.medio_pago_id, op.cuenta_tesoreria_id, op.importe, op.moneda,
                       op.proveedor, op.ambiente, tm.id AS movimiento_id,
                       op.importe
                         - COALESCE((SELECT SUM(vdp.importe) FROM dimension_tech.ventas_devoluciones_pagos vdp
                                      WHERE vdp.operacion_pago_original_id = op.id), 0)
                         - COALESCE((SELECT SUM(vdo.importe) FROM dimension_tech.ventas_devoluciones_origenes vdo
                                      WHERE vdo.operacion_pago_original_id = op.id), 0) AS disponible
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.pagos_aplicaciones pa ON pa.operacion_pago_id = op.id
                  JOIN dimension_tech.documentos_cuenta_corriente doc
                    ON doc.id = pa.documento_cuenta_corriente_id AND doc.venta_id = ?
                  JOIN dimension_tech.tesoreria_movimientos tm ON tm.operacion_pago_id = op.id
                 WHERE op.tipo_operacion = 'COBRO_VENTA' AND op.estado = 'CONFIRMADA'
                 ORDER BY op.creado_en, op.id
                 FOR UPDATE OF op
                """, (rs,n) -> new OriginalPayment(rs.getObject("id", UUID.class),
                rs.getObject("medio_pago_id", UUID.class), rs.getObject("cuenta_tesoreria_id", UUID.class),
                rs.getBigDecimal("importe"), rs.getString("moneda").trim(), rs.getString("proveedor"),
                rs.getString("ambiente"), rs.getObject("movimiento_id", UUID.class),
                rs.getBigDecimal("disponible")), saleId);
        List<CreditCompensation> credits = jdbc.query("""
                SELECT c.id, c.documento_credito_id, c.importe
                       - COALESCE((SELECT SUM(r.importe) FROM dimension_tech.documentos_compensaciones_reversas r
                                    WHERE r.compensacion_id = c.id), 0)
                       - COALESCE((SELECT SUM(vdo.importe) FROM dimension_tech.ventas_devoluciones_origenes vdo
                                    WHERE vdo.compensacion_id = c.id), 0) AS disponible,
                       c.moneda
                  FROM dimension_tech.documentos_compensaciones c
                  JOIN dimension_tech.documentos_cuenta_corriente doc
                    ON doc.id = c.documento_deuda_id AND doc.venta_id = ?
                 WHERE c.importe >
                       COALESCE((SELECT SUM(r.importe) FROM dimension_tech.documentos_compensaciones_reversas r
                                  WHERE r.compensacion_id = c.id), 0)
                       + COALESCE((SELECT SUM(vdo.importe) FROM dimension_tech.ventas_devoluciones_origenes vdo
                                    WHERE vdo.compensacion_id = c.id), 0)
                 ORDER BY c.aplicado_en, c.id
                 FOR UPDATE OF c
                """, (rs,n) -> new CreditCompensation(rs.getObject("id", UUID.class),
                rs.getObject("documento_credito_id", UUID.class), rs.getBigDecimal("disponible"),
                rs.getString("moneda").trim()), saleId);
        List<RefundSource> sources = new ArrayList<>();
        originals.stream().filter(p -> p.available().signum() > 0)
                .forEach(p -> sources.add(new RefundSource(p, null, p.available())));
        credits.stream().filter(c -> c.available().signum() > 0)
                .forEach(c -> sources.add(new RefundSource(null, c, c.available())));
        return sources;
    }

    private void consumeRefundSources(SessionUser actor, Sale sale, UUID returnId,
                                      BigDecimal refundAmount, Instant now) {
        List<RefundSource> sources = loadRefundSources(sale.id());
        BigDecimal availableTotal = sources.stream().map(RefundSource::available)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (availableTotal.compareTo(refundAmount) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El importe supera los cobros y saldos a favor originales todavía reintegrables");
        }
        List<BigDecimal> shares = allocateRefundShares(
                sources.stream().map(RefundSource::available).toList(), refundAmount);
        for (int index = 0; index < sources.size(); index++) {
            RefundSource source = sources.get(index);
            BigDecimal share = shares.get(index);
            if (share.signum() <= 0) continue;
            OriginalPayment payment = source.payment();
            CreditCompensation credit = source.credit();
            String type = payment != null ? "PAGO" : "SALDO_FAVOR";
            UUID paymentId = payment == null ? null : payment.id();
            UUID compensationId = credit == null ? null : credit.id();
            String currency = payment != null ? payment.currency() : credit.currency();
            String sourceId = paymentId != null ? paymentId.toString() : compensationId.toString();
            jdbc.update("""
                    INSERT INTO dimension_tech.ventas_devoluciones_origenes
                        (id, devolucion_id, tipo_origen, operacion_pago_original_id,
                         compensacion_id, importe, moneda, idempotencia, creado_por, creado_en)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), returnId, type, paymentId, compensationId, share,
                    currency, "refund-origin-" + returnId + "-" + sourceId, actor.userId(), Timestamp.from(now));
        }

    }

    private void processOriginalPaymentRefund(SessionUser actor, Sale sale, UUID returnId, String number,
                                              BigDecimal refundAmount, UUID cashSessionId, Instant now) {
        CashSession session = jdbc.query("""
                SELECT s.id, s.caja_id, s.estado, s.moneda, c.sucursal_id
                  FROM dimension_tech.caja_sesiones s
                  JOIN dimension_tech.cajas c ON c.id = s.caja_id
                 WHERE s.id = ? FOR UPDATE OF s
                """, (rs,n) -> new CashSession(rs.getObject("id", UUID.class),
                rs.getObject("caja_id", UUID.class), rs.getString("estado"),
                rs.getString("moneda").trim(), rs.getObject("sucursal_id", UUID.class)), cashSessionId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sesión de caja no encontrada"));
        if (!"ABIERTA".equalsIgnoreCase(session.state()) || !session.boxId().equals(sale.boxId())
                || !session.currency().equals(sale.currency())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La sesión debe estar abierta en la misma caja y moneda de la venta");
        }
        List<RefundSource> sources = loadRefundSources(sale.id());
        BigDecimal availableTotal = sources.stream().map(RefundSource::available)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (availableTotal.compareTo(refundAmount) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El importe supera los cobros y saldos a favor originales todavía reintegrables");
        }

        List<BigDecimal> shares = allocateRefundShares(
                sources.stream().map(RefundSource::available).toList(), refundAmount);
        for (int index = 0; index < sources.size(); index++) {
            RefundSource source = sources.get(index);
            BigDecimal share = shares.get(index);
            if (share.signum() <= 0) continue;
            if (source.payment() != null) {
                OriginalPayment original = source.payment();
                if (!"INTERNO".equalsIgnoreCase(original.provider()) || original.accountId() == null) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "El medio original requiere la integración de reintegro del proveedor; no se simula una devolución externa");
                }
                UUID refundPaymentId = UUID.randomUUID();
                UUID movementId = UUID.randomUUID();
                String idempotency = "refund-" + returnId + "-" + original.id();
                jdbc.update("""
                        INSERT INTO dimension_tech.operaciones_pago
                            (id, tipo_operacion, estado, medio_pago_id, cuenta_tesoreria_id,
                             proveedor, ambiente, referencia_interna, clave_idempotencia,
                             importe, moneda, iniciado_en, confirmado_en, creado_por, creado_en, actualizado_en)
                        VALUES (?, 'REINTEGRO_VENTA', 'CONFIRMADA', ?, ?, 'INTERNO', 'produccion',
                                ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, refundPaymentId, original.methodId(), original.accountId(), number,
                        idempotency, share, original.currency(), Timestamp.from(now), Timestamp.from(now),
                        actor.userId(), Timestamp.from(now), Timestamp.from(now));
                jdbc.update("""
                        INSERT INTO dimension_tech.tesoreria_movimientos
                            (id, cuenta_tesoreria_id, operacion_pago_id, tipo_movimiento, sentido,
                             importe, moneda, fecha_hora, referencia_externa, movimiento_reversa_id,
                             creado_por, creado_en, idempotencia)
                        VALUES (?, ?, ?, 'REINTEGRO_VENTA', 'egreso', ?, ?, ?, ?, ?, ?, ?, ?)
                        """, movementId, original.accountId(), refundPaymentId, share, original.currency(),
                        Timestamp.from(now), "DEVOLUCION:" + number, original.movementId(),
                        actor.userId(), Timestamp.from(now), idempotency);
                jdbc.update("""
                        INSERT INTO dimension_tech.ventas_devoluciones_pagos
                            (id, devolucion_id, operacion_pago_original_id, operacion_pago_reintegro_id,
                             importe, moneda, idempotencia, creado_por, creado_en)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """, UUID.randomUUID(), returnId, original.id(), refundPaymentId, share,
                        original.currency(), idempotency, actor.userId(), Timestamp.from(now));
                jdbc.update("""
                        INSERT INTO dimension_tech.caja_movimientos
                            (id, caja_id, caja_sesion_id, tesoreria_movimiento_id, tipo_movimiento, creado_en, medio_pago_id)
                        VALUES (?, ?, ?, ?, 'DEVOLUCION_VENTA', ?, ?)
                        """, UUID.randomUUID(), session.boxId(), session.id(), movementId,
                        Timestamp.from(now), original.methodId());
            } else {
                CreditCompensation credit = source.credit();
                String idempotency = "refund-credit-" + returnId + "-" + credit.id();
                jdbc.update("""
                        INSERT INTO dimension_tech.documentos_compensaciones_reversas
                            (id, compensacion_id, devolucion_id, importe, idempotencia, aplicado_por, aplicado_en)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        """, UUID.randomUUID(), credit.id(), returnId, share, idempotency,
                        actor.userId(), Timestamp.from(now));
                jdbc.update("""
                        UPDATE dimension_tech.documentos_cuenta_corriente
                           SET estado = 'vigente' WHERE id = ?
                        """, credit.creditDocumentId());
            }
        }

    }

    private void registerInventoryReturn(SessionUser actor, UUID returnId, UUID returnDetailId,
                                         ReturnLine line, String reason, Instant now) {
        lockInventoryPosition(line.productId(), line.warehouseId());
        UUID inventoryReturnId = UUID.randomUUID();
        boolean good = "BUENO".equals(line.condition());
        UUID warehouseId = line.warehouseId();
        UUID locationId = good
                ? findActiveReturnLocation(line.productId(), warehouseId, "ALMACENAMIENTO")
                : ensureReturnLocation(actor.userId(), line.productId(), warehouseId, "CUARENTENA");

        jdbc.update("""
                INSERT INTO dimension_tech.inventario_devoluciones
                    (id, tipo_devolucion, venta_detalle_id, producto_id, cantidad, motivo,
                     estado, resolucion, deposito_cuarentena_id, ubicacion_cuarentena_id,
                     creado_por, creado_en, resuelto_en)
                VALUES (?, 'cliente', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, inventoryReturnId, line.detailId(), line.productId(), line.quantity(), reason,
                good ? "resuelta" : "cuarentena", good ? "reintegro" : null,
                good ? null : warehouseId, good ? null : locationId,
                actor.userId(), Timestamp.from(now), good ? Timestamp.from(now) : null);

        jdbc.update("""
                INSERT INTO dimension_tech.inventario_existencias
                    (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, ?, 0, 0, 0, 0, ?, 0)
                ON CONFLICT (producto_id, deposito_id) DO NOTHING
                """, UUID.randomUUID(), line.productId(), warehouseId, Timestamp.from(now));
        int updated = good
                ? jdbc.update("""
                    UPDATE dimension_tech.inventario_existencias
                       SET cantidad_fisica = cantidad_fisica + ?,
                           cantidad_disponible = cantidad_disponible + ?,
                           actualizado_en = ?, version = version + 1
                     WHERE producto_id = ? AND deposito_id = ?
                    """, line.quantity(), line.quantity(), Timestamp.from(now), line.productId(), warehouseId)
                : jdbc.update("""
                    UPDATE dimension_tech.inventario_existencias
                       SET cantidad_fisica = cantidad_fisica + ?,
                           cantidad_bloqueada = cantidad_bloqueada + ?,
                           actualizado_en = ?, version = version + 1
                     WHERE producto_id = ? AND deposito_id = ?
                    """, line.quantity(), line.quantity(), Timestamp.from(now), line.productId(), warehouseId);
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "No se pudo actualizar el stock de la devolución");

        if (locationId != null) {
            applyReturnLocationDelta(locationId, line.quantity(), BigDecimal.ZERO,
                    good ? BigDecimal.ZERO : line.quantity(),
                    good ? line.quantity() : BigDecimal.ZERO);
        }

        UUID movementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_movimientos
                    (id, producto_id, deposito_id, ubicacion_id, tipo_movimiento, cantidad, sentido,
                     costo_unitario_snapshot, moneda_costo, inventario_devolucion_id,
                     referencia, confirmado_por, confirmado_en, idempotencia)
                VALUES (?, ?, ?, ?, 'devolucion_cliente', ?, 'entrada', ?, ?, ?, ?, ?, ?, ?)
                """, movementId, line.productId(), warehouseId, locationId, line.quantity(),
                line.cost(), line.currency(), inventoryReturnId, returnId.toString(),
                actor.userId(), Timestamp.from(now), "return-stock-" + returnDetailId);
        jdbc.update("UPDATE dimension_tech.inventario_devoluciones SET movimiento_stock_id = ? WHERE id = ?",
                movementId, inventoryReturnId);
        jdbc.update("UPDATE dimension_tech.ventas_devoluciones_detalles SET movimiento_stock_id = ? WHERE id = ?",
                movementId, returnDetailId);
    }

    private void lockInventoryPosition(UUID productId, UUID warehouseId) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; },
                "inventory-position:" + warehouseId + ":" + productId);
    }

    private UUID findActiveReturnLocation(UUID productId, UUID warehouseId, String zone) {
        return jdbc.query("""
                SELECT id FROM dimension_tech.inventario_ubicaciones
                 WHERE producto_id = ? AND deposito_id = ? AND estado = 'ACTIVA' AND zona = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), productId, warehouseId, zone)
                .stream().findFirst().orElse(null);
    }

    private UUID ensureReturnLocation(UUID actorId, UUID productId, UUID warehouseId, String zone) {
        UUID existing = findActiveReturnLocation(productId, warehouseId, zone);
        if (existing != null) {
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_ubicacion_existencias
                        (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                         cantidad_disponible, actualizado_en)
                    VALUES (?, 0, 0, 0, 0, now())
                    ON CONFLICT (ubicacion_id) DO NOTHING
                    """, existing);
            return existing;
        }
        UUID id = UUID.randomUUID();
        String code = ("Q-" + id.toString().replace("-", "")).substring(0, 22);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicaciones
                    (id, deposito_id, codigo, nombre, producto_id, qr_token, estado,
                     creada_por, creada_en, actualizada_en, zona)
                VALUES (?, ?, ?, ?, ?, ?, 'ACTIVA', ?, now(), now(), ?)
                """, id, warehouseId, code, "Cuarentena · " + productId.toString().substring(0, 8),
                productId, UUID.randomUUID(), actorId, zone);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicaciones_historial
                    (ubicacion_id, producto_anterior_id, producto_nuevo_id, actor_usuario_id, motivo, ocurrido_en)
                VALUES (?, NULL, ?, ?, 'Creación automática de ubicación interna por devolución de cliente', now())
                """, id, productId, actorId);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicacion_existencias
                    (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                     cantidad_disponible, actualizado_en)
                VALUES (?, 0, 0, 0, 0, now())
                """, id);
        return id;
    }

    private void applyReturnLocationDelta(UUID locationId, BigDecimal physicalDelta,
                                          BigDecimal reservedDelta, BigDecimal blockedDelta,
                                          BigDecimal availableDelta) {
        List<java.math.BigDecimal[]> balances = jdbc.query("""
                SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada, cantidad_disponible
                  FROM dimension_tech.inventario_ubicacion_existencias
                 WHERE ubicacion_id = ? FOR UPDATE
                """, (rs, row) -> new java.math.BigDecimal[] {
                rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4)
        }, locationId);
        if (balances.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La ubicación no tiene saldo inicial para registrar la devolución");
        java.math.BigDecimal[] current = balances.get(0);
        BigDecimal physical = current[0].add(physicalDelta);
        BigDecimal reserved = current[1].add(reservedDelta);
        BigDecimal blocked = current[2].add(blockedDelta);
        BigDecimal available = current[3].add(availableDelta);
        if (physical.signum() < 0 || reserved.signum() < 0 || blocked.signum() < 0
                || available.signum() < 0 || reserved.add(blocked).compareTo(physical) > 0
                || physical.subtract(reserved).subtract(blocked).compareTo(available) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La devolución dejaría un saldo inconsistente en la ubicación");
        }
        jdbc.update("""
                UPDATE dimension_tech.inventario_ubicacion_existencias
                   SET cantidad_fisica = ?, cantidad_reservada = ?, cantidad_bloqueada = ?,
                       cantidad_disponible = ?, actualizado_en = now(), version = version + 1
                 WHERE ubicacion_id = ?
                """, physical, reserved, blocked, available, locationId);
    }

    private ReturnLine loadReturnLine(UUID saleId, RefundLineInput input) {
        return jdbc.query("""
                SELECT vd.id, vd.producto_id, vd.deposito_id, vd.descripcion_snapshot, vd.sku_snapshot,
                       vd.cantidad, vd.subtotal, vd.costo_unitario_snapshot, p.moneda_precio_venta,
                       p.controla_stock
                  FROM dimension_tech.ventas_detalles vd
                  JOIN dimension_tech.productos p ON p.id = vd.producto_id
                 WHERE vd.id = ? AND vd.venta_id = ?
                 FOR UPDATE OF vd
                """, (rs,n) -> new ReturnLine(rs.getObject("id", UUID.class),
                rs.getObject("producto_id", UUID.class), rs.getObject("deposito_id", UUID.class),
                rs.getString("descripcion_snapshot"), rs.getString("sku_snapshot"),
                rs.getBigDecimal("cantidad"), rs.getBigDecimal("subtotal"),
                rs.getBigDecimal("costo_unitario_snapshot"), rs.getString("moneda_precio_venta").trim(),
                rs.getBoolean("controla_stock"), input.quantity(), BigDecimal.ZERO, input.productCondition()),
                input.saleDetailId(), saleId).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "El renglón no pertenece a esta venta"));
    }

    static BigDecimal calculateReturnAmount(BigDecimal lineSubtotal, BigDecimal soldQuantity,
                                             BigDecimal alreadyReturnedQuantity, BigDecimal alreadyReturnedAmount,
                                             BigDecimal returnQuantity) {
        BigDecimal remainingQuantity = soldQuantity.subtract(alreadyReturnedQuantity);
        if (returnQuantity.signum() <= 0 || returnQuantity.compareTo(remainingQuantity) > 0) {
            throw new IllegalArgumentException("Cantidad devuelta inválida");
        }
        if (returnQuantity.compareTo(remainingQuantity) == 0) {
            return lineSubtotal.subtract(alreadyReturnedAmount).setScale(2, RoundingMode.HALF_UP);
        }
        return lineSubtotal.multiply(returnQuantity).divide(soldQuantity, 2, RoundingMode.HALF_UP);
    }

    private BigDecimal returnedAmount(UUID saleDetailId) {
        BigDecimal value = jdbc.queryForObject("""
                SELECT COALESCE(SUM(vdd.importe_reintegrado), 0)
                  FROM dimension_tech.ventas_devoluciones_detalles vdd
                  JOIN dimension_tech.ventas_devoluciones vd ON vd.id = vdd.devolucion_id
                 WHERE vdd.venta_detalle_id = ? AND vd.estado = 'EJECUTADA'
                """, BigDecimal.class, saleDetailId);
        return value == null ? BigDecimal.ZERO : value;
    }

    private BigDecimal returnedQuantity(UUID saleDetailId) {
        BigDecimal value = jdbc.queryForObject("""
                SELECT COALESCE(SUM(vdd.cantidad), 0)
                  FROM dimension_tech.ventas_devoluciones_detalles vdd
                  JOIN dimension_tech.ventas_devoluciones vd ON vd.id = vdd.devolucion_id
                 WHERE vdd.venta_detalle_id = ? AND vd.estado = 'EJECUTADA'
                """, BigDecimal.class, saleDetailId);
        return value == null ? BigDecimal.ZERO : value;
    }

    private UUID originalCustomerDocument(UUID saleId) {
        return jdbc.query("""
                SELECT id FROM dimension_tech.documentos_cuenta_corriente
                 WHERE venta_id = ? AND tipo = 'deuda_cliente'
                 ORDER BY creado_en LIMIT 1
                """, (rs,n) -> rs.getObject(1, UUID.class), saleId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "No existe el documento de cuenta corriente original"));
    }

    private Sale loadSaleForUpdate(UUID saleId) {
        return jdbc.query("""
                SELECT id, sucursal_id, caja_id, caja_sesion_id, cliente_id, estado, total, moneda
                  FROM dimension_tech.ventas WHERE id = ? FOR UPDATE
                """, (rs,n) -> new Sale(rs.getObject("id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getObject("caja_id", UUID.class),
                rs.getObject("caja_sesion_id", UUID.class), rs.getObject("cliente_id", UUID.class),
                rs.getString("estado"), rs.getBigDecimal("total"), rs.getString("moneda").trim()),
                saleId).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Venta no encontrada"));
    }

    private ReturnResult result(UUID id, String number, String state, UUID saleId) {
        BigDecimal amount = jdbc.queryForObject("""
                SELECT COALESCE(SUM(importe_reintegrado),0)
                  FROM dimension_tech.ventas_devoluciones_detalles WHERE devolucion_id = ?
                """, BigDecimal.class, id);
        String type = jdbc.queryForObject("SELECT tipo_reintegro FROM dimension_tech.ventas_devoluciones WHERE id = ?", String.class, id);
        return new ReturnResult(id, number, state, amount, type);
    }

    private void validate(RefundCommand c) {
        if (c == null || !validRefundType(c.refundType()) || blank(c.reason()) || blank(c.idempotencyKey())
                || c.idempotencyKey().trim().length() > 128 || c.reason().trim().length() > 500
                || c.lines() == null || c.lines().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Modalidad, motivo, clave y renglones de devolución son obligatorios");
        }
    }

    private static boolean validRefundType(String refundType) {
        return "MISMO_MEDIO".equals(refundType) || "SALDO_FAVOR".equals(refundType);
    }

    private static boolean validProductCondition(String condition) {
        return "BUENO".equals(condition) || "DEFECTUOSO".equals(condition);
    }

    static List<BigDecimal> allocateRefundShares(List<BigDecimal> availableAmounts, BigDecimal refundAmount) {
        if (availableAmounts == null || availableAmounts.isEmpty() || refundAmount == null
                || refundAmount.signum() <= 0 || availableAmounts.stream().anyMatch(
                        amount -> amount == null || amount.signum() < 0)) {
            throw new IllegalArgumentException("Importes de origen inválidos");
        }
        BigDecimal totalAvailable = availableAmounts.stream()
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        if (totalAvailable.compareTo(refundAmount) < 0) {
            throw new IllegalArgumentException("El importe supera los orígenes disponibles");
        }

        List<BigDecimal> shares = new ArrayList<>();
        BigDecimal assigned = BigDecimal.ZERO.setScale(2);
        for (BigDecimal available : availableAmounts) {
            BigDecimal proportional = refundAmount.multiply(available)
                    .divide(totalAvailable, 2, RoundingMode.DOWN).min(available);
            shares.add(proportional);
            assigned = assigned.add(proportional);
        }
        BigDecimal remaining = refundAmount.subtract(assigned);
        for (int i = 0; i < shares.size() && remaining.signum() > 0; i++) {
            BigDecimal capacity = availableAmounts.get(i).subtract(shares.get(i));
            BigDecimal extra = capacity.min(remaining);
            shares.set(i, shares.get(i).add(extra));
            remaining = remaining.subtract(extra);
        }
        if (remaining.signum() > 0) {
            throw new IllegalArgumentException("No se pudo distribuir íntegramente el reintegro");
        }
        return List.copyOf(shares);
    }

    private String cancelPayloadHash(UUID saleId, CancelCommand command) {
        StringBuilder value = new StringBuilder().append(saleId).append('|')
                .append(command.refundType()).append('|').append(command.reason().trim())
                .append('|').append(command.cashSessionId());
        command.lines().stream().sorted(java.util.Comparator.comparing(x -> x.saleDetailId().toString()))
                .forEach(line -> value.append('|').append(line.saleDetailId())
                        .append(':').append(line.productCondition()));
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }

    private String payloadHash(UUID saleId, RefundCommand command) {
        StringBuilder value = new StringBuilder().append(saleId).append('|')
                .append(command.refundType()).append('|').append(command.reason().trim()).append('|')
                .append(command.cashSessionId());
        command.lines().stream().sorted(java.util.Comparator.comparing(x -> x.saleDetailId().toString()))
                .forEach(x -> value.append('|').append(x.saleDetailId()).append(':')
                        .append(x.quantity().stripTrailingZeros().toPlainString()).append(':')
                        .append(x.productCondition()));
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }

    private void lockKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key.trim());
    }

    private void audit(UUID actor, String action, UUID id) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'VENTAS', 'ventas_devoluciones', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, id);
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }

    public record RefundLineInput(UUID saleDetailId, BigDecimal quantity, String productCondition) {}
    public record RefundCommand(String refundType, String reason, String idempotencyKey,
                                UUID cashSessionId, List<RefundLineInput> lines) {}
    public record CancelCommand(String refundType, String reason, String idempotencyKey, UUID cashSessionId, List<CancelLineCondition> lines) {}
    public record CancelLineCondition(UUID saleDetailId, String productCondition) {}
    public record SaleCancellationLine(UUID saleDetailId, String sku, String description,
                                       BigDecimal remainingQuantity) {}
    private record SaleStateRow(UUID branchId, String state) {}
    public record ReturnResult(UUID id, String number, String state, BigDecimal amount, String refundType) {}
    private record Sale(UUID id, UUID branchId, UUID boxId, UUID originalSessionId, UUID customerId,
                        String state, BigDecimal total, String currency) {}
    private record CashSession(UUID id, UUID boxId, String state, String currency, UUID branchId) {}
    private record ExistingReturn(UUID id, String number, String state, String type, UUID saleId, String payloadHash) {}
    private record OriginalPayment(UUID id, UUID methodId, UUID accountId, BigDecimal amount,
                                   String currency, String provider, String environment,
                                   UUID movementId, BigDecimal available) {}
    private record CreditCompensation(UUID id, UUID creditDocumentId, BigDecimal available, String currency) {}
    private record RefundSource(OriginalPayment payment, CreditCompensation credit, BigDecimal available) {}
    private record ReturnLine(UUID detailId, UUID productId, UUID warehouseId, String description,
                              String sku, BigDecimal soldQuantity, BigDecimal subtotal, BigDecimal cost,
                              String currency, boolean controlsStock, BigDecimal quantity,
                              BigDecimal amount, String condition) {}
}
