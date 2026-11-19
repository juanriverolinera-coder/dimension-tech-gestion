package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.Year;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public OrderService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional
    public Order create(SessionUser actor, CreateOrder command) {
        if (command == null || command.branchId() == null || command.customerId() == null
                || command.equipmentId() == null || command.initialStatusId() == null
                || blank(command.declaredFault()) || blank(command.conditionsVersion())
                || command.lockPatternDeclared() == null || command.diagnosticConsent() == null
                || command.dataConsent() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Sucursal, cliente, equipo, estado, falla, versión de condiciones y consentimientos son obligatorios");
        }
        auth.requirePermission(actor, "ordenes.crear", command.branchId());

        Branch branch = findBranch(command.branchId());
        ensureExists("SELECT count(*) FROM dimension_tech.clientes WHERE id = ? AND upper(estado) = 'ACTIVO'",
                command.customerId(), "Cliente inexistente o inactivo");
        ensureExists("SELECT count(*) FROM dimension_tech.equipos WHERE id = ?",
                command.equipmentId(), "Equipo inexistente");
        Integer validStatus = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.estados_orden
                 WHERE id = ? AND codigo = 'RECIBIDA' AND activo = true AND es_final = false
                """, Integer.class, command.initialStatusId());
        if (validStatus == null || validStatus == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La recepción debe iniciar en el estado RECIBIDA activo");
        }

        int year = Year.now(ZoneId.of(branch.timeZone())).getValue();
        Long sequence = jdbc.queryForObject("""
                INSERT INTO dimension_tech.orden_secuencias
                    (id, sucursal_id, anio, ultimo_numero, actualizado_en)
                VALUES (?, ?, ?, 1, now())
                ON CONFLICT (sucursal_id, anio)
                DO UPDATE SET ultimo_numero = dimension_tech.orden_secuencias.ultimo_numero + 1,
                              actualizado_en = now()
                RETURNING ultimo_numero
                """, Long.class, UUID.randomUUID(), command.branchId(), year);
        if (sequence == null) throw new IllegalStateException("No se pudo reservar el número de orden");

        UUID orderId = UUID.randomUUID();
        String number = String.format(java.util.Locale.ROOT, "OT-%s-%04d-%06d",
                command.branchId().toString().substring(0, 4).toUpperCase(java.util.Locale.ROOT), year, sequence);
        Instant receivedAt = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.ordenes
                    (id, numero_orden, secuencia_anual, anio, sucursal_id, cliente_id,
                     equipo_id, estado_orden_id, prioridad, canal_ingreso, fecha_recepcion,
                     fecha_prometida, creado_por, creado_en, actualizado_en, observaciones_generales)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, orderId, number, sequence, year, command.branchId(), command.customerId(),
                command.equipmentId(), command.initialStatusId(), defaultValue(command.priority(), "NORMAL"),
                defaultValue(command.intakeChannel(), "MOSTRADOR"), Timestamp.from(receivedAt),
                command.promisedAt() == null ? null : Timestamp.from(command.promisedAt()),
                actor.userId(), Timestamp.from(receivedAt), Timestamp.from(receivedAt),
                blankToNull(command.generalNotes()));

        jdbc.update("""
                INSERT INTO dimension_tech.orden_recepciones
                    (id, orden_id, recibido_por, falla_declarada, antecedentes_declarados,
                     accesorios_declarados, patron_bloqueo_declarado, consentimiento_diagnostico,
                     consentimiento_datos, condiciones_aceptadas_version, creado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), orderId, actor.userId(), command.declaredFault().trim(),
                blankToNull(command.declaredHistory()), blankToNull(command.accessories()),
                command.lockPatternDeclared(), command.diagnosticConsent(), command.dataConsent(),
                command.conditionsVersion().trim(), Timestamp.from(receivedAt));

        jdbc.update("""
                INSERT INTO dimension_tech.orden_estados_historial
                    (id, orden_id, estado_nuevo_id, actor_usuario_id, motivo, ocurrido_en)
                VALUES (?, ?, ?, ?, 'ALTA_RECEPCION', ?)
                """, UUID.randomUUID(), orderId, command.initialStatusId(), actor.userId(), Timestamp.from(receivedAt));

        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'ORDEN_RECIBIDA', 'ORDENES', 'ordenes', ?, 'EXITO', ?)
                """, UUID.randomUUID(), actor.userId(), orderId, Timestamp.from(receivedAt));
        return getInternal(orderId);
    }

    @Transactional
    public Order changeStatus(SessionUser actor, UUID orderId, String targetCode, String reason) {
        if (blank(targetCode) || blank(reason)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nuevo estado y el motivo son obligatorios");
        }
        List<OrderStatusScope> currentRows = jdbc.query("""
                SELECT o.sucursal_id, o.estado_orden_id, eo.codigo, eo.es_final
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE o.id = ? FOR UPDATE OF o
                """, (rs, row) -> new OrderStatusScope(rs.getObject("sucursal_id", UUID.class),
                rs.getObject("estado_orden_id", UUID.class), rs.getString("codigo"),
                rs.getBoolean("es_final")), orderId);
        if (currentRows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        OrderStatusScope current = currentRows.get(0);
        auth.requirePermission(actor, "ordenes.cambiar_estado", current.branchId());
        if (current.finalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "La orden ya está en un estado final");

        List<TargetStatus> targets = jdbc.query("""
                SELECT id, codigo, es_final FROM dimension_tech.estados_orden
                 WHERE codigo = ? AND activo = true
                """, (rs, row) -> new TargetStatus(rs.getObject("id", UUID.class),
                rs.getString("codigo"), rs.getBoolean("es_final")),
                targetCode.trim().toUpperCase(java.util.Locale.ROOT));
        if (targets.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado de orden inexistente o inactivo");
        TargetStatus target = targets.get(0);
        if (target.id().equals(current.statusId())) return getInternal(orderId);

        if ("ENTREGADA".equals(target.code())) {
            requireDeliveryConditions(orderId);
        }
        Instant now = Instant.now();
        jdbc.update("UPDATE dimension_tech.ordenes SET estado_orden_id = ?, actualizado_en = ? WHERE id = ?",
                target.id(), Timestamp.from(now), orderId);
        jdbc.update("""
                INSERT INTO dimension_tech.orden_estados_historial
                    (id, orden_id, estado_anterior_id, estado_nuevo_id, actor_usuario_id, motivo, ocurrido_en)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), orderId, current.statusId(), target.id(), actor.userId(),
                reason.trim(), Timestamp.from(now));
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, motivo, ocurrido_en)
                VALUES (?, ?, 'ORDEN_ESTADO_CAMBIADO', 'ORDENES', 'ordenes', ?, 'EXITO', ?, ?)
                """, UUID.randomUUID(), actor.userId(), orderId, reason.trim(), Timestamp.from(now));
        return getInternal(orderId);
    }

    private void requireDeliveryConditions(UUID orderId) {
        Integer qualityApproved = jdbc.queryForObject("""
                SELECT count(*) FROM (
                    SELECT resultado_general, finalizado_en
                      FROM dimension_tech.controles_calidad
                     WHERE orden_id = ?
                     ORDER BY iniciado_en DESC LIMIT 1
                ) latest
                 WHERE latest.finalizado_en IS NOT NULL
                   AND latest.resultado_general IN ('APROBADO', 'APROBADO_EXC')
                """, Integer.class, orderId);
        if (qualityApproved == null || qualityApproved == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La entrega requiere que el control de calidad más reciente esté aprobado");
        }
        Integer authorizedBudget = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.presupuestos p
                 WHERE p.orden_id = ? AND p.estado = 'AUTORIZADO'
                   AND EXISTS (
                       SELECT 1 FROM dimension_tech.autorizaciones_presupuesto ap
                        WHERE ap.presupuesto_version_id = p.version_actual_id
                          AND ap.resultado = 'AUTORIZADO'
                   )
                """, Integer.class, orderId);
        if (authorizedBudget == null || authorizedBudget == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La entrega requiere la autorización de la versión vigente del presupuesto");
        }
        Integer activeReservations = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.inventario_reservas
                 WHERE orden_id = ? AND lower(estado) = 'activa'
                """, Integer.class, orderId);
        if (activeReservations != null && activeReservations > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La entrega no puede continuar con repuestos todavía reservados");
        }
        Integer openInterventions = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.orden_intervenciones
                 WHERE orden_id = ? AND estado NOT IN ('COMPLETADA', 'CANCELADA')
                """, Integer.class, orderId);
        if (openInterventions != null && openInterventions > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La entrega requiere finalizar todas las intervenciones técnicas");
        }
    }

    @Transactional(readOnly = true)
    public List<Order> list(SessionUser actor, UUID branchId, String statusCode, int limit) {
        if (branchId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La sucursal es obligatoria");
        auth.requirePermission(actor, "ordenes.ver", branchId);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        String status = blank(statusCode) ? null : statusCode.trim().toUpperCase(java.util.Locale.ROOT);
        return jdbc.query("""
                SELECT o.id, o.numero_orden, o.anio, o.secuencia_anual, o.sucursal_id,
                       o.cliente_id, o.equipo_id, o.estado_orden_id, eo.codigo AS estado_codigo,
                       o.prioridad, o.canal_ingreso, o.fecha_recepcion, o.fecha_prometida,
                       o.observaciones_generales
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE o.sucursal_id = ? AND (?::varchar IS NULL OR eo.codigo = ?)
                 ORDER BY o.fecha_recepcion DESC, o.secuencia_anual DESC
                 LIMIT ?
                """, (rs, row) -> new Order(rs.getObject("id", UUID.class),
                rs.getString("numero_orden"), rs.getInt("anio"), rs.getLong("secuencia_anual"),
                rs.getObject("sucursal_id", UUID.class), rs.getObject("cliente_id", UUID.class),
                rs.getObject("equipo_id", UUID.class), rs.getObject("estado_orden_id", UUID.class),
                rs.getString("estado_codigo"), rs.getString("prioridad"), rs.getString("canal_ingreso"),
                rs.getTimestamp("fecha_recepcion").toInstant(),
                rs.getTimestamp("fecha_prometida") == null ? null : rs.getTimestamp("fecha_prometida").toInstant(),
                rs.getString("observaciones_generales")), branchId, status, status, safeLimit);
    }

    @Transactional(readOnly = true)
    public Order get(SessionUser actor, UUID orderId) {
        List<UUID> branches = jdbc.query("SELECT sucursal_id FROM dimension_tech.ordenes WHERE id = ?",
                (rs, row) -> rs.getObject(1, UUID.class), orderId);
        if (branches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        auth.requirePermission(actor, "ordenes.ver", branches.get(0));
        return getInternal(orderId);
    }

    private Order getInternal(UUID orderId) {
        List<Order> rows = jdbc.query("""
                SELECT o.id, o.numero_orden, o.anio, o.secuencia_anual, o.sucursal_id,
                       o.cliente_id, o.equipo_id, o.estado_orden_id, eo.codigo AS estado_codigo,
                       o.prioridad, o.canal_ingreso, o.fecha_recepcion, o.fecha_prometida,
                       o.observaciones_generales
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE o.id = ?
                """, (rs, row) -> new Order(rs.getObject("id", UUID.class),
                rs.getString("numero_orden"), rs.getInt("anio"), rs.getLong("secuencia_anual"),
                rs.getObject("sucursal_id", UUID.class), rs.getObject("cliente_id", UUID.class),
                rs.getObject("equipo_id", UUID.class), rs.getObject("estado_orden_id", UUID.class),
                rs.getString("estado_codigo"), rs.getString("prioridad"), rs.getString("canal_ingreso"),
                rs.getTimestamp("fecha_recepcion").toInstant(),
                rs.getTimestamp("fecha_prometida") == null ? null : rs.getTimestamp("fecha_prometida").toInstant(),
                rs.getString("observaciones_generales")), orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        return rows.get(0);
    }

    private Branch findBranch(UUID id) {
        List<Branch> rows = jdbc.query("""
                SELECT codigo, zona_horaria FROM dimension_tech.sucursales
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                """, (rs, row) -> new Branch(rs.getString("codigo"), rs.getString("zona_horaria")), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sucursal inexistente o inactiva");
        try {
            ZoneId.of(rows.get(0).timeZone());
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "La sucursal tiene una zona horaria inválida");
        }
        return rows.get(0);
    }

    private void ensureExists(String sql, UUID id, String message) {
        Integer count = jdbc.queryForObject(sql, Integer.class, id);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }
    private String defaultValue(String value, String fallback) { return blank(value) ? fallback : value.trim().toUpperCase(java.util.Locale.ROOT); }

    private record Branch(String code, String timeZone) {}
    public record BranchOption(UUID id, String code, String name, String timeZone) {}
    public record StatusOption(UUID id, String code, String name, boolean finalState) {}
    public record OrderCatalog(List<BranchOption> branches, List<StatusOption> statuses) {}
    private record OrderStatusScope(UUID branchId, UUID statusId, String statusCode, boolean finalState) {}
    private record TargetStatus(UUID id, String code, boolean finalState) {}
    public record CreateOrder(UUID branchId, UUID customerId, UUID equipmentId, UUID initialStatusId,
                              String priority, String intakeChannel, Instant promisedAt,
                              String declaredFault, String declaredHistory, String accessories,
                              Boolean lockPatternDeclared, Boolean diagnosticConsent, Boolean dataConsent,
                              String conditionsVersion, String generalNotes) {}
    public record Order(UUID id, String number, int year, long sequence, UUID branchId,
                        UUID customerId, UUID equipmentId, UUID statusId, String statusCode,
                        String priority, String intakeChannel, Instant receivedAt, Instant promisedAt,
                        String notes) {}
}
