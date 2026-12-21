package ar.com.dimensiontech.gestion.budgets;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BudgetService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final ObjectMapper mapper;
    private final TariffService tariffs;

    public BudgetService(JdbcTemplate jdbc, AuthService auth, ObjectMapper mapper, TariffService tariffs) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.mapper = mapper;
        this.tariffs = tariffs;
    }

    @Transactional
    public Budget createVersionForCurrentTariff(SessionUser actor, UUID orderId, UUID tariffId,
                                                List<BudgetLine> lines, Instant validUntil, String conditions) {
        OrderScope order = loadOrder(orderId);
        auth.requirePermission(actor, "presupuestos.crear", order.branchId());
        UUID currentVersionId = tariffs.resolveCurrentVersion(tariffId);
        return createVersion(actor, orderId, new CreateBudget(currentVersionId, lines, validUntil, conditions));
    }

    @Transactional
    public Budget createVersion(SessionUser actor, UUID orderId, CreateBudget command) {
        if (command == null || command.tariffVersionId() == null || command.lines() == null || command.lines().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La tarifa y al menos un renglón son obligatorios");
        }
        OrderScope order = lockOrder(orderId);
        auth.requirePermission(actor, "presupuestos.crear", order.branchId());
        BigDecimal alreadyCollected = jdbc.queryForObject("""
                SELECT COALESCE(SUM(
                    COALESCE((
                        SELECT SUM(CASE WHEN pa.reversa_de_id IS NULL
                                        THEN pa.importe_aplicado_documento
                                        ELSE -pa.importe_aplicado_documento END)
                          FROM dimension_tech.pagos_aplicaciones pa
                         WHERE pa.documento_cuenta_corriente_id = d.id
                    ), 0)
                    + COALESCE((
                        SELECT SUM(cc.importe - COALESCE((
                            SELECT SUM(cr.importe)
                              FROM dimension_tech.documentos_compensaciones_reversas cr
                             WHERE cr.compensacion_id = cc.id
                        ), 0))
                          FROM dimension_tech.documentos_compensaciones cc
                         WHERE cc.documento_deuda_id = d.id
                    ), 0)
                ), 0)
                  FROM dimension_tech.documentos_cuenta_corriente d
                 WHERE d.orden_id = ? AND d.tipo = 'deuda_cliente'
                   AND lower(d.estado) <> 'anulado'
                """, BigDecimal.class, orderId);
        if (alreadyCollected != null && alreadyCollected.signum() > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede reemplazar un presupuesto con cobros aplicados. Primero debe resolverse la cuenta corriente de la orden.");
        }
        jdbc.update("""
                UPDATE dimension_tech.documentos_cuenta_corriente
                   SET estado = 'anulado'
                 WHERE orden_id = ? AND tipo = 'deuda_cliente'
                   AND lower(estado) <> 'anulado'
                """, orderId);
        if (order.finalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede presupuestar una orden finalizada");

        Tariff tariff = loadTariff(command.tariffVersionId());
        UUID budgetId;
        String budgetNumber;
        List<BudgetHeader> existing = jdbc.query("""
                SELECT id, numero_presupuesto FROM dimension_tech.presupuestos
                 WHERE orden_id = ? ORDER BY creado_en DESC LIMIT 1 FOR UPDATE
                """, (rs, row) -> new BudgetHeader(rs.getObject("id", UUID.class),
                rs.getString("numero_presupuesto")), orderId);
        if (existing.isEmpty()) {
            budgetId = UUID.randomUUID();
            budgetNumber = "P-" + order.orderNumber();
            jdbc.update("""
                    INSERT INTO dimension_tech.presupuestos
                        (id, orden_id, numero_presupuesto, estado, creado_por, creado_en)
                    VALUES (?, ?, ?, 'BORRADOR', ?, now())
                    """, budgetId, orderId, budgetNumber, actor.userId());
        } else {
            budgetId = existing.get(0).id();
            budgetNumber = existing.get(0).number();
        }

        Integer nextVersion = jdbc.queryForObject("""
                SELECT COALESCE(MAX(numero_version), 0) + 1
                  FROM dimension_tech.presupuesto_versiones
                 WHERE presupuesto_id = ?
                """, Integer.class, budgetId);
        int versionNumber = nextVersion == null ? 1 : nextVersion;

        BigDecimal parts = BigDecimal.ZERO.setScale(2);
        BigDecimal labor = BigDecimal.ZERO.setScale(2);
        List<PricedLine> pricedLines = new ArrayList<>();
        List<Map<String, Object>> snapshots = new ArrayList<>();
        int visualOrder = 1;
        for (BudgetLine line : command.lines()) {
            if (line == null || line.quantity() == null || line.quantity().signum() <= 0
                    || line.quantity().scale() > 4) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cada renglón debe tener cantidad positiva (máximo 4 decimales)");
            }
            PricedLine priced = priceLine(line, tariff, order);
            pricedLines.add(priced);
            if ("REPUESTO".equals(priced.type())) parts = parts.add(priced.subtotal());
            else labor = labor.add(priced.subtotal());
            Map<String, Object> snapshot = new LinkedHashMap<>();
            snapshot.put("tipo", priced.type());
            snapshot.put("descripcion", priced.description());
            snapshot.put("cantidad", priced.quantity());
            snapshot.put("costoUnitario", priced.cost());
            snapshot.put("precioUnitario", priced.price());
            snapshot.put("subtotal", priced.subtotal());
            snapshot.put("productoId", priced.productId());
            snapshot.put("tarifaDetalleId", priced.tariffDetailId());
            snapshots.add(snapshot);
            visualOrder++;
        }

        BigDecimal discount = BigDecimal.ZERO.setScale(2);
        BigDecimal taxes = BigDecimal.ZERO.setScale(2);
        BigDecimal total = parts.add(labor).subtract(discount).add(taxes).setScale(2, RoundingMode.HALF_UP);
        UUID versionId = UUID.randomUUID();
        String snapshotJson = serializeSnapshot(tariff, snapshots);
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.presupuesto_versiones
                    (id, presupuesto_id, numero_version, tarifa_version_id, moneda,
                     subtotal_repuestos, subtotal_mano_obra, descuentos, impuestos, total,
                     vigencia_hasta, condiciones, snapshot_costos_precios, creada_por, creada_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?)
                """, versionId, budgetId, versionNumber, tariff.id(), tariff.currency(),
                parts, labor, discount, taxes, total,
                command.validUntil() == null ? null : Timestamp.from(command.validUntil()),
                blankToNull(command.conditions()), snapshotJson, actor.userId(), Timestamp.from(now));

        visualOrder = 1;
        for (PricedLine line : pricedLines) {
            jdbc.update("""
                    INSERT INTO dimension_tech.presupuesto_detalles
                        (id, presupuesto_version_id, tipo_detalle, producto_id, tarifa_detalle_id,
                         descripcion_snapshot, cantidad, costo_unitario_snapshot, precio_unitario,
                         subtotal, garantia_dias, orden_visual)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?)
                    """, UUID.randomUUID(), versionId, line.type(), line.productId(),
                    line.tariffDetailId(), line.description(), line.quantity(), line.cost(),
                    line.price(), line.subtotal(), visualOrder++);
        }
        jdbc.update("""
                UPDATE dimension_tech.presupuestos
                   SET version_actual_id = ?, estado = 'PENDIENTE'
                 WHERE id = ?
                """, versionId, budgetId);
        audit(actor.userId(), "PRESUPUESTO_VERSION_CREADA", budgetId, versionId);
        return getInternal(budgetId, versionId, budgetNumber);
    }

    @Transactional
    public void authorizeVersion(SessionUser actor, UUID budgetId, UUID versionId,
                                 boolean approved, String channel) {
        if (blank(channel) || channel.trim().length() > 20) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El canal de autorización es obligatorio");
        }
        List<AuthorizationScope> rows = jdbc.query("""
                SELECT p.orden_id, p.version_actual_id, o.cliente_id, o.sucursal_id
                  FROM dimension_tech.presupuestos p
                  JOIN dimension_tech.ordenes o ON o.id = p.orden_id
                 WHERE p.id = ? FOR UPDATE OF p
                """, (rs, row) -> new AuthorizationScope(rs.getObject("orden_id", UUID.class),
                rs.getObject("version_actual_id", UUID.class), rs.getObject("cliente_id", UUID.class),
                rs.getObject("sucursal_id", UUID.class)), budgetId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Presupuesto no encontrado");
        AuthorizationScope scope = rows.get(0);
        auth.requirePermission(actor, "presupuestos.autorizar", scope.branchId());
        if (!versionId.equals(scope.currentVersionId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se puede autorizar o rechazar la versión vigente");
        }
        Integer exists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.presupuesto_versiones
                 WHERE id = ? AND presupuesto_id = ?
                """, Integer.class, versionId, budgetId);
        if (exists == null || exists == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La versión no pertenece al presupuesto");
        Integer priorApproval = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.autorizaciones_presupuesto
                 WHERE presupuesto_version_id = ?
                """, Integer.class, versionId);
        if (priorApproval != null && priorApproval > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Esta versión ya fue autorizada");
        }
        String result = approved ? "AUTORIZADO" : "RECHAZADO";
        jdbc.update("""
                INSERT INTO dimension_tech.autorizaciones_presupuesto
                    (id, presupuesto_version_id, cliente_id, resultado, canal, respondido_en, registrado_por)
                VALUES (?, ?, ?, ?, ?, now(), ?)
                """, UUID.randomUUID(), versionId, scope.customerId(), result,
                channel.trim().toUpperCase(java.util.Locale.ROOT), actor.userId());
        jdbc.update("UPDATE dimension_tech.presupuestos SET estado = ? WHERE id = ?",
                approved ? "AUTORIZADO" : "RECHAZADO", budgetId);
        if (approved) {
            BudgetDebtSnapshot debt = jdbc.query("""
                    SELECT total, moneda FROM dimension_tech.presupuesto_versiones
                     WHERE id = ? AND presupuesto_id = ?
                    """, (rs, row) -> new BudgetDebtSnapshot(rs.getBigDecimal("total"),
                    rs.getString("moneda").trim()), versionId, budgetId)
                    .stream().findFirst().orElseThrow(() ->
                            new ResponseStatusException(HttpStatus.CONFLICT, "No se encontró el total de la versión autorizada"));
            if (debt.total().signum() > 0) {
                String documentNumber = "ORD-" + versionId.toString().replace("-", "").substring(0, 28);
                jdbc.update("""
                        INSERT INTO dimension_tech.documentos_cuenta_corriente
                            (id, tipo, cliente_id, orden_id, numero_documento, creado_por,
                             fecha_emision, importe_original, moneda, estado, creado_en)
                        SELECT ?, 'deuda_cliente', ?, ?, ?, ?, ?, ?, ?, 'pendiente', ?
                         WHERE NOT EXISTS (
                             SELECT 1 FROM dimension_tech.documentos_cuenta_corriente
                              WHERE orden_id = ? AND numero_documento = ?
                         )
                        """, UUID.randomUUID(), scope.customerId(), scope.orderId(), documentNumber,
                        actor.userId(), LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires")), debt.total(), debt.currency(),
                        Timestamp.from(Instant.now()), scope.orderId(), documentNumber);
            }
        }
        audit(actor.userId(), approved ? "PRESUPUESTO_AUTORIZADO" : "PRESUPUESTO_RECHAZADO", budgetId, versionId);
    }

    @Transactional(readOnly = true)
    public Budget getCurrent(SessionUser actor, UUID orderId) {
        OrderScope order = loadOrder(orderId);
        auth.requirePermission(actor, "presupuestos.ver", order.branchId());
        List<BudgetHeader> rows = jdbc.query("""
                SELECT id, numero_presupuesto FROM dimension_tech.presupuestos
                 WHERE orden_id = ? ORDER BY creado_en DESC LIMIT 1
                """, (rs, row) -> new BudgetHeader(rs.getObject("id", UUID.class),
                rs.getString("numero_presupuesto")), orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La orden todavía no tiene presupuesto");
        BudgetHeader header = rows.get(0);
        UUID versionId = jdbc.queryForObject("SELECT version_actual_id FROM dimension_tech.presupuestos WHERE id = ?",
                UUID.class, header.id());
        return getInternal(header.id(), versionId, header.number());
    }

    private PricedLine priceLine(BudgetLine line, Tariff tariff, OrderScope order) {
        if (!List.of("IMPORTE_DIRECTO", "IMPORTE_FIJO", "FIJO").contains(tariff.formulaType())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La modalidad tarifaria utiliza una fórmula todavía no habilitada para presupuestos");
        }
        if ("REPUESTO".equalsIgnoreCase(line.type())) {
            if (line.productId() == null || line.tariffDetailId() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un renglón REPUESTO requiere producto y no tarifa de mano de obra");
            }
            List<ProductPrice> products = jdbc.query("""
                    SELECT nombre, precio_venta_actual, costo_referencia_actual,
                           moneda_precio_venta
                      FROM dimension_tech.productos
                     WHERE id = ? AND upper(estado) = 'ACTIVO'
                    """, (rs, row) -> new ProductPrice(rs.getString("nombre"),
                    rs.getBigDecimal("precio_venta_actual"), rs.getBigDecimal("costo_referencia_actual"),
                    rs.getString("moneda_precio_venta")), line.productId());
            if (products.isEmpty() || products.get(0).price() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El repuesto no tiene precio de venta vigente");
            }
            ProductPrice p = products.get(0);
            if (!tariff.currency().equals(p.currency() == null ? null : p.currency().trim())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La moneda del repuesto no coincide con la moneda de la tarifa");
            }
            return new PricedLine("REPUESTO", p.name(), line.quantity(), p.cost(),
                    p.price(), line.quantity().multiply(p.price()).setScale(2, RoundingMode.HALF_UP),
                    line.productId(), null);
        }
        if ("MANO_OBRA".equalsIgnoreCase(line.type())) {
            if (line.tariffDetailId() == null || line.productId() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un renglón MANO_OBRA requiere un detalle de tarifa");
            }
            List<LaborPrice> details = jdbc.query("""
                    SELECT codigo_trabajo, descripcion, importe, porcentaje,
                           tipo_equipo_id, marca_id, modelo_id
                      FROM dimension_tech.tarifas_detalles
                     WHERE id = ? AND tarifa_version_id = ? AND activo = true
                    """, (rs, row) -> new LaborPrice(rs.getString("codigo_trabajo"),
                    rs.getString("descripcion"), rs.getBigDecimal("importe"), rs.getBigDecimal("porcentaje"),
                    rs.getObject("tipo_equipo_id", UUID.class), rs.getObject("marca_id", UUID.class),
                    rs.getObject("modelo_id", UUID.class)),
                    line.tariffDetailId(), tariff.id());
            if (details.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El trabajo no pertenece a la versión tarifaria seleccionada");
            LaborPrice labor = details.get(0);
            if ((labor.equipmentTypeId() != null && !labor.equipmentTypeId().equals(order.equipmentTypeId()))
                    || (labor.brandId() != null && !labor.brandId().equals(order.brandId()))
                    || (labor.modelId() != null && !labor.modelId().equals(order.modelId()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El renglón tarifario no corresponde al equipo de esta orden");
            }
            Integer moreSpecific = jdbc.queryForObject("""
                    SELECT count(*)
                      FROM dimension_tech.tarifas_detalles candidate
                     WHERE candidate.tarifa_version_id = ? AND candidate.codigo_trabajo = ?
                       AND candidate.activo = true
                       AND (candidate.tipo_equipo_id IS NULL OR candidate.tipo_equipo_id = ?)
                       AND (candidate.marca_id IS NULL OR candidate.marca_id = ?)
                       AND (candidate.modelo_id IS NULL OR candidate.modelo_id = ?)
                       AND (CASE WHEN candidate.modelo_id IS NOT NULL THEN 3
                                 WHEN candidate.marca_id IS NOT NULL THEN 2
                                 WHEN candidate.tipo_equipo_id IS NOT NULL THEN 1 ELSE 0 END) > ?
                    """, Integer.class, tariff.id(), labor.workCode(), order.equipmentTypeId(),
                    order.brandId(), order.modelId(), labor.specificity());
            if (moreSpecific != null && moreSpecific > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Existe un renglón tarifario más específico para este equipo");
            }
            if (labor.amount() == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La tarifa usa una fórmula porcentual que todavía requiere configurar su motor de cálculo");
            }
            return new PricedLine("MANO_OBRA", labor.description(), line.quantity(), null,
                    labor.amount(), line.quantity().multiply(labor.amount()).setScale(2, RoundingMode.HALF_UP),
                    null, line.tariffDetailId());
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de renglón no permitido");
    }

    private Tariff loadTariff(UUID id) {
        List<Tariff> rows = jdbc.query("""
                SELECT tv.id, tv.moneda, tv.formula_tipo, t.codigo AS tarifa_codigo, t.nombre AS tarifa_nombre
                  FROM dimension_tech.tarifas_versiones tv
                  JOIN dimension_tech.tarifas t ON t.id = tv.tarifa_id
                 WHERE tv.id = ? AND t.activa = true
                   AND tv.vigente_desde <= statement_timestamp()
                   AND (tv.vigente_hasta IS NULL OR tv.vigente_hasta > statement_timestamp())
                """, (rs, row) -> new Tariff(rs.getObject("id", UUID.class), rs.getString("moneda").trim(),
                rs.getString("formula_tipo"), rs.getString("tarifa_codigo"), rs.getString("tarifa_nombre")), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La versión de tarifa no existe o no está vigente");
        return rows.get(0);
    }

    private OrderScope loadOrder(UUID orderId) {
        List<OrderScope> rows = jdbc.query("""
                SELECT o.sucursal_id, o.numero_orden, eo.es_final,
                       e.tipo_equipo_id, e.marca_id, e.modelo_id
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                  LEFT JOIN dimension_tech.equipos e ON e.id = o.equipo_id
                 WHERE o.id = ?
                """, (rs, row) -> new OrderScope(rs.getObject("sucursal_id", UUID.class),
                rs.getString("numero_orden"), rs.getBoolean("es_final"),
                rs.getObject("tipo_equipo_id", UUID.class), rs.getObject("marca_id", UUID.class),
                rs.getObject("modelo_id", UUID.class)), orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        return rows.get(0);
    }

    private OrderScope lockOrder(UUID orderId) {
        List<OrderScope> rows = jdbc.query("""
                SELECT o.sucursal_id, o.numero_orden, eo.es_final,
                       e.tipo_equipo_id, e.marca_id, e.modelo_id
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                  LEFT JOIN dimension_tech.equipos e ON e.id = o.equipo_id
                 WHERE o.id = ? FOR UPDATE OF o
                """, (rs, row) -> new OrderScope(rs.getObject("sucursal_id", UUID.class),
                rs.getString("numero_orden"), rs.getBoolean("es_final"),
                rs.getObject("tipo_equipo_id", UUID.class), rs.getObject("marca_id", UUID.class),
                rs.getObject("modelo_id", UUID.class)), orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        return rows.get(0);
    }

    private Budget getInternal(UUID budgetId, UUID versionId, String number) {
        List<BudgetHeader> headers = jdbc.query("""
                SELECT p.id, p.numero_presupuesto, p.estado, pv.numero_version, pv.moneda,
                       pv.subtotal_repuestos, pv.subtotal_mano_obra, pv.descuentos, pv.impuestos,
                       pv.total, pv.vigencia_hasta, pv.condiciones
                  FROM dimension_tech.presupuestos p
                  JOIN dimension_tech.presupuesto_versiones pv ON pv.id = p.version_actual_id
                 WHERE p.id = ? AND pv.id = ?
                """, (rs, row) -> new BudgetHeader(rs.getObject("id", UUID.class),
                rs.getString("numero_presupuesto"), rs.getString("estado"),
                rs.getInt("numero_version"), rs.getString("moneda"),
                rs.getBigDecimal("subtotal_repuestos"), rs.getBigDecimal("subtotal_mano_obra"),
                rs.getBigDecimal("descuentos"), rs.getBigDecimal("impuestos"), rs.getBigDecimal("total"),
                rs.getTimestamp("vigencia_hasta") == null ? null : rs.getTimestamp("vigencia_hasta").toInstant(),
                rs.getString("condiciones")), budgetId, versionId);
        if (headers.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Versión de presupuesto no encontrada");
        BudgetHeader h = headers.get(0);
        List<BudgetLineView> lines = jdbc.query("""
                SELECT tipo_detalle, descripcion_snapshot, cantidad, costo_unitario_snapshot,
                       precio_unitario, subtotal
                  FROM dimension_tech.presupuesto_detalles
                 WHERE presupuesto_version_id = ?
                 ORDER BY orden_visual
                """, (rs, row) -> new BudgetLineView(rs.getString("tipo_detalle"),
                rs.getString("descripcion_snapshot"), rs.getBigDecimal("cantidad"),
                rs.getBigDecimal("costo_unitario_snapshot"), rs.getBigDecimal("precio_unitario"),
                rs.getBigDecimal("subtotal")), versionId);
        return new Budget(h.id(), versionId, h.number(), h.status(), h.version(), h.currency(),
                h.parts(), h.labor(), h.discount(), h.taxes(), h.total(), h.validUntil(), h.conditions(), lines);
    }

    private String serializeSnapshot(Tariff tariff, List<Map<String, Object>> lines) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("tarifaVersionId", tariff.id());
        snapshot.put("tarifaCodigo", tariff.code());
        snapshot.put("tarifaNombre", tariff.name());
        snapshot.put("formulaTipo", tariff.formulaType());
        snapshot.put("moneda", tariff.currency());
        snapshot.put("generadoEn", Instant.now().toString());
        snapshot.put("lineas", lines);
        try {
            return mapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudo generar el snapshot del presupuesto", ex);
        }
    }

    private void audit(UUID actor, String action, UUID budgetId, UUID versionId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'PRESUPUESTOS', 'presupuestos', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, budgetId);
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }

    private record BudgetDebtSnapshot(BigDecimal total, String currency) {}
    private record OrderScope(UUID branchId, String orderNumber, boolean finalState,
                              UUID equipmentTypeId, UUID brandId, UUID modelId) {}
    private record Tariff(UUID id, String currency, String formulaType, String code, String name) {}
    private record ProductPrice(String name, BigDecimal price, BigDecimal cost, String currency) {}
    private record LaborPrice(String workCode, String description, BigDecimal amount, BigDecimal percentage,
                              UUID equipmentTypeId, UUID brandId, UUID modelId) {
        int specificity() {
            return modelId != null ? 3 : brandId != null ? 2 : equipmentTypeId != null ? 1 : 0;
        }
    }
    private record PricedLine(String type, String description, BigDecimal quantity, BigDecimal cost,
                              BigDecimal price, BigDecimal subtotal, UUID productId, UUID tariffDetailId) {}
    private record BudgetHeader(UUID id, String number, String status, int version, String currency,
                                BigDecimal parts, BigDecimal labor, BigDecimal discount, BigDecimal taxes,
                                BigDecimal total, Instant validUntil, String conditions) {
        BudgetHeader(UUID id, String number) {
            this(id, number, null, 0, null, null, null, null, null, null, null, null);
        }
    }
    private record AuthorizationScope(UUID orderId, UUID currentVersionId, UUID customerId, UUID branchId) {}

    public record BudgetLine(String type, UUID productId, UUID tariffDetailId, BigDecimal quantity) {}
    public record CreateBudget(UUID tariffVersionId, List<BudgetLine> lines, Instant validUntil, String conditions) {}
    public record BudgetLineView(String type, String description, BigDecimal quantity, BigDecimal cost,
                                 BigDecimal price, BigDecimal subtotal) {}
    public record Budget(UUID id, UUID versionId, String number, String status, int version, String currency,
                         BigDecimal partsSubtotal, BigDecimal laborSubtotal, BigDecimal discount,
                         BigDecimal taxes, BigDecimal total, Instant validUntil, String conditions,
                         List<BudgetLineView> lines) {}
}
