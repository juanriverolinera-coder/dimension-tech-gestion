package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.inventory.SaleInventory;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointOrderGateway.Scope;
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
    public UUID findOperationId(Scope scope, String providerOrderId) {
        List<UUID> ids = jdbc.query("""
                SELECT op.id
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.terminal_operaciones terminal
                    ON terminal.id = op.terminal_operacion_id
                 WHERE op.proveedor = 'MERCADO_PAGO'
                   AND op.ambiente = ?
                   AND op.cuenta_proveedor_ref = ?
                   AND terminal.orden_externa_id = ?
                 ORDER BY op.creado_en DESC
                 LIMIT 2
                """, (rs, row) -> rs.getObject(1, UUID.class), scope.environment().databaseName, scope.account(), providerOrderId);
        if (ids.size() != 1) {
            throw new IllegalStateException(ids.isEmpty()
                    ? "La orden Point no está vinculada a un cobro interno"
                    : "La orden Point está vinculada a más de un cobro interno");
        }
        return ids.get(0);
    }

    @Transactional
    public void markUncertain(UUID operationId, String diagnostic) {
        jdbc.update("""
                WITH pending AS (
                    UPDATE dimension_tech.operaciones_pago
                       SET estado = 'RESULTADO_INCIERTO', actualizado_en = now()
                     WHERE id = ? AND estado IN ('PENDIENTE_CONFIRMACION','RESULTADO_INCIERTO')
                     RETURNING terminal_operacion_id
                )
                UPDATE dimension_tech.terminal_operaciones
                   SET estado = 'RESULTADO_INCIERTO', actualizado_en = now(),
                       response_saneada = coalesce(response_saneada, '{}'::jsonb)
                            || jsonb_build_object('diagnostic', ?)
                 WHERE id IN (SELECT terminal_operacion_id FROM pending)
                """, operationId, diagnostic);
    }

    @Transactional
    public void attachOrder(UUID operationId, Scope scope, PointOrderGateway.PointOrder order) {
        var changed = jdbc.query("""
                UPDATE dimension_tech.operaciones_pago SET id_externo = ?, estado = 'PENDIENTE_CONFIRMACION', actualizado_en = now()
                 WHERE id = ? AND proveedor = 'MERCADO_PAGO' AND ambiente = ? AND cuenta_proveedor_ref = ?
                   AND estado IN ('PENDIENTE_CONFIRMACION','RESULTADO_INCIERTO')
                   AND (id_externo IS NULL OR id_externo = ?)
                 RETURNING terminal_operacion_id
                """, (rs, row) -> rs.getObject(1, UUID.class), order.id(), operationId,
                scope.environment().databaseName, scope.account(), order.id());
        if (!changed.isEmpty()) {
            jdbc.update("""
                    UPDATE dimension_tech.terminal_operaciones
                       SET orden_externa_id = ?, estado = 'PENDIENTE_CONFIRMACION',
                           response_saneada = jsonb_build_object('id', ?, 'status', ?, 'statusDetail', ?), actualizado_en = now()
                     WHERE id = ?
                    """, order.id(), order.id(), order.status(), order.statusDetail(), changed.getFirst());
        }
    }

    @Transactional
    public boolean confirm(UUID operationId, Scope scope,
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
        requireEquals("MERCADO_PAGO", payment.provider(), "proveedor");
        requireEquals(scope.environment().databaseName, payment.environment(), "ambiente");
        requireEquals(scope.account(), payment.accountReference(), "cuenta del proveedor");
        if ("CONFIRMADA".equalsIgnoreCase(payment.state())) return true;
        if (payment.treasuryAccountId() == null || payment.paymentMethodId() == null
                || payment.createdBy() == null) {
            throw new IllegalStateException("El cobro no tiene medio, cuenta de tesorería o usuario configurado");
        }
        if (!"PENDIENTE_CONFIRMACION".equalsIgnoreCase(payment.state())
                && !"RESULTADO_INCIERTO".equalsIgnoreCase(payment.state())) {
            throw new IllegalStateException("El cobro no está pendiente de confirmación");
        }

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

        // El inventario se consume dentro de la misma transacción que la liquidación.
        // Si cualquier asiento falla, también se revierte el consumo.
        consumeSaleReservations(payment);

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
                """, new Object[] { UUID.randomUUID(), payment.treasuryAccountId(), operationId,
                        payment.amount(), payment.currency(), order.id(), payment.createdBy(),
                        "point-settlement-" + operationId });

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


    /**
     * Consumes every stock reservation linked to the exact sale line. The database
     * reservation transition trigger verifies the inventory ledger before closing it.
     */
    private void consumeSaleReservations(Payment payment) {
        Integer controlledLines = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.ventas_detalles detail
                  JOIN dimension_tech.productos product ON product.id = detail.producto_id
                 WHERE detail.venta_id = ? AND product.controla_stock = true
                """, Integer.class, payment.saleId());
        List<StockReservation> reservations = jdbc.query("""
                SELECT reservation.id, reservation.producto_id, reservation.deposito_id,
                       reservation.cantidad, reservation.venta_detalle_id, reservation.ubicacion_id, reservation.cantidad_salon,
                       detail.costo_unitario_snapshot, product.moneda_costo_referencia
                  FROM dimension_tech.inventario_reservas reservation
                  JOIN dimension_tech.ventas_detalles detail
                    ON detail.id = reservation.venta_detalle_id
                  JOIN dimension_tech.productos product ON product.id = detail.producto_id
                 WHERE reservation.venta_id = ? AND reservation.estado = 'activa'
                 ORDER BY reservation.producto_id, reservation.deposito_id, reservation.id
                 FOR UPDATE OF reservation
                """, (rs, row) -> new StockReservation(
                rs.getObject("id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getObject("deposito_id", UUID.class), rs.getBigDecimal("cantidad"),
                rs.getObject("venta_detalle_id", UUID.class),
                rs.getBigDecimal("costo_unitario_snapshot"),
                rs.getString("moneda_costo_referencia"), rs.getObject("ubicacion_id", UUID.class),
                rs.getBigDecimal("cantidad_salon")), payment.saleId());
        if (controlledLines == null || reservations.size() != controlledLines) {
            throw new IllegalStateException("La venta no tiene una reserva activa por cada renglón con control de stock");
        }
        for (StockReservation reservation : reservations) {
            StockBalance stock = jdbc.queryForObject("""
                    SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada, version
                      FROM dimension_tech.inventario_existencias
                     WHERE producto_id = ? AND deposito_id = ? FOR UPDATE
                    """, (rs, row) -> new StockBalance(rs.getBigDecimal("cantidad_fisica"),
                    rs.getBigDecimal("cantidad_reservada"), rs.getBigDecimal("cantidad_bloqueada"),
                    rs.getLong("version")), reservation.productId(), reservation.warehouseId());
            BigDecimal alreadyConsumed = jdbc.queryForObject("""
                    SELECT COALESCE(sum(cantidad), 0)
                      FROM dimension_tech.inventario_movimientos
                     WHERE reserva_id = ? AND tipo_movimiento = 'venta'
                    """, BigDecimal.class, reservation.id());
            BigDecimal remaining = reservation.quantity().subtract(alreadyConsumed == null
                    ? BigDecimal.ZERO : alreadyConsumed);
            if (remaining.signum() <= 0) {
                throw new IllegalStateException("La reserva Point ya fue consumida o no tiene remanente");
            }
            if (stock.physical().compareTo(remaining) < 0 || stock.reserved().compareTo(remaining) < 0) {
                throw new SaleInventory.InventoryConflict("El saldo físico/reservado no permite consumir la reserva Point");
            }
            BigDecimal physical = stock.physical().subtract(remaining);
            BigDecimal reserved = stock.reserved().subtract(remaining);
            BigDecimal available = physical.subtract(reserved).subtract(stock.blocked());
            int updated = jdbc.update("""
                    UPDATE dimension_tech.inventario_existencias
                       SET cantidad_fisica = ?, cantidad_reservada = ?, cantidad_disponible = ?,
                           actualizado_en = now(), version = version + 1
                     WHERE producto_id = ? AND deposito_id = ? AND version = ?
                    """, physical, reserved, available, reservation.productId(),
                    reservation.warehouseId(), stock.version());
            if (updated != 1) throw new IllegalStateException("El inventario cambió durante la liquidación Point");
            SaleInventory.consume(jdbc, reservation.locationId(), remaining);
            UUID movementId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_movimientos
                        (id, producto_id, deposito_id, ubicacion_id, tipo_movimiento, cantidad, sentido,
                         costo_unitario_snapshot, moneda_costo, venta_detalle_id, reserva_id,
                         referencia, confirmado_por, confirmado_en, idempotencia)
                    VALUES (?, ?, ?, ?, 'venta', ?, 'salida', ?, ?, ?, ?, ?, ?, now(), ?)
                    """, movementId, reservation.productId(), reservation.warehouseId(), reservation.locationId(),
                    remaining, reservation.unitCost(), reservation.costCurrency(),
                    reservation.saleDetailId(), reservation.id(), payment.saleNumber(),
                    payment.createdBy(), "point-sale-stock-" + reservation.saleDetailId());
            jdbc.update("""
                    UPDATE dimension_tech.ventas_detalles
                       SET movimiento_stock_id = ?
                     WHERE id = ? AND movimiento_stock_id IS NULL
                    """, movementId, reservation.saleDetailId());
            jdbc.update("""
                    UPDATE dimension_tech.inventario_reservas
                       SET estado = 'consumida'
                     WHERE id = ? AND estado = 'activa'
                    """, reservation.id());
        }
    }

    /**
     * Closes an intent only when the provider definitively rejected creation and no
     * remote order identifier was ever persisted. Ambiguous/network failures retain stock.
     */
    @Transactional
    public void rejectUncreatedOperation(UUID operationId, Scope scope, int httpStatus, String diagnostic) {
        List<Payment> rows = jdbc.query("""
                SELECT op.id, op.estado, op.proveedor, op.ambiente, op.cuenta_proveedor_ref,
                       op.referencia_interna, op.importe, op.moneda, op.medio_pago_id,
                       op.cuenta_tesoreria_id, op.venta_id, op.caja_sesion_id,
                       op.terminal_operacion_id, op.creado_por, terminal.orden_externa_id,
                       terminal.terminal_id_externo, terminal.importe AS importe_terminal,
                       terminal.moneda AS moneda_terminal, sale.numero_venta,
                       sale.total AS total_venta, sale.moneda AS moneda_venta,
                       sale.caja_id, document.id AS documento_id
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.terminal_operaciones terminal ON terminal.id = op.terminal_operacion_id
                  JOIN dimension_tech.ventas sale ON sale.id = op.venta_id
                  JOIN dimension_tech.caja_sesiones session ON session.id = op.caja_sesion_id
                  JOIN dimension_tech.documentos_cuenta_corriente document
                    ON document.venta_id = sale.id AND document.tipo = 'deuda_cliente'
                 WHERE op.id = ?
                 FOR UPDATE OF op, terminal, session, sale
                """, (rs, row) -> new Payment(
                rs.getObject("id", UUID.class), rs.getString("estado"), rs.getString("proveedor"),
                rs.getString("ambiente"), rs.getString("cuenta_proveedor_ref"),
                rs.getString("referencia_interna"), rs.getBigDecimal("importe"),
                rs.getString("moneda").trim(), rs.getObject("medio_pago_id", UUID.class),
                rs.getObject("cuenta_tesoreria_id", UUID.class), rs.getObject("venta_id", UUID.class),
                rs.getObject("caja_sesion_id", UUID.class), rs.getObject("terminal_operacion_id", UUID.class),
                rs.getObject("creado_por", UUID.class), rs.getString("orden_externa_id"),
                rs.getString("terminal_id_externo"), rs.getBigDecimal("importe_terminal"),
                rs.getString("moneda_terminal").trim(), rs.getString("numero_venta"),
                rs.getBigDecimal("total_venta"), rs.getString("moneda_venta").trim(),
                rs.getObject("caja_id", UUID.class), rs.getObject("documento_id", UUID.class)), operationId);
        if (rows.isEmpty()) throw new IllegalStateException("No se encontró la operación Point rechazada");
        Payment payment = rows.get(0);
        requireEquals("MERCADO_PAGO", payment.provider(), "proveedor");
        requireEquals(scope.environment().databaseName, payment.environment(), "ambiente");
        requireEquals(scope.account(), payment.accountReference(), "cuenta del proveedor");
        if ("RECHAZADA".equalsIgnoreCase(payment.state())) return;
        if (!"PENDIENTE_CONFIRMACION".equalsIgnoreCase(payment.state())
                && !"RESULTADO_INCIERTO".equalsIgnoreCase(payment.state())) {
            throw new IllegalStateException("La operación Point no admite rechazo de creación en su estado actual");
        }
        if (payment.providerOrderId() != null) {
            throw new IllegalStateException("No se puede liberar stock si existe una orden remota");
        }
        releaseSaleReservations(payment);
        jdbc.update("""
                UPDATE dimension_tech.operaciones_pago
                   SET estado = 'RECHAZADA', actualizado_en = now()
                 WHERE id = ?
                """, operationId);
        jdbc.update("""
                UPDATE dimension_tech.terminal_operaciones
                   SET estado = 'RECHAZADA', actualizado_en = now(),
                       response_saneada = jsonb_build_object('result', 'provider_rejected', 'httpStatus', ?, 'diagnostic', ?)
                 WHERE id = ?
                """, httpStatus, diagnostic, payment.terminalOperationId());
        jdbc.update("""
                UPDATE dimension_tech.ventas
                   SET estado = 'ANULADA', anulada_en = now(),
                       motivo_anulacion = 'El proveedor rechazó la creación de la orden Point'
                 WHERE id = ? AND estado = 'PENDIENTE_PAGO'
                """, payment.saleId());
        jdbc.update("""
                UPDATE dimension_tech.documentos_cuenta_corriente
                   SET estado = 'anulado' WHERE id = ? AND estado = 'pendiente'
                """, payment.documentId());
    }

    /**
     * A pending sale is cancelled only after the provider itself reports a final
     * non-payment status. Reservations are released exactly once.
     */
    @Transactional
    public boolean resolveFinalNonPayment(UUID operationId, Scope scope,
            PointOrderGateway.PointOrder order) {
        if (order == null || order.id() == null) throw new IllegalArgumentException("Falta la orden Point");
        String providerState = order.status() == null ? "" : order.status().toLowerCase(java.util.Locale.ROOT);
        String operationState;
        if (java.util.Set.of("cancelled", "canceled", "expired").contains(providerState)) {
            operationState = "CANCELADA";
        } else if ("failed".equals(providerState) || "rejected".equals(providerState)) {
            operationState = "RECHAZADA";
        } else {
            return false;
        }
        List<Payment> rows = jdbc.query("""
                SELECT op.id, op.estado, op.proveedor, op.ambiente, op.cuenta_proveedor_ref,
                       op.referencia_interna, op.importe, op.moneda, op.medio_pago_id,
                       op.cuenta_tesoreria_id, op.venta_id, op.caja_sesion_id,
                       op.terminal_operacion_id, op.creado_por, terminal.orden_externa_id,
                       terminal.terminal_id_externo, terminal.importe AS importe_terminal,
                       terminal.moneda AS moneda_terminal, sale.numero_venta,
                       sale.total AS total_venta, sale.moneda AS moneda_venta,
                       sale.caja_id, document.id AS documento_id
                  FROM dimension_tech.operaciones_pago op
                  JOIN dimension_tech.terminal_operaciones terminal ON terminal.id = op.terminal_operacion_id
                  JOIN dimension_tech.ventas sale ON sale.id = op.venta_id
                  JOIN dimension_tech.caja_sesiones session ON session.id = op.caja_sesion_id
                  JOIN dimension_tech.documentos_cuenta_corriente document
                    ON document.venta_id = sale.id AND document.tipo = 'deuda_cliente'
                 WHERE op.id = ?
                 FOR UPDATE OF op, terminal, session, sale
                """, (rs, row) -> new Payment(
                rs.getObject("id", UUID.class), rs.getString("estado"), rs.getString("proveedor"),
                rs.getString("ambiente"), rs.getString("cuenta_proveedor_ref"),
                rs.getString("referencia_interna"), rs.getBigDecimal("importe"),
                rs.getString("moneda").trim(), rs.getObject("medio_pago_id", UUID.class),
                rs.getObject("cuenta_tesoreria_id", UUID.class), rs.getObject("venta_id", UUID.class),
                rs.getObject("caja_sesion_id", UUID.class), rs.getObject("terminal_operacion_id", UUID.class),
                rs.getObject("creado_por", UUID.class), rs.getString("orden_externa_id"),
                rs.getString("terminal_id_externo"), rs.getBigDecimal("importe_terminal"),
                rs.getString("moneda_terminal").trim(), rs.getString("numero_venta"),
                rs.getBigDecimal("total_venta"), rs.getString("moneda_venta").trim(),
                rs.getObject("caja_id", UUID.class), rs.getObject("documento_id", UUID.class)), operationId);
        if (rows.isEmpty()) throw new IllegalStateException("No se encontró la operación Point completa");
        Payment payment = rows.get(0);
        requireEquals("MERCADO_PAGO", payment.provider(), "proveedor");
        requireEquals(scope.environment().databaseName, payment.environment(), "ambiente");
        requireEquals(scope.account(), payment.accountReference(), "cuenta del proveedor");
        if ("CANCELADA".equalsIgnoreCase(payment.state()) || "RECHAZADA".equalsIgnoreCase(payment.state())) return true;
        if (!"PENDIENTE_CONFIRMACION".equalsIgnoreCase(payment.state())
                && !"RESULTADO_INCIERTO".equalsIgnoreCase(payment.state())) {
            throw new IllegalStateException("No se puede cancelar un cobro que ya fue liquidado o cerrado");
        }
        requireEquals(payment.providerOrderId(), order.id(), "orden externa");
        requireEquals(payment.internalReference(), order.externalReference(), "referencia interna");
        requireEquals(payment.terminalId(), order.terminalId(), "terminal");
        requireAmount(payment.amount(), payment.terminalAmount(), "importe de la orden interna");
        requireAmount(payment.amount(), order.amount(), "importe informado por Mercado Pago");
        requireEquals(payment.currency(), payment.terminalCurrency(), "moneda de la orden interna");
        requireEquals(payment.currency(), order.currency(), "moneda informada por Mercado Pago");

        releaseSaleReservations(payment);
        jdbc.update("""
                UPDATE dimension_tech.operaciones_pago
                   SET estado = ?, actualizado_en = now()
                 WHERE id = ?
                """, operationState, operationId);
        jdbc.update("""
                UPDATE dimension_tech.terminal_operaciones
                   SET estado = ?, actualizado_en = now(),
                       response_saneada = coalesce(response_saneada, '{}'::jsonb)
                            || jsonb_build_object('diagnostic', ?)
                 WHERE id = ?
                """, operationState, PointFailure.clean(order.statusDetail()), payment.terminalOperationId());
        jdbc.update("""
                UPDATE dimension_tech.ventas
                   SET estado = 'ANULADA', anulada_en = now(),
                       motivo_anulacion = 'Orden Point finalizada sin cobro'
                 WHERE id = ? AND estado = 'PENDIENTE_PAGO'
                """, payment.saleId());
        jdbc.update("""
                UPDATE dimension_tech.documentos_cuenta_corriente
                   SET estado = 'anulado' WHERE id = ? AND estado = 'pendiente'
                """, payment.documentId());
        return true;
    }

    private void releaseSaleReservations(Payment payment) {
        List<StockReservation> reservations = jdbc.query("""
                SELECT reservation.id, reservation.producto_id, reservation.deposito_id,
                       reservation.cantidad, reservation.venta_detalle_id, reservation.ubicacion_id, reservation.cantidad_salon,
                       detail.costo_unitario_snapshot, product.moneda_costo_referencia
                  FROM dimension_tech.inventario_reservas reservation
                  JOIN dimension_tech.ventas_detalles detail ON detail.id = reservation.venta_detalle_id
                  JOIN dimension_tech.productos product ON product.id = detail.producto_id
                 WHERE reservation.venta_id = ? AND reservation.estado = 'activa'
                 ORDER BY reservation.producto_id, reservation.deposito_id, reservation.id
                 FOR UPDATE OF reservation
                """, (rs, row) -> new StockReservation(
                rs.getObject("id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getObject("deposito_id", UUID.class), rs.getBigDecimal("cantidad"),
                rs.getObject("venta_detalle_id", UUID.class), rs.getBigDecimal("costo_unitario_snapshot"),
                rs.getString("moneda_costo_referencia"), rs.getObject("ubicacion_id", UUID.class),
                rs.getBigDecimal("cantidad_salon")), payment.saleId());
        for (StockReservation reservation : reservations) {
            BigDecimal consumed = jdbc.queryForObject("""
                    SELECT COALESCE(sum(cantidad), 0)
                      FROM dimension_tech.inventario_movimientos
                     WHERE reserva_id = ? AND tipo_movimiento = 'venta'
                    """, BigDecimal.class, reservation.id());
            BigDecimal remaining = reservation.quantity().subtract(consumed == null ? BigDecimal.ZERO : consumed);
            if (remaining.signum() <= 0) {
                throw new IllegalStateException("No se puede liberar una reserva ya consumida");
            }
            StockBalance stock = jdbc.queryForObject("""
                    SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada, version
                      FROM dimension_tech.inventario_existencias
                     WHERE producto_id = ? AND deposito_id = ? FOR UPDATE
                    """, (rs, row) -> new StockBalance(rs.getBigDecimal("cantidad_fisica"),
                    rs.getBigDecimal("cantidad_reservada"), rs.getBigDecimal("cantidad_bloqueada"),
                    rs.getLong("version")), reservation.productId(), reservation.warehouseId());
            if (stock.reserved().compareTo(remaining) < 0) {
                throw new SaleInventory.InventoryConflict("El inventario reservado no coincide con la reserva pendiente");
            }
            BigDecimal reserved = stock.reserved().subtract(remaining);
            BigDecimal available = stock.physical().subtract(reserved).subtract(stock.blocked());
            jdbc.update("""
                    UPDATE dimension_tech.inventario_existencias
                       SET cantidad_reservada = ?, cantidad_disponible = ?,
                           actualizado_en = now(), version = version + 1
                     WHERE producto_id = ? AND deposito_id = ? AND version = ?
                    """, reserved, available, reservation.productId(), reservation.warehouseId(), stock.version());
            SaleInventory.release(jdbc, reservation.locationId(), reservation.productId(),
                    reservation.warehouseId(), remaining, reservation.floorQuantity());
            jdbc.update("""
                    UPDATE dimension_tech.inventario_reservas
                       SET estado = 'liberada', liberada_en = now(),
                           motivo_liberacion = 'Orden Point cancelada/rechazada/vencida'
                     WHERE id = ? AND estado = 'activa'
                    """, reservation.id());
        }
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

    private record StockReservation(UUID id, UUID productId, UUID warehouseId, BigDecimal quantity,
            UUID saleDetailId, BigDecimal unitCost, String costCurrency, UUID locationId, BigDecimal floorQuantity) {}
    private record StockBalance(BigDecimal physical, BigDecimal reserved, BigDecimal blocked, long version) {}

    private record Payment(UUID id, String state, String provider, String environment,
            String accountReference, String internalReference, BigDecimal amount, String currency,
            UUID paymentMethodId, UUID treasuryAccountId, UUID saleId, UUID cashSessionId,
            UUID terminalOperationId, UUID createdBy, String providerOrderId, String terminalId,
            BigDecimal terminalAmount, String terminalCurrency, String saleNumber,
            BigDecimal saleTotal, String saleCurrency, UUID cashBoxId, UUID documentId) {}
}
