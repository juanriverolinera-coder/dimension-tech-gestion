package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.inventory.InventoryService;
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

@Service
public class SparePartService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final InventoryService inventory;

    public SparePartService(JdbcTemplate jdbc, AuthService auth, InventoryService inventory) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.inventory = inventory;
    }

    @Transactional(readOnly = true)
    public SparePartCatalog catalog(SessionUser actor, UUID orderId) {
        OrderScope order = orderScope(orderId);
        requireOrderView(actor, order.branchId());
        List<ProductOption> products = jdbc.query("""
                SELECT id, sku, nombre FROM dimension_tech.productos
                 WHERE upper(estado) = 'ACTIVO' AND controla_stock = true
                   AND (sucursal_id IS NULL OR sucursal_id = ?)
                 ORDER BY nombre, sku
                """, (rs, n) -> new ProductOption(rs.getObject("id", UUID.class),
                rs.getString("sku"), rs.getString("nombre")), order.branchId());
        List<WarehouseOption> warehouses = jdbc.query("""
                SELECT id, codigo, nombre FROM dimension_tech.depositos
                 WHERE sucursal_id = ? AND activo = true
                 ORDER BY nombre, codigo
                """, (rs, n) -> new WarehouseOption(rs.getObject("id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre")), order.branchId());
        return new SparePartCatalog(products, warehouses);
    }

    @Transactional(readOnly = true)
    public List<PurchaseRequestView> pendingPurchaseRequests(SessionUser actor, UUID branchId) {
        auth.requirePermission(actor, "compras.aprobar", branchId);
        return jdbc.query("""
                SELECT sc.id AS request_id, sc.numero_solicitud, r.id AS requirement_id,
                       o.numero_orden, p.sku, p.nombre AS product_name,
                       scd.cantidad_solicitada, sc.motivo, r.origen, sc.creado_en
                  FROM dimension_tech.solicitudes_compra sc
                  JOIN dimension_tech.orden_repuestos r ON r.id = sc.orden_repuesto_id
                  JOIN dimension_tech.ordenes o ON o.id = r.orden_id
                  JOIN dimension_tech.solicitudes_compra_detalles scd ON scd.solicitud_compra_id = sc.id
                  JOIN dimension_tech.productos p ON p.id = scd.producto_id
                 WHERE sc.sucursal_id = ? AND sc.estado = 'PENDIENTE'
                 ORDER BY sc.creado_en, sc.numero_solicitud
                """, (rs, n) -> new PurchaseRequestView(
                rs.getObject("request_id", UUID.class), rs.getString("numero_solicitud"),
                rs.getObject("requirement_id", UUID.class), rs.getString("numero_orden"),
                rs.getString("sku"), rs.getString("product_name"),
                rs.getBigDecimal("cantidad_solicitada"), rs.getString("motivo"),
                rs.getString("origen"), rs.getTimestamp("creado_en").toInstant()), branchId);
    }

    @Transactional(readOnly = true)
    public List<ApprovedPurchaseRequest> approvedPurchaseRequests(SessionUser actor, UUID branchId) {
        auth.requirePermission(actor, "compras.crear", branchId);
        return jdbc.query("""
                SELECT sc.id AS request_id, sc.numero_solicitud, r.orden_id, o.numero_orden,
                       p.id AS product_id, p.sku, p.nombre AS product_name,
                       LEAST(scd.cantidad_aprobada, r.cantidad_faltante) -
                         COALESCE((SELECT sum(ocd.cantidad_pedida - ocd.cantidad_cancelada - COALESCE((
                                        SELECT sum(rd.cantidad_rechazada)
                                          FROM dimension_tech.compras_recepciones_detalles rd
                                         WHERE rd.orden_compra_detalle_id = ocd.id
                                    ), 0))
                                     FROM dimension_tech.ordenes_compra oc
                                     JOIN dimension_tech.ordenes_compra_detalles ocd ON ocd.orden_compra_id = oc.id
                                    WHERE oc.solicitud_compra_id = sc.id AND ocd.producto_id = p.id), 0)
                         AS remaining_quantity
                  FROM dimension_tech.solicitudes_compra sc
                  JOIN dimension_tech.orden_repuestos r ON r.id = sc.orden_repuesto_id
                  JOIN dimension_tech.ordenes o ON o.id = r.orden_id
                  JOIN dimension_tech.solicitudes_compra_detalles scd ON scd.solicitud_compra_id = sc.id
                  JOIN dimension_tech.productos p ON p.id = scd.producto_id
                 WHERE sc.sucursal_id = ? AND sc.estado = 'APROBADA'
                   AND upper(p.estado) = 'ACTIVO'
                   AND LEAST(scd.cantidad_aprobada, r.cantidad_faltante) > COALESCE(
                       (SELECT sum(ocd.cantidad_pedida - ocd.cantidad_cancelada - COALESCE((
                                        SELECT sum(rd.cantidad_rechazada)
                                          FROM dimension_tech.compras_recepciones_detalles rd
                                         WHERE rd.orden_compra_detalle_id = ocd.id
                                    ), 0))
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles ocd ON ocd.orden_compra_id = oc.id
                         WHERE oc.solicitud_compra_id = sc.id AND ocd.producto_id = p.id), 0)
                 ORDER BY sc.creado_en, p.nombre
                """, (rs, n) -> new ApprovedPurchaseRequest(
                rs.getObject("request_id", UUID.class), rs.getString("numero_solicitud"),
                rs.getObject("orden_id", UUID.class), rs.getString("numero_orden"),
                rs.getObject("product_id", UUID.class), rs.getString("sku"),
                rs.getString("product_name"), rs.getBigDecimal("remaining_quantity")), branchId);
    }

    @Transactional(readOnly = true)
    public List<SparePartRequirement> list(SessionUser actor, UUID orderId) {
        OrderScope order = orderScope(orderId);
        requireOrderView(actor, order.branchId());
        return jdbc.query("""
                SELECT r.id, r.orden_id, r.producto_id, p.sku, p.nombre AS producto_nombre,
                       r.deposito_id, d.nombre AS deposito_nombre, r.intervencion_id,
                       r.cantidad_requerida, r.cantidad_disponible_snapshot,
                       r.cantidad_reservada, r.cantidad_retirada_pendiente,
                       r.cantidad_consumida, r.cantidad_cancelada, r.cantidad_faltante, r.origen, r.estado,
                       r.solicitud_compra_id, sc.estado AS solicitud_estado, sc.motivo_rechazo,
                       COALESCE(scd.cantidad_aprobada, 0) AS cantidad_aprobada,
                       (SELECT string_agg(oc.numero_orden_compra || ' · ' || oc.estado, ', ' ORDER BY oc.fecha_emision)
                          FROM dimension_tech.ordenes_compra oc
                         WHERE oc.solicitud_compra_id = sc.id) AS ordenes_compra,
                       (SELECT COALESCE(sum(od.cantidad_pedida - od.cantidad_cancelada), 0)
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles od ON od.orden_compra_id = oc.id
                         WHERE oc.solicitud_compra_id = sc.id AND od.producto_id = r.producto_id) AS cantidad_comprada,
                       (SELECT COALESCE(sum(rd.cantidad_recibida), 0)
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles od ON od.orden_compra_id = oc.id
                          JOIN dimension_tech.compras_recepciones_detalles rd ON rd.orden_compra_detalle_id = od.id
                         WHERE oc.solicitud_compra_id = sc.id AND od.producto_id = r.producto_id) AS cantidad_recibida,
                       (SELECT COALESCE(sum(rd.cantidad_aceptada), 0)
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles od ON od.orden_compra_id = oc.id
                          JOIN dimension_tech.compras_recepciones_detalles rd ON rd.orden_compra_detalle_id = od.id
                         WHERE oc.solicitud_compra_id = sc.id AND od.producto_id = r.producto_id) AS cantidad_aceptada,
                       r.creado_por, r.creado_en
                  FROM dimension_tech.orden_repuestos r
                  JOIN dimension_tech.productos p ON p.id = r.producto_id
                  JOIN dimension_tech.depositos d ON d.id = r.deposito_id
                  LEFT JOIN dimension_tech.solicitudes_compra sc ON sc.id = r.solicitud_compra_id
                  LEFT JOIN dimension_tech.solicitudes_compra_detalles scd
                    ON scd.solicitud_compra_id = sc.id AND scd.producto_id = r.producto_id
                 WHERE r.orden_id = ?
                 ORDER BY r.creado_en, p.nombre
                """, (rs, n) -> new SparePartRequirement(
                rs.getObject("id", UUID.class), rs.getObject("orden_id", UUID.class),
                rs.getObject("producto_id", UUID.class), rs.getString("sku"),
                rs.getString("producto_nombre"), rs.getObject("deposito_id", UUID.class),
                rs.getString("deposito_nombre"), rs.getObject("intervencion_id", UUID.class),
                rs.getBigDecimal("cantidad_requerida"), rs.getBigDecimal("cantidad_disponible_snapshot"),
                rs.getBigDecimal("cantidad_reservada"), rs.getBigDecimal("cantidad_retirada_pendiente"),
                rs.getBigDecimal("cantidad_consumida"), rs.getBigDecimal("cantidad_cancelada"),
                rs.getBigDecimal("cantidad_faltante"), rs.getString("origen"), rs.getString("estado"),
                rs.getObject("solicitud_compra_id", UUID.class), rs.getString("solicitud_estado"), rs.getString("motivo_rechazo"),
                rs.getBigDecimal("cantidad_aprobada"), rs.getString("ordenes_compra"), rs.getBigDecimal("cantidad_comprada"),
                rs.getBigDecimal("cantidad_recibida"), rs.getBigDecimal("cantidad_aceptada"),
                rs.getObject("creado_por", UUID.class), rs.getTimestamp("creado_en").toInstant()), orderId);
    }

    @Transactional
    public SparePartRequirement create(SessionUser actor, UUID orderId, CreateSparePart command) {
        if (command == null || command.productId() == null || command.warehouseId() == null
                || command.quantity() == null || command.quantity().signum() <= 0
                || command.quantity().scale() > 4 || blank(command.origin())
                || blank(command.idempotencyKey()) || command.idempotencyKey().length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Producto, depósito, cantidad positiva, origen y clave de idempotencia son obligatorios");
        }
        OrderScope order = orderScopeForUpdate(orderId);
        requireOrderView(actor, order.branchId());
        String origin = command.origin().trim().toUpperCase(java.util.Locale.ROOT);
        if ("RECEPCION".equals(origin)) auth.requirePermission(actor, "ordenes.crear", order.branchId());
        else if ("TALLER".equals(origin)) auth.requirePermission(actor, "intervenciones.crear", order.branchId());
        else throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El origen debe ser RECEPCION o TALLER");

        List<SparePartRequirement> prior = findByIdempotency(command.idempotencyKey().trim());
        if (!prior.isEmpty()) {
            SparePartRequirement item = prior.get(0);
            if (!item.orderId().equals(orderId) || !item.productId().equals(command.productId())
                    || item.requiredQuantity().compareTo(command.quantity()) != 0
                    || !item.warehouseId().equals(command.warehouseId())
                    || !item.origin().equals(origin)
                    || !java.util.Objects.equals(item.interventionId(), command.interventionId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La clave de idempotencia ya fue utilizada con otros datos");
            }
            return item;
        }

        ensureCount("""
                SELECT count(*) FROM dimension_tech.productos
                 WHERE id = ? AND upper(estado) = 'ACTIVO' AND controla_stock = true
                """, command.productId(), "El producto no existe, está inactivo o no controla stock");
        ensureCount("""
                SELECT count(*) FROM dimension_tech.depositos
                 WHERE id = ? AND sucursal_id = ? AND activo = true
                """, command.warehouseId(), order.branchId(),
                "El depósito no pertenece a la sucursal o está inactivo");
        if (command.interventionId() != null) {
            ensureCount("""
                    SELECT count(*) FROM dimension_tech.orden_intervenciones
                     WHERE id = ? AND orden_id = ?
                       AND upper(estado) NOT IN ('COMPLETADA', 'CANCELADA')
                    """, command.interventionId(), orderId,
                    "La intervención no pertenece a la orden seleccionada");
        }

        UUID requirementId = UUID.randomUUID();
        String reservationKey = "need-" + requirementId;
        lockIdempotencyKey(reservationKey);
        lockInventoryPosition(command.productId(), command.warehouseId());
        BigDecimal available = jdbc.query("""
                SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ? FOR UPDATE
                """, (rs, n) -> rs.getBigDecimal(1), command.productId(), command.warehouseId())
                .stream().findFirst().orElse(BigDecimal.ZERO);
        BigDecimal reserveQuantity = available.min(command.quantity());
        BigDecimal shortage = command.quantity().subtract(reserveQuantity);
        Instant now = Instant.now();
        String initialState = shortage.signum() == 0 ? "RESERVADO" : "COMPRA_PENDIENTE";
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_repuestos
                        (id, orden_id, sucursal_id, producto_id, deposito_id, intervencion_id,
                         cantidad_requerida, cantidad_disponible_snapshot, cantidad_reservada,
                         cantidad_faltante, origen, estado, idempotency_key, creado_por,
                         creado_en, actualizado_en)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, requirementId, orderId, order.branchId(), command.productId(),
                    command.warehouseId(), command.interventionId(), command.quantity(),
                    available, reserveQuantity, shortage, origin, initialState, command.idempotencyKey().trim(),
                    actor.userId(), Timestamp.from(now), Timestamp.from(now));
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Este repuesto ya tiene un requerimiento registrado en la orden");
        }

        if (reserveQuantity.signum() > 0) {
            InventoryService.Reservation reservation = inventory.reserve(actor,
                    new InventoryService.ReserveCommand(command.productId(), command.warehouseId(),
                            orderId, command.interventionId(), reserveQuantity, null,
                            reservationKey));
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_repuestos_reservas
                        (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
                    VALUES (?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), requirementId, reservation.id(),
                    reserveQuantity, Timestamp.from(now));
            jdbc.update("""
                    UPDATE dimension_tech.orden_repuestos
                       SET cantidad_reservada = ?, actualizado_en = ?
                     WHERE id = ?
                    """, reserveQuantity, Timestamp.from(now), requirementId);
        }

        UUID purchaseRequestId = null;
        if (shortage.signum() > 0) {
            purchaseRequestId = UUID.randomUUID();
            String requestNumber = "SC-" + purchaseRequestId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
            jdbc.update("""
                    INSERT INTO dimension_tech.solicitudes_compra
                        (id, numero_solicitud, sucursal_id, solicitante_id, estado,
                         prioridad, motivo, fecha_necesidad, orden_repuesto_id, creado_en)
                    VALUES (?, ?, ?, ?, 'PENDIENTE', 'NORMAL', ?, CURRENT_DATE, ?, ?)
                    """, purchaseRequestId, requestNumber, order.branchId(), actor.userId(),
                    "Faltante de repuesto para orden " + order.number(), requirementId, Timestamp.from(now));
            jdbc.update("""
                    INSERT INTO dimension_tech.solicitudes_compra_detalles
                        (id, solicitud_compra_id, producto_id, cantidad_solicitada, cantidad_aprobada, observaciones)
                    VALUES (?, ?, ?, ?, NULL, ?)
                    """, UUID.randomUUID(), purchaseRequestId, command.productId(), shortage,
                    "Requerimiento " + requirementId + " · Orden " + order.number());
            jdbc.update("UPDATE dimension_tech.orden_repuestos SET solicitud_compra_id = ? WHERE id = ?",
                    purchaseRequestId, requirementId);
        }
        audit(actor.userId(), requirementId, "REQUERIMIENTO_CREADO", null, initialState,
                command.quantity(), "Origen: " + origin);
        return list(actor, orderId).stream().filter(x -> x.id().equals(requirementId)).findFirst()
                .orElseThrow(() -> new IllegalStateException("No se pudo recuperar el requerimiento creado"));
    }

    @Transactional
    public SparePartRequirement reserveAvailable(SessionUser actor, UUID requirementId) {
        UUID orderId = jdbc.query("""
                SELECT orden_id FROM dimension_tech.orden_repuestos WHERE id = ?
                """, (rs, n) -> rs.getObject(1, UUID.class), requirementId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Requerimiento de repuesto no encontrado"));
        // Mantener el orden de bloqueo compartido: orden -> requerimiento -> inventario.
        OrderScope order = orderScopeForUpdate(orderId);
        SparePartRequirement current = loadRequirementForUpdate(requirementId);
        if (!current.orderId().equals(orderId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El requerimiento cambió de orden durante la operación");
        }
        auth.requirePermission(actor, "inventario.reservar", order.branchId());
        if (current.shortageQuantity().signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El requerimiento ya está cubierto");
        }
        String reservationKey = "need-refill-" + UUID.randomUUID();
        lockIdempotencyKey(reservationKey);
        lockInventoryPosition(current.productId(), current.warehouseId());
        BigDecimal available = jdbc.query("""
                SELECT cantidad_disponible FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ? FOR UPDATE
                """, (rs, n) -> rs.getBigDecimal(1), current.productId(), current.warehouseId())
                .stream().findFirst().orElse(BigDecimal.ZERO);
        BigDecimal toReserve = available.min(current.shortageQuantity());
        if (toReserve.signum() <= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No hay stock disponible para reservar");
        }
        InventoryService.Reservation reservation = inventory.reserve(actor,
                new InventoryService.ReserveCommand(current.productId(), current.warehouseId(),
                        current.orderId(), current.interventionId(), toReserve, null,
                        reservationKey));
        BigDecimal reservedTotal = current.reservedQuantity().add(toReserve);
        BigDecimal shortage = current.shortageQuantity().subtract(toReserve);
        String nextState = shortage.signum() == 0 ? "CUBIERTO" : "COMPRA_PENDIENTE";
        jdbc.update("""
                INSERT INTO dimension_tech.orden_repuestos_reservas
                    (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
                VALUES (?, ?, ?, ?, now())
                """, UUID.randomUUID(), requirementId, reservation.id(), toReserve);
        jdbc.update("""
                UPDATE dimension_tech.orden_repuestos
                   SET cantidad_reservada = ?, cantidad_faltante = ?, estado = ?, actualizado_en = now()
                 WHERE id = ?
                """, reservedTotal, shortage, nextState, requirementId);
        if (current.purchaseRequestId() == null && shortage.signum() > 0) {
            UUID purchaseRequestId = UUID.randomUUID();
            String requestNumber = "SC-" + purchaseRequestId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
            Instant now = Instant.now();
            jdbc.update("""
                    INSERT INTO dimension_tech.solicitudes_compra
                        (id, numero_solicitud, sucursal_id, solicitante_id, estado,
                         prioridad, motivo, fecha_necesidad, orden_repuesto_id, creado_en)
                    VALUES (?, ?, ?, ?, 'PENDIENTE', 'NORMAL', ?, CURRENT_DATE, ?, ?)
                    """, purchaseRequestId, requestNumber, order.branchId(), actor.userId(),
                    "Faltante de repuesto para orden " + order.number(), requirementId, Timestamp.from(now));
            jdbc.update("""
                    INSERT INTO dimension_tech.solicitudes_compra_detalles
                        (id, solicitud_compra_id, producto_id, cantidad_solicitada,
                         cantidad_aprobada, observaciones)
                    VALUES (?, ?, ?, ?, NULL, ?)
                    """, UUID.randomUUID(), purchaseRequestId, current.productId(), shortage,
                    "Reposición del faltante después de reservar stock disponible · Orden " + order.number());
            jdbc.update("""
                    UPDATE dimension_tech.orden_repuestos
                       SET solicitud_compra_id = ?
                     WHERE id = ?
                    """, purchaseRequestId, requirementId);
        } else if (current.purchaseRequestId() != null) {
            if ("RECHAZADA".equalsIgnoreCase(current.purchaseRequestState()) && shortage.signum() > 0) {
                jdbc.update("""
                        UPDATE dimension_tech.solicitudes_compra
                           SET estado = 'PENDIENTE', aprobada_por = NULL, aprobada_en = NULL,
                               motivo_rechazo = NULL
                         WHERE id = ?
                        """, current.purchaseRequestId());
                jdbc.update("""
                        UPDATE dimension_tech.solicitudes_compra_detalles
                           SET cantidad_solicitada = ?, cantidad_aprobada = NULL
                         WHERE solicitud_compra_id = ? AND producto_id = ?
                        """, shortage, current.purchaseRequestId(), current.productId());
            } else {
                Integer linkedPurchaseOrders = jdbc.queryForObject("""
                        SELECT count(*) FROM dimension_tech.ordenes_compra
                         WHERE solicitud_compra_id = ?
                        """, Integer.class, current.purchaseRequestId());
                if (linkedPurchaseOrders == null || linkedPurchaseOrders == 0) {
                    if (shortage.signum() == 0) {
                        jdbc.update("UPDATE dimension_tech.solicitudes_compra SET estado = 'CUBIERTA' WHERE id = ?",
                                current.purchaseRequestId());
                    } else {
                        jdbc.update("""
                                UPDATE dimension_tech.solicitudes_compra_detalles
                                   SET cantidad_solicitada = ?, cantidad_aprobada =
                                       CASE WHEN cantidad_aprobada IS NULL THEN NULL ELSE LEAST(cantidad_aprobada, ?) END
                                 WHERE solicitud_compra_id = ? AND producto_id = ?
                                """, shortage, shortage, current.purchaseRequestId(), current.productId());
                    }
                }
            }
        }
        audit(actor.userId(), requirementId, "STOCK_DISPONIBLE_RESERVADO", current.state(), nextState,
                toReserve, "Reserva adicional de stock disponible");
        return list(actor, current.orderId()).stream().filter(x -> x.id().equals(requirementId))
                .findFirst().orElseThrow();
    }

    @Transactional
    public SparePartRequirement decidePurchase(SessionUser actor, UUID requirementId,
                                                PurchaseDecision decision) {
        if (decision == null || decision.approved() == null
                || (!decision.approved() && blank(decision.reason()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La decisión es obligatoria y el rechazo requiere motivo");
        }
        SparePartRequirement current = loadRequirementForUpdate(requirementId);
        OrderScope order = orderScope(current.orderId());
        auth.requirePermission(actor, "compras.aprobar", order.branchId());
        if (current.purchaseRequestId() == null || current.purchaseRequestState() == null
                || !"PENDIENTE".equalsIgnoreCase(current.purchaseRequestState())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El requerimiento no tiene una solicitud de compra pendiente");
        }
        String next = Boolean.TRUE.equals(decision.approved()) ? "COMPRA_APROBADA" : "COMPRA_RECHAZADA";
        String requestState = Boolean.TRUE.equals(decision.approved()) ? "APROBADA" : "RECHAZADA";
        BigDecimal approvedQuantity = Boolean.TRUE.equals(decision.approved())
                ? current.shortageQuantity() : BigDecimal.ZERO;
        jdbc.update("""
                UPDATE dimension_tech.solicitudes_compra
                   SET estado = ?, aprobada_por = ?, aprobada_en = now(), motivo_rechazo = ?
                 WHERE id = ? AND estado = 'PENDIENTE'
                """, requestState, actor.userId(), Boolean.TRUE.equals(decision.approved()) ? null : decision.reason().trim(), current.purchaseRequestId());
        jdbc.update("""
                UPDATE dimension_tech.solicitudes_compra_detalles
                   SET cantidad_aprobada = ?
                 WHERE solicitud_compra_id = ? AND producto_id = ?
                """, approvedQuantity, current.purchaseRequestId(), current.productId());
        jdbc.update("UPDATE dimension_tech.orden_repuestos SET estado = ?, actualizado_en = now() WHERE id = ?",
                next, requirementId);
        audit(actor.userId(), requirementId, Boolean.TRUE.equals(decision.approved())
                ? "COMPRA_APROBADA" : "COMPRA_RECHAZADA", current.state(), next,
                approvedQuantity, decision.reason());
        return list(actor, current.orderId()).stream().filter(x -> x.id().equals(requirementId))
                .findFirst().orElseThrow();
    }

    private List<SparePartRequirement> findByIdempotency(String key) {
        List<UUID> ids = jdbc.query("SELECT id FROM dimension_tech.orden_repuestos WHERE idempotency_key = ?",
                (rs, n) -> rs.getObject(1, UUID.class), key);
        if (ids.isEmpty()) return List.of();
        return listInternal(ids.get(0));
    }

    private List<SparePartRequirement> listInternal(UUID requirementId) {
        return jdbc.query("""
                SELECT r.id, r.orden_id, r.producto_id, p.sku, p.nombre AS producto_nombre,
                       r.deposito_id, d.nombre AS deposito_nombre, r.intervencion_id,
                       r.cantidad_requerida, r.cantidad_disponible_snapshot,
                       r.cantidad_reservada, r.cantidad_retirada_pendiente, r.cantidad_consumida,
                       r.cantidad_cancelada, r.cantidad_faltante, r.origen, r.estado,
                       r.solicitud_compra_id, sc.estado AS solicitud_estado, sc.motivo_rechazo,
                       COALESCE(scd.cantidad_aprobada, 0) AS cantidad_aprobada,
                       (SELECT string_agg(oc.numero_orden_compra || ' · ' || oc.estado, ', ' ORDER BY oc.fecha_emision)
                          FROM dimension_tech.ordenes_compra oc
                         WHERE oc.solicitud_compra_id = sc.id) AS ordenes_compra,
                       (SELECT COALESCE(sum(od.cantidad_pedida - od.cantidad_cancelada), 0)
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles od ON od.orden_compra_id = oc.id
                         WHERE oc.solicitud_compra_id = sc.id AND od.producto_id = r.producto_id) AS cantidad_comprada,
                       (SELECT COALESCE(sum(rd.cantidad_recibida), 0)
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles od ON od.orden_compra_id = oc.id
                          JOIN dimension_tech.compras_recepciones_detalles rd ON rd.orden_compra_detalle_id = od.id
                         WHERE oc.solicitud_compra_id = sc.id AND od.producto_id = r.producto_id) AS cantidad_recibida,
                       (SELECT COALESCE(sum(rd.cantidad_aceptada), 0)
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles od ON od.orden_compra_id = oc.id
                          JOIN dimension_tech.compras_recepciones_detalles rd ON rd.orden_compra_detalle_id = od.id
                         WHERE oc.solicitud_compra_id = sc.id AND od.producto_id = r.producto_id) AS cantidad_aceptada,
                       r.creado_por, r.creado_en
                  FROM dimension_tech.orden_repuestos r
                  JOIN dimension_tech.productos p ON p.id = r.producto_id
                  JOIN dimension_tech.depositos d ON d.id = r.deposito_id
                  LEFT JOIN dimension_tech.solicitudes_compra sc ON sc.id = r.solicitud_compra_id
                  LEFT JOIN dimension_tech.solicitudes_compra_detalles scd
                    ON scd.solicitud_compra_id = sc.id AND scd.producto_id = r.producto_id
                 WHERE r.id = ?
                """, this::mapRequirement, requirementId);
    }

    private SparePartRequirement loadRequirementForUpdate(UUID id) {
        jdbc.query("SELECT id FROM dimension_tech.orden_repuestos WHERE id = ? FOR UPDATE",
                (rs, n) -> rs.getObject(1, UUID.class), id);
        List<SparePartRequirement> rows = listInternal(id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Requerimiento de repuesto no encontrado");
        return rows.get(0);
    }

    private List<SparePartRequirement> listInternalOrder(UUID orderId) {
        return jdbc.query("""
                SELECT r.id, r.orden_id, r.producto_id, p.sku, p.nombre AS producto_nombre,
                       r.deposito_id, d.nombre AS deposito_nombre, r.intervencion_id,
                       r.cantidad_requerida, r.cantidad_disponible_snapshot,
                       r.cantidad_reservada, r.cantidad_retirada_pendiente, r.cantidad_consumida,
                       r.cantidad_cancelada, r.cantidad_faltante, r.origen, r.estado,
                       r.solicitud_compra_id, sc.estado AS solicitud_estado, sc.motivo_rechazo,
                       COALESCE(scd.cantidad_aprobada, 0) AS cantidad_aprobada,
                       (SELECT string_agg(oc.numero_orden_compra || ' · ' || oc.estado, ', ' ORDER BY oc.fecha_emision)
                          FROM dimension_tech.ordenes_compra oc
                         WHERE oc.solicitud_compra_id = sc.id) AS ordenes_compra,
                       (SELECT COALESCE(sum(od.cantidad_pedida - od.cantidad_cancelada), 0)
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles od ON od.orden_compra_id = oc.id
                         WHERE oc.solicitud_compra_id = sc.id AND od.producto_id = r.producto_id) AS cantidad_comprada,
                       (SELECT COALESCE(sum(rd.cantidad_recibida), 0)
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles od ON od.orden_compra_id = oc.id
                          JOIN dimension_tech.compras_recepciones_detalles rd ON rd.orden_compra_detalle_id = od.id
                         WHERE oc.solicitud_compra_id = sc.id AND od.producto_id = r.producto_id) AS cantidad_recibida,
                       (SELECT COALESCE(sum(rd.cantidad_aceptada), 0)
                          FROM dimension_tech.ordenes_compra oc
                          JOIN dimension_tech.ordenes_compra_detalles od ON od.orden_compra_id = oc.id
                          JOIN dimension_tech.compras_recepciones_detalles rd ON rd.orden_compra_detalle_id = od.id
                         WHERE oc.solicitud_compra_id = sc.id AND od.producto_id = r.producto_id) AS cantidad_aceptada,
                       r.creado_por, r.creado_en
                  FROM dimension_tech.orden_repuestos r
                  JOIN dimension_tech.productos p ON p.id = r.producto_id
                  JOIN dimension_tech.depositos d ON d.id = r.deposito_id
                  LEFT JOIN dimension_tech.solicitudes_compra sc ON sc.id = r.solicitud_compra_id
                  LEFT JOIN dimension_tech.solicitudes_compra_detalles scd
                    ON scd.solicitud_compra_id = sc.id AND scd.producto_id = r.producto_id
                 WHERE r.orden_id = ? ORDER BY r.creado_en, p.nombre
                """, this::mapRequirement, orderId);
    }

    private SparePartRequirement mapRequirement(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new SparePartRequirement(rs.getObject("id", UUID.class),
                rs.getObject("orden_id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getString("sku"), rs.getString("producto_nombre"),
                rs.getObject("deposito_id", UUID.class), rs.getString("deposito_nombre"),
                rs.getObject("intervencion_id", UUID.class), rs.getBigDecimal("cantidad_requerida"),
                rs.getBigDecimal("cantidad_disponible_snapshot"), rs.getBigDecimal("cantidad_reservada"),
                rs.getBigDecimal("cantidad_retirada_pendiente"), rs.getBigDecimal("cantidad_consumida"),
                rs.getBigDecimal("cantidad_cancelada"),
                rs.getBigDecimal("cantidad_faltante"), rs.getString("origen"), rs.getString("estado"),
                rs.getObject("solicitud_compra_id", UUID.class), rs.getString("solicitud_estado"), rs.getString("motivo_rechazo"),
                rs.getBigDecimal("cantidad_aprobada"), rs.getString("ordenes_compra"), rs.getBigDecimal("cantidad_comprada"),
                rs.getBigDecimal("cantidad_recibida"), rs.getBigDecimal("cantidad_aceptada"),
                rs.getObject("creado_por", UUID.class), rs.getTimestamp("creado_en").toInstant());
    }

    private OrderScope orderScope(UUID orderId) {
        List<OrderScope> rows = jdbc.query("""
                SELECT o.sucursal_id, o.numero_orden FROM dimension_tech.ordenes o WHERE o.id = ?
                """, (rs, n) -> new OrderScope(rs.getObject(1, UUID.class), rs.getString(2)), orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        return rows.get(0);
    }

    private OrderScope orderScopeForUpdate(UUID orderId) {
        List<OrderScope> rows = jdbc.query("""
                SELECT o.sucursal_id, o.numero_orden FROM dimension_tech.ordenes o
                 WHERE o.id = ? FOR UPDATE
                """, (rs, n) -> new OrderScope(rs.getObject(1, UUID.class), rs.getString(2)), orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        return rows.get(0);
    }

    private void lockIdempotencyKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key);
    }

    private void lockInventoryPosition(UUID productId, UUID warehouseId) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; },
                "inventory-position:" + warehouseId + ":" + productId);
    }

    private void ensureCount(String sql, UUID first, String message) {
        Integer count = jdbc.queryForObject(sql, Integer.class, first);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private void ensureCount(String sql, UUID first, UUID second, String message) {
        Integer count = jdbc.queryForObject(sql, Integer.class, first, second);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private void audit(UUID actor, UUID requirementId, String action, String previous, String next,
                       BigDecimal quantity, String reason) {
        jdbc.update("""
                INSERT INTO dimension_tech.orden_repuestos_historial
                    (id, orden_repuesto_id, actor_usuario_id, accion, estado_anterior,
                     estado_nuevo, cantidad, motivo, ocurrido_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, now())
                """, UUID.randomUUID(), requirementId, actor, action, previous, next, quantity, reason);
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, motivo, ocurrido_en)
                VALUES (?, ?, ?, 'INVENTARIO', 'orden_repuestos', ?, 'EXITO', ?, now())
                """, UUID.randomUUID(), actor, action, requirementId, reason);
    }
    private void requireOrderView(SessionUser actor, UUID branchId) {
        List<String> permissions = auth.effectivePermissions(actor, branchId);
        if (!permissions.contains("ordenes.ver") && !permissions.contains("intervenciones.ver") && !permissions.contains("ordenes.crear")) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tenés permiso para consultar los repuestos de esta orden");
        }
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }

    private record OrderScope(UUID branchId, String number) {}
    public record ProductOption(UUID id, String sku, String name) {}
    public record PurchaseRequestView(UUID requestId, String requestNumber, UUID requirementId,
            String orderNumber, String sku, String productName, BigDecimal requestedQuantity,
            String reason, String origin, Instant createdAt) {}
    public record ApprovedPurchaseRequest(UUID requestId, String requestNumber, UUID orderId,
            String orderNumber, UUID productId, String sku, String productName, BigDecimal remainingQuantity) {}
    public record WarehouseOption(UUID id, String code, String name) {}
    public record SparePartCatalog(List<ProductOption> products, List<WarehouseOption> warehouses) {}
    public record CreateSparePart(UUID productId, UUID warehouseId, UUID interventionId,
                                  BigDecimal quantity, String origin, String idempotencyKey) {}
    public record PurchaseDecision(Boolean approved, String reason) {}
    public record SparePartRequirement(UUID id, UUID orderId, UUID productId, String sku,
            String productName, UUID warehouseId, String warehouseName, UUID interventionId,
            BigDecimal requiredQuantity, BigDecimal availableSnapshot, BigDecimal reservedQuantity,
            BigDecimal withdrawnPendingQuantity, BigDecimal consumedQuantity,
            BigDecimal cancelledQuantity, BigDecimal shortageQuantity, String origin, String state, UUID purchaseRequestId,
            String purchaseRequestState, String purchaseRejectionReason, BigDecimal approvedQuantity,
            String purchaseOrders, BigDecimal orderedQuantity, BigDecimal receivedQuantity,
            BigDecimal acceptedQuantity, UUID createdBy, Instant createdAt) {}
}
