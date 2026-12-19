package ar.com.dimensiontech.gestion.purchases;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PurchaseService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public PurchaseService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional
    public PurchaseOrder create(SessionUser actor, CreatePurchase command) {
        if (command == null || command.supplierId() == null || command.branchId() == null
                || blank(command.currency()) || command.lines() == null || command.lines().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Proveedor, sucursal, moneda y renglones son obligatorios");
        }
        auth.requirePermission(actor, "compras.crear", command.branchId());
        if (command.purchaseRequestId() != null) {
            validateSparePartPurchaseRequest(command);
        }
        ensureCount("SELECT count(*) FROM dimension_tech.proveedores WHERE id = ? AND upper(estado) = 'ACTIVO'",
                command.supplierId(), "Proveedor inexistente o inactivo");
        ensureCount("SELECT count(*) FROM dimension_tech.sucursales WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')",
                command.branchId(), "Sucursal inexistente o inactiva");
        String currency = command.currency().trim().toUpperCase(java.util.Locale.ROOT);
        if (currency.length() != 3) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La moneda debe usar código ISO de tres letras");

        UUID orderId = UUID.randomUUID();
        String number = "OC-" + orderId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        BigDecimal subtotal = BigDecimal.ZERO.setScale(2);
        List<PurchaseLine> lines = new ArrayList<>();
        for (PurchaseLineInput input : command.lines()) {
            if (input == null || input.productId() == null || input.quantity() == null
                    || input.quantity().signum() <= 0 || input.quantity().scale() > 4
                    || input.unitCost() == null || input.unitCost().signum() < 0 || input.unitCost().scale() > 2) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada renglón requiere producto, cantidad positiva y costo unitario no negativo");
            }
            List<ProductForPurchase> productRows = jdbc.query("""
                    SELECT nombre, controla_stock FROM dimension_tech.productos
                     WHERE id = ? AND upper(estado) = 'ACTIVO'
                    """, (rs, row) -> new ProductForPurchase(rs.getString("nombre"),
                    rs.getBoolean("controla_stock")), input.productId());
            if (productRows.isEmpty() || !productRows.get(0).controlsStock()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El producto no existe, está inactivo o no controla stock");
            }
            String productName = productRows.get(0).name();
            BigDecimal lineTotal = input.quantity().multiply(input.unitCost()).setScale(2, RoundingMode.HALF_UP);
            lines.add(new PurchaseLine(input.productId(), productName, input.quantity(), input.unitCost(), lineTotal));
            subtotal = subtotal.add(lineTotal);
        }
        BigDecimal taxes = BigDecimal.ZERO.setScale(2);
        BigDecimal shipping = command.shipping() == null ? BigDecimal.ZERO.setScale(2) : command.shipping();
        if (shipping.scale() > 2) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El envío admite hasta 2 decimales");
        if (shipping.signum() < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El costo de envío no puede ser negativo");
        BigDecimal total = subtotal.add(taxes).add(shipping).setScale(2, RoundingMode.HALF_UP);
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes_compra
                    (id, numero_orden_compra, proveedor_id, sucursal_id, estado, moneda,
                     subtotal, impuestos, envio, total, fecha_emision, fecha_entrega_estimada,
                     observaciones, solicitud_compra_id)
                VALUES (?, ?, ?, ?, 'BORRADOR', ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, orderId, number, command.supplierId(), command.branchId(), currency,
                subtotal, taxes, shipping, total, Timestamp.from(now), command.expectedDelivery(),
                blankToNull(command.notes()), command.purchaseRequestId());
        for (PurchaseLine line : lines) {
            jdbc.update("""
                    INSERT INTO dimension_tech.ordenes_compra_detalles
                        (id, orden_compra_id, producto_id, descripcion_snapshot,
                         cantidad_pedida, cantidad_cancelada, costo_unitario,
                         descuento_unitario, impuesto_unitario, subtotal, moneda)
                    VALUES (?, ?, ?, ?, ?, 0, ?, 0, 0, ?, ?)
                    """, UUID.randomUUID(), orderId, line.productId(), line.description(),
                    line.quantity(), line.unitCost(), line.subtotal(), currency);
        }
        audit(actor.userId(), "ORDEN_COMPRA_CREADA", orderId);
        return getInternal(orderId);
    }

    private void validateSparePartPurchaseRequest(CreatePurchase command) {
        List<RequestPurchaseScope> rows = jdbc.query("""
                SELECT sc.sucursal_id, sc.estado, scd.producto_id, scd.cantidad_aprobada,
                       r.cantidad_faltante, r.deposito_id
                  FROM dimension_tech.solicitudes_compra sc
                  JOIN dimension_tech.solicitudes_compra_detalles scd ON scd.solicitud_compra_id = sc.id
                  JOIN dimension_tech.orden_repuestos r ON r.id = sc.orden_repuesto_id
                 WHERE sc.id = ? AND sc.orden_repuesto_id IS NOT NULL
                 FOR UPDATE OF r
                """, (rs, n) -> new RequestPurchaseScope(rs.getObject("sucursal_id", UUID.class),
                rs.getString("estado"), rs.getObject("producto_id", UUID.class),
                rs.getBigDecimal("cantidad_aprobada"), rs.getBigDecimal("cantidad_faltante"),
                rs.getObject("deposito_id", UUID.class)), command.purchaseRequestId());
        if (rows.size() != 1 || !"APROBADA".equalsIgnoreCase(rows.get(0).state())
                || !rows.get(0).branchId().equals(command.branchId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La solicitud de repuesto no está aprobada o no pertenece a esta sucursal");
        }
        RequestPurchaseScope request = rows.get(0);
        if (command.lines().size() != 1 || !command.lines().get(0).productId().equals(request.productId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La orden vinculada debe contener el producto de la solicitud aprobada");
        }
        BigDecimal alreadyOrdered = jdbc.queryForObject("""
                SELECT COALESCE(sum(d.cantidad_pedida - d.cantidad_cancelada - COALESCE((
                        SELECT sum(rd.cantidad_rechazada)
                          FROM dimension_tech.compras_recepciones_detalles rd
                         WHERE rd.orden_compra_detalle_id = d.id
                    ), 0)), 0)
                  FROM dimension_tech.ordenes_compra oc
                  JOIN dimension_tech.ordenes_compra_detalles d ON d.orden_compra_id = oc.id
                 WHERE oc.solicitud_compra_id = ? AND d.producto_id = ?
                """, BigDecimal.class, command.purchaseRequestId(), request.productId());
        BigDecimal authorizedRemaining = request.approvedQuantity().min(request.shortageQuantity());
        BigDecimal remaining = authorizedRemaining.subtract(alreadyOrdered == null ? BigDecimal.ZERO : alreadyOrdered);
        BigDecimal stockAvailable = jdbc.query("""
                SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ? FOR UPDATE
                """, (rs, n) -> rs.getBigDecimal(1), request.productId(), request.warehouseId())
                .stream().findFirst().orElse(BigDecimal.ZERO);
        if (stockAvailable.signum() > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Hay stock disponible para reservar. Reservalo en la orden antes de emitir la compra del faltante");
        }
        if (command.lines().get(0).quantity().compareTo(remaining) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cantidad supera el saldo aprobado disponible para comprar");
        }
    }

    @Transactional
    public PurchaseOrder approve(SessionUser actor, UUID purchaseOrderId) {
        PurchaseScope scope = loadPurchaseForUpdate(purchaseOrderId);
        auth.requirePermission(actor, "compras.aprobar", scope.branchId());
        if (!"BORRADOR".equals(scope.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se puede aprobar una orden en borrador");
        }
        jdbc.update("""
                UPDATE dimension_tech.ordenes_compra
                   SET estado = 'APROBADA', aprobada_por = ?, aprobada_en = now()
                 WHERE id = ?
                """, actor.userId(), purchaseOrderId);
        audit(actor.userId(), "ORDEN_COMPRA_APROBADA", purchaseOrderId);
        return getInternal(purchaseOrderId);
    }

    @Transactional
    public Receipt receivePartial(SessionUser actor, UUID purchaseOrderId, ReceiveCommand command) {
        if (command == null || command.warehouseId() == null || command.lines() == null || command.lines().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Depósito y renglones recibidos son obligatorios");
        }
        PurchaseScope scope = loadPurchaseForUpdate(purchaseOrderId);
        auth.requirePermission(actor, "compras.recibir", scope.branchId());
        String key = normalizeKey(command.idempotencyKey());
        String requestHash = payloadHash(command);
        lockIdempotencyKey(key);
        List<ReceiptHeader> existing = jdbc.query("""
                SELECT id, numero_recepcion, orden_compra_id, deposito_id, payload_hash
                  FROM dimension_tech.compras_recepciones WHERE idempotencia = ?
                """, (rs, row) -> new ReceiptHeader(rs.getObject("id", UUID.class),
                rs.getString("numero_recepcion"), rs.getObject("orden_compra_id", UUID.class),
                rs.getObject("deposito_id", UUID.class), rs.getString("payload_hash")), key);
        if (!existing.isEmpty()) {
            ReceiptHeader prior = existing.get(0);
            if (!prior.purchaseOrderId().equals(purchaseOrderId)
                    || !prior.warehouseId().equals(command.warehouseId())
                    || !requestHash.equals(prior.payloadHash())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave de idempotencia ya fue usada con otros datos");
            }
            return new Receipt(prior.id(), prior.number(), purchaseOrderId, scope.state());
        }
        if (!"APROBADA".equals(scope.state()) && !"PARCIAL".equals(scope.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La orden debe estar aprobada o parcialmente recibida");
        }
        ensureWarehouseBranch(command.warehouseId(), scope.branchId());
        UUID receiptId = UUID.randomUUID();
        String receiptNumber = "RC-" + receiptId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.compras_recepciones
                    (id, orden_compra_id, numero_recepcion, deposito_id, remito_proveedor,
                     recibido_por, estado, recibida_en, confirmada_en, observaciones,
                     idempotencia, payload_hash)
                VALUES (?, ?, ?, ?, ?, ?, 'CONFIRMADA', ?, ?, ?, ?, ?)
                """, receiptId, purchaseOrderId, receiptNumber, command.warehouseId(),
                blankToNull(command.supplierDeliveryNote()), actor.userId(),
                Timestamp.from(now), Timestamp.from(now), blankToNull(command.notes()), key, requestHash);

        for (ReceiveLineInput input : command.lines()) {
            if (input == null || input.purchaseLineId() == null || input.receivedQuantity() == null
                    || input.acceptedQuantity() == null || input.rejectedQuantity() == null
                    || input.receivedQuantity().signum() <= 0 || input.acceptedQuantity().signum() < 0
                    || input.rejectedQuantity().signum() < 0
                    || input.receivedQuantity().scale() > 4 || input.acceptedQuantity().scale() > 4
                    || input.rejectedQuantity().scale() > 4
                    || input.acceptedQuantity().add(input.rejectedQuantity()).compareTo(input.receivedQuantity()) != 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Las cantidades recibida, aceptada y rechazada deben ser válidas y cuadrar");
            }
            PurchaseLineRow line = loadPurchaseLineForUpdate(input.purchaseLineId(), purchaseOrderId);
            BigDecimal alreadyReceived = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(cantidad_recibida), 0)
                      FROM dimension_tech.compras_recepciones_detalles
                     WHERE orden_compra_detalle_id = ?
                    """, BigDecimal.class, input.purchaseLineId());
            BigDecimal remaining = line.ordered().subtract(line.cancelled()).subtract(alreadyReceived);
            if (input.receivedQuantity().compareTo(remaining) > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La cantidad recibida supera el saldo pendiente del renglón");
            }
            UUID receiptDetailId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.compras_recepciones_detalles
                        (id, recepcion_id, orden_compra_detalle_id, cantidad_esperada,
                         cantidad_recibida, cantidad_aceptada, cantidad_rechazada,
                         costo_unitario_snapshot, observaciones)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, receiptDetailId, receiptId, input.purchaseLineId(), remaining,
                    input.receivedQuantity(), input.acceptedQuantity(), input.rejectedQuantity(),
                    line.unitCost(), blankToNull(input.notes()));

            if (input.acceptedQuantity().signum() > 0) {
                addAcceptedStock(actor, command.warehouseId(), receiptDetailId, line,
                        input.acceptedQuantity(), scope.currency());
            }
        }

        Integer remainingLines = jdbc.queryForObject("""
                SELECT count(*)
                  FROM dimension_tech.ordenes_compra_detalles d
                 WHERE d.orden_compra_id = ?
                   AND d.cantidad_pedida - d.cantidad_cancelada >
                       COALESCE((SELECT SUM(rd.cantidad_recibida)
                                   FROM dimension_tech.compras_recepciones_detalles rd
                                  WHERE rd.orden_compra_detalle_id = d.id), 0)
                """, Integer.class, purchaseOrderId);
        String newState = remainingLines != null && remainingLines == 0 ? "RECIBIDA" : "PARCIAL";
        jdbc.update("UPDATE dimension_tech.ordenes_compra SET estado = ? WHERE id = ?", newState, purchaseOrderId);
        audit(actor.userId(), "RECEPCION_COMPRA_CONFIRMADA", receiptId);
        return new Receipt(receiptId, receiptNumber, purchaseOrderId, newState);
    }

    @Transactional(readOnly = true)
    public PurchaseOrder get(SessionUser actor, UUID purchaseOrderId) {
        PurchaseScope scope = loadPurchase(purchaseOrderId);
        auth.requirePermission(actor, "compras.ver", scope.branchId());
        return getInternal(purchaseOrderId);
    }

    private void addAcceptedStock(SessionUser actor, UUID warehouseId, UUID receiptDetailId,
                                  PurchaseLineRow line, BigDecimal quantity, String currency) {
        ensureCount("SELECT count(*) FROM dimension_tech.productos WHERE id = ? AND upper(estado) = 'ACTIVO' AND controla_stock = true",
                line.productId(), "El producto ya no está activo o no controla stock");
        lockInventoryPosition(line.productId(), warehouseId);
        ensureStockRow(line.productId(), warehouseId);
        Stock stock = loadStockForUpdate(line.productId(), warehouseId);
        BigDecimal physical = stock.physical().add(quantity);
        BigDecimal available = stock.available().add(quantity);
        int updated = jdbc.update("""
                UPDATE dimension_tech.inventario_existencias
                   SET cantidad_fisica = ?, cantidad_disponible = ?, actualizado_en = now(), version = version + 1
                 WHERE producto_id = ? AND deposito_id = ? AND version = ?
                """, physical, available, line.productId(), warehouseId, stock.version());
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "El stock cambió durante la recepción");
        UUID locationId = findActiveStorageLocation(line.productId(), warehouseId);
        if (locationId != null) updateLocationBalance(locationId, quantity);

        UUID movementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_movimientos
                    (id, producto_id, deposito_id, ubicacion_id, tipo_movimiento, cantidad, sentido,
                     costo_unitario_snapshot, moneda_costo, compra_recepcion_detalle_id,
                     referencia, confirmado_por, confirmado_en, idempotencia)
                VALUES (?, ?, ?, ?, 'recepcion_compra', ?, 'entrada', ?, ?, ?, ?, ?, now(), ?)
                """, movementId, line.productId(), warehouseId, locationId, quantity, line.unitCost(),
                currency, receiptDetailId, receiptDetailId.toString(), actor.userId(),
                "purchase-receipt-" + receiptDetailId);
        jdbc.update("""
                UPDATE dimension_tech.compras_recepciones_detalles
                   SET movimiento_stock_id = ?
                 WHERE id = ?
                """, movementId, receiptDetailId);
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
        int updated = jdbc.update("""
                UPDATE dimension_tech.inventario_ubicacion_existencias
                   SET cantidad_fisica = cantidad_fisica + ?,
                       cantidad_disponible = cantidad_disponible + ?,
                       actualizado_en = now(), version = version + 1
                 WHERE ubicacion_id = ? AND version = ?
                """, quantity, quantity, locationId, stock.version());
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El saldo del compartimiento cambió durante la recepción");
    }

    private String normalizeKey(String key) {
        if (blank(key) || key.trim().length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La clave de idempotencia es obligatoria (máximo 128 caracteres)");
        }
        return key.trim();
    }

    private String payloadHash(ReceiveCommand command) {
        for (ReceiveLineInput line : command.lines()) {
            if (line == null || line.purchaseLineId() == null || line.receivedQuantity() == null
                    || line.acceptedQuantity() == null || line.rejectedQuantity() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada renglón de recepción debe tener cantidades y referencia válidas");
            }
        }
        StringBuilder payload = new StringBuilder();
        payload.append(command.warehouseId()).append('|')
                .append(blankToNull(command.supplierDeliveryNote())).append('|')
                .append(blankToNull(command.notes()));
        command.lines().stream()
                .sorted(java.util.Comparator.comparing(line -> line.purchaseLineId().toString()))
                .forEach(line -> payload.append('|').append(line.purchaseLineId())
                        .append(':').append(line.receivedQuantity().stripTrailingZeros().toPlainString())
                        .append(':').append(line.acceptedQuantity().stripTrailingZeros().toPlainString())
                        .append(':').append(line.rejectedQuantity().stripTrailingZeros().toPlainString())
                        .append(':').append(blankToNull(line.notes())));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.toString().getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }

    private void lockIdempotencyKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key);
    }

    private void ensureStockRow(UUID productId, UUID warehouseId) {
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_existencias
                    (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, ?, 0, 0, 0, 0, now(), 0)
                ON CONFLICT (producto_id, deposito_id) DO NOTHING
                """, UUID.randomUUID(), productId, warehouseId);
    }

    private Stock loadStockForUpdate(UUID productId, UUID warehouseId) {
        return jdbc.queryForObject("""
                SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                       cantidad_disponible, version
                  FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ?
                 FOR UPDATE
                """, (rs, row) -> new Stock(rs.getBigDecimal("cantidad_fisica"),
                rs.getBigDecimal("cantidad_reservada"), rs.getBigDecimal("cantidad_bloqueada"),
                rs.getBigDecimal("cantidad_disponible"), rs.getLong("version")), productId, warehouseId);
    }

    private void ensureWarehouseBranch(UUID warehouseId, UUID branchId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.depositos
                 WHERE id = ? AND sucursal_id = ? AND activo = true
                """, Integer.class, warehouseId, branchId);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El depósito no pertenece a la sucursal o está inactivo");
    }

    public record Match(UUID id, String number, String supplier, String state) {}

    @Transactional(readOnly = true)
    public List<Match> search(SessionUser actor, UUID branchId, String query) {
        auth.requirePermission(actor, "compras.ver", branchId);
        return jdbc.query("""
                WITH ordenes AS (
                    SELECT oc.id, oc.numero_orden_compra, oc.estado, oc.fecha_emision,
                           coalesce(nullif(trim(o.nombre_fantasia), ''), o.razon_social,
                                    trim(pe.nombres || ' ' || pe.apellidos)) AS proveedor
                      FROM dimension_tech.ordenes_compra oc
                      JOIN dimension_tech.proveedores p ON p.id = oc.proveedor_id
                      LEFT JOIN dimension_tech.organizaciones o ON o.id = p.organizacion_id
                      LEFT JOIN dimension_tech.personas pe ON pe.id = p.persona_id
                     WHERE oc.sucursal_id = ?
                )
                SELECT id, numero_orden_compra, proveedor, estado FROM ordenes
                 WHERE strpos(lower(concat_ws(' ', numero_orden_compra, proveedor)), lower(?)) > 0
                 ORDER BY fecha_emision DESC, numero_orden_compra DESC LIMIT 50
                """, (rs, row) -> new Match(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getString(3), rs.getString(4)), branchId, query.trim());
    }

    private PurchaseScope loadPurchase(UUID id) {
        List<PurchaseScope> rows = jdbc.query("""
                SELECT proveedor_id, sucursal_id, estado, moneda
                  FROM dimension_tech.ordenes_compra WHERE id = ?
                """, (rs, row) -> new PurchaseScope(rs.getObject("proveedor_id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getString("estado"), rs.getString("moneda").trim()), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden de compra no encontrada");
        return rows.get(0);
    }

    private PurchaseScope loadPurchaseForUpdate(UUID id) {
        List<PurchaseScope> rows = jdbc.query("""
                SELECT proveedor_id, sucursal_id, estado, moneda
                  FROM dimension_tech.ordenes_compra WHERE id = ? FOR UPDATE
                """, (rs, row) -> new PurchaseScope(rs.getObject("proveedor_id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getString("estado"), rs.getString("moneda").trim()), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden de compra no encontrada");
        return rows.get(0);
    }

    private PurchaseLineRow loadPurchaseLineForUpdate(UUID lineId, UUID orderId) {
        List<PurchaseLineRow> rows = jdbc.query("""
                SELECT id, producto_id, descripcion_snapshot, cantidad_pedida,
                       cantidad_cancelada, costo_unitario
                  FROM dimension_tech.ordenes_compra_detalles
                 WHERE id = ? AND orden_compra_id = ? FOR UPDATE
                """, (rs, row) -> new PurchaseLineRow(rs.getObject("id", UUID.class),
                rs.getObject("producto_id", UUID.class), rs.getString("descripcion_snapshot"),
                rs.getBigDecimal("cantidad_pedida"), rs.getBigDecimal("cantidad_cancelada"),
                rs.getBigDecimal("costo_unitario")), lineId, orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El renglón no pertenece a esta orden de compra");
        return rows.get(0);
    }

    private PurchaseOrder getInternal(UUID id) {
        PurchaseScope scope = loadPurchase(id);
        List<PurchaseLineView> lines = jdbc.query("""
                SELECT id, producto_id, descripcion_snapshot, cantidad_pedida,
                       cantidad_cancelada, costo_unitario, subtotal
                  FROM dimension_tech.ordenes_compra_detalles
                 WHERE orden_compra_id = ? ORDER BY id
                """, (rs, row) -> new PurchaseLineView(rs.getObject("id", UUID.class),
                rs.getObject("producto_id", UUID.class), rs.getString("descripcion_snapshot"),
                rs.getBigDecimal("cantidad_pedida"), rs.getBigDecimal("cantidad_cancelada"),
                rs.getBigDecimal("costo_unitario"), rs.getBigDecimal("subtotal")), id);
        return jdbc.queryForObject("""
                SELECT id, numero_orden_compra, subtotal, impuestos, envio, total
                  FROM dimension_tech.ordenes_compra WHERE id = ?
                """, (rs, row) -> new PurchaseOrder(rs.getObject("id", UUID.class),
                rs.getString("numero_orden_compra"), scope.supplierId(), scope.branchId(),
                scope.state(), scope.currency(), rs.getBigDecimal("subtotal"),
                rs.getBigDecimal("impuestos"), rs.getBigDecimal("envio"), rs.getBigDecimal("total"), lines), id);
    }

    private void ensureCount(String sql, UUID id, String message) {
        Integer count = jdbc.queryForObject(sql, Integer.class, id);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private void audit(UUID actor, String action, UUID entityId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'COMPRAS', 'ordenes_compra', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, entityId);
    }
    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }

    private record PurchaseScope(UUID supplierId, UUID branchId, String state, String currency) {}
    private record RequestPurchaseScope(UUID branchId, String state, UUID productId,
            BigDecimal approvedQuantity, BigDecimal shortageQuantity, UUID warehouseId) {}
    private record ProductForPurchase(String name, boolean controlsStock) {}
    private record ReceiptHeader(UUID id, String number, UUID purchaseOrderId, UUID warehouseId, String payloadHash) {}
    private record PurchaseLine(UUID productId, String description, BigDecimal quantity,
                                BigDecimal unitCost, BigDecimal subtotal) {}
    private record PurchaseLineRow(UUID id, UUID productId, String description, BigDecimal ordered,
                                   BigDecimal cancelled, BigDecimal unitCost) {}
    private record Stock(BigDecimal physical, BigDecimal reserved, BigDecimal blocked,
                         BigDecimal available, long version) {}
    public record PurchaseLineInput(UUID productId, BigDecimal quantity, BigDecimal unitCost) {}
    public record CreatePurchase(UUID supplierId, UUID branchId, String currency,
                                 BigDecimal shipping, java.time.LocalDate expectedDelivery,
                                 String notes, List<PurchaseLineInput> lines, UUID purchaseRequestId) {
        public CreatePurchase(UUID supplierId, UUID branchId, String currency,
                              BigDecimal shipping, java.time.LocalDate expectedDelivery,
                              String notes, List<PurchaseLineInput> lines) {
            this(supplierId, branchId, currency, shipping, expectedDelivery, notes, lines, null);
        }
    }
    public record PurchaseLineView(UUID id, UUID productId, String description, BigDecimal ordered,
                                   BigDecimal cancelled, BigDecimal unitCost, BigDecimal subtotal) {}
    public record PurchaseOrder(UUID id, String number, UUID supplierId, UUID branchId,
                                String state, String currency, BigDecimal subtotal, BigDecimal taxes,
                                BigDecimal shipping, BigDecimal total, List<PurchaseLineView> lines) {}
    public record ReceiveLineInput(UUID purchaseLineId, BigDecimal receivedQuantity,
                                   BigDecimal acceptedQuantity, BigDecimal rejectedQuantity, String notes) {}
    public record ReceiveCommand(UUID warehouseId, String supplierDeliveryNote,
                                 String notes, String idempotencyKey, List<ReceiveLineInput> lines) {}
    public record Receipt(UUID id, String number, UUID purchaseOrderId, String purchaseOrderState) {}
}
