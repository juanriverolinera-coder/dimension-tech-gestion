package ar.com.dimensiontech.gestion.interventions;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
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
public class InterventionService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public InterventionService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional(readOnly = true)
    public List<Intervention> list(SessionUser actor, UUID orderId) {
        OrderScope order = loadOrder(orderId);
        auth.requirePermission(actor, "intervenciones.ver", order.branchId());
        List<UUID> ids = jdbc.query("""
                SELECT id FROM dimension_tech.orden_intervenciones
                 WHERE orden_id = ? ORDER BY creado_en, id
                """, (rs, row) -> rs.getObject(1, UUID.class), orderId);
        return ids.stream().map(this::getInternal).toList();
    }

    @Transactional(readOnly = true)
    public List<WorkshopOrder> ordersForWorkshop(SessionUser actor, UUID branchId) {
        auth.requirePermission(actor, "intervenciones.ver", branchId);
        return jdbc.query("""
                SELECT o.id, o.numero_orden, eo.codigo AS estado_codigo, o.prioridad,
                       o.fecha_recepcion, o.fecha_prometida
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE o.sucursal_id = ? AND eo.es_final = false
                 ORDER BY CASE o.prioridad WHEN 'URGENTE' THEN 0 WHEN 'ALTA' THEN 1 ELSE 2 END,
                          o.fecha_recepcion, o.numero_orden
                """, (rs, row) -> new WorkshopOrder(rs.getObject("id", UUID.class),
                rs.getString("numero_orden"), rs.getString("estado_codigo"), rs.getString("prioridad"),
                rs.getTimestamp("fecha_recepcion").toInstant(),
                rs.getTimestamp("fecha_prometida") == null ? null : rs.getTimestamp("fecha_prometida").toInstant()),
                branchId);
    }

    @Transactional(readOnly = true)
    public List<Employee> listAssignableEmployees(SessionUser actor, UUID branchId) {
        auth.requirePermission(actor, "intervenciones.asignar", branchId);
        return jdbc.query("""
                SELECT DISTINCT e.id, e.legajo, p.nombres, p.apellidos
                  FROM dimension_tech.empleados e
                  JOIN dimension_tech.personas p ON p.id = e.persona_id
                  JOIN dimension_tech.usuarios u ON u.empleado_id = e.id
                 WHERE e.fecha_egreso IS NULL
                   AND upper(e.estado_laboral) = 'ACTIVO'
                   AND upper(u.estado) = 'ACTIVO'
                   AND EXISTS (
                       SELECT 1
                         FROM dimension_tech.usuario_roles ur
                         JOIN dimension_tech.roles r ON r.id = ur.rol_id AND r.activo = true
                         JOIN dimension_tech.rol_permisos rp ON rp.rol_id = r.id
                         JOIN dimension_tech.permisos permission ON permission.id = rp.permiso_id
                        WHERE ur.usuario_id = u.id AND ur.revocado_en IS NULL
                          AND (ur.sucursal_id = ? OR ur.sucursal_id IS NULL)
                          AND (rp.alcance = 'GLOBAL' OR (rp.alcance = 'SUCURSAL' AND ur.sucursal_id = ?))
                          AND permission.codigo = 'intervenciones.trabajar'
                   )
                 ORDER BY p.apellidos, p.nombres, e.legajo
                """, (rs, row) -> new Employee(rs.getObject("id", UUID.class),
                rs.getString("legajo"), rs.getString("nombres"), rs.getString("apellidos")), branchId, branchId);
    }

    @Transactional
    public Intervention create(SessionUser actor, UUID orderId, CreateIntervention command) {
        if (command == null || blank(command.type()) || blank(command.description())
                || !List.of("DIAGNOSTICO", "REPARACION", "MICROELECTRONICA", "PRUEBAS")
                    .contains(command.type().trim().toUpperCase(java.util.Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo y descripción de intervención válidos son obligatorios");
        }
        if (!blank(command.priority()) && !List.of("BAJA", "NORMAL", "ALTA", "URGENTE")
                .contains(command.priority().trim().toUpperCase(java.util.Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Prioridad de intervención inválida");
        }
        if (command.estimatedStart() != null && command.estimatedEnd() != null
                && command.estimatedEnd().isBefore(command.estimatedStart())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La fecha estimada de fin no puede ser anterior al inicio");
        }
        OrderScope order = loadOrder(orderId);
        auth.requirePermission(actor, "intervenciones.crear", order.branchId());
        if (order.finalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede intervenir una orden finalizada");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.orden_intervenciones
                    (id, orden_id, tipo_intervencion, descripcion, estado, prioridad,
                     inicio_estimado, fin_estimado, creado_por, creado_en)
                VALUES (?, ?, ?, ?, 'PENDIENTE', ?, ?, ?, ?, now())
                """, id, orderId, command.type().trim().toUpperCase(java.util.Locale.ROOT),
                command.description().trim(), defaultValue(command.priority(), "NORMAL"),
                command.estimatedStart() == null ? null : Timestamp.from(command.estimatedStart()),
                command.estimatedEnd() == null ? null : Timestamp.from(command.estimatedEnd()),
                actor.userId());
        audit(actor.userId(), "INTERVENCION_CREADA", id);
        return getInternal(id);
    }

    @Transactional
    public void assignParticipant(SessionUser actor, UUID interventionId, UUID employeeId, String function) {
        if (employeeId == null || blank(function)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empleado y función son obligatorios");
        InterventionScope scope = loadInterventionForUpdate(interventionId);
        auth.requirePermission(actor, "intervenciones.asignar", scope.branchId());
        if (scope.orderFinalState() || "COMPLETADA".equals(scope.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede asignar personal a una intervención u orden finalizada");
        }
        if (!List.of("TECNICO", "SUPERVISOR", "AYUDANTE").contains(function.trim().toUpperCase(java.util.Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Función de intervención inválida");
        }
        Integer employeeExists = jdbc.queryForObject("""
                SELECT count(*)
                  FROM dimension_tech.empleados e
                  JOIN dimension_tech.usuarios u ON u.empleado_id = e.id
                 WHERE e.id = ? AND e.fecha_egreso IS NULL
                   AND upper(e.estado_laboral) = 'ACTIVO' AND upper(u.estado) = 'ACTIVO'
                   AND EXISTS (
                       SELECT 1
                         FROM dimension_tech.usuario_roles ur
                         JOIN dimension_tech.roles r ON r.id = ur.rol_id AND r.activo = true
                         JOIN dimension_tech.rol_permisos rp ON rp.rol_id = r.id
                         JOIN dimension_tech.permisos p ON p.id = rp.permiso_id
                        WHERE ur.usuario_id = u.id AND ur.revocado_en IS NULL
                          AND (ur.sucursal_id = ? OR ur.sucursal_id IS NULL)
                          AND (rp.alcance = 'GLOBAL' OR (rp.alcance = 'SUCURSAL' AND ur.sucursal_id = ?))
                          AND p.codigo = 'intervenciones.trabajar'
                   )
                """, Integer.class, employeeId, scope.branchId(), scope.branchId());
        if (employeeExists == null || employeeExists == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El empleado no está vigente");
        }
        Integer alreadyAssigned = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.intervencion_participantes
                 WHERE intervencion_id = ? AND empleado_id = ? AND desasignado_en IS NULL
                """, Integer.class, interventionId, employeeId);
        if (alreadyAssigned != null && alreadyAssigned > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El empleado ya está asignado a esta intervención");
        }
        jdbc.update("""
                INSERT INTO dimension_tech.intervencion_participantes
                    (id, intervencion_id, empleado_id, funcion, asignado_por, asignado_en)
                VALUES (?, ?, ?, ?, ?, now())
                """, UUID.randomUUID(), interventionId, employeeId,
                function.trim().toUpperCase(java.util.Locale.ROOT), actor.userId());
        audit(actor.userId(), "TECNICO_ASIGNADO", interventionId);
    }

    @Transactional
    public Intervention start(SessionUser actor, UUID interventionId) {
        InterventionScope scope = loadInterventionForUpdate(interventionId);
        auth.requirePermission(actor, "intervenciones.trabajar", scope.branchId());
        if (scope.orderFinalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede trabajar sobre una orden finalizada");
        UUID employeeId = requireAssignedEmployee(actor, interventionId);
        if (!"PENDIENTE".equals(scope.state()) && !"PAUSADA".equals(scope.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La intervención no está pendiente ni pausada");
        }
        Instant now = Instant.now();
        jdbc.update("""
                UPDATE dimension_tech.orden_intervenciones
                   SET estado = 'EN_CURSO', iniciada_en = COALESCE(iniciada_en, ?)
                 WHERE id = ?
                """, Timestamp.from(now), interventionId);
        jdbc.update("""
                INSERT INTO dimension_tech.intervencion_periodos
                    (id, intervencion_id, empleado_id, inicio_en, tipo_periodo)
                VALUES (?, ?, ?, ?, 'TRABAJO')
                """, UUID.randomUUID(), interventionId, employeeId, Timestamp.from(now));
        audit(actor.userId(), "INTERVENCION_INICIADA", interventionId);
        return getInternal(interventionId);
    }

    @Transactional
    public Intervention pause(SessionUser actor, UUID interventionId, String reason) {
        InterventionScope scope = loadInterventionForUpdate(interventionId);
        auth.requirePermission(actor, "intervenciones.trabajar", scope.branchId());
        if (scope.orderFinalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede pausar una intervención de una orden finalizada");
        requireAssignedEmployee(actor, interventionId);
        if (!"EN_CURSO".equals(scope.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se puede pausar una intervención en curso");
        }
        Instant now = Instant.now();
        int closed = jdbc.update("""
                UPDATE dimension_tech.intervencion_periodos
                   SET fin_en = ?, motivo = ?
                 WHERE intervencion_id = ? AND fin_en IS NULL
                """, Timestamp.from(now), blankToNull(reason), interventionId);
        if (closed == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "No hay un período de trabajo abierto");
        jdbc.update("UPDATE dimension_tech.orden_intervenciones SET estado = 'PAUSADA' WHERE id = ?", interventionId);
        audit(actor.userId(), "INTERVENCION_PAUSADA", interventionId);
        return getInternal(interventionId);
    }

    @Transactional
    public Intervention complete(SessionUser actor, UUID interventionId, String notes) {
        InterventionScope scope = loadInterventionForUpdate(interventionId);
        auth.requirePermission(actor, "intervenciones.trabajar", scope.branchId());
        if (scope.orderFinalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede completar una intervención de una orden finalizada");
        requireAssignedEmployee(actor, interventionId);
        if (!"EN_CURSO".equals(scope.state()) && !"PAUSADA".equals(scope.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La intervención debe estar en curso o pausada");
        }
        Integer pendingCustody = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.inventario_custodias
                 WHERE intervencion_id = ? AND cantidad_pendiente > 0
                """, Integer.class, interventionId);
        if (pendingCustody != null && pendingCustody > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede completar la intervención: hay repuestos retirados que todavía deben consumirse, devolverse o pasar a cuarentena");
        }
        Integer activeReservations = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.inventario_reservas
                 WHERE intervencion_id = ? AND lower(estado) = 'activa'
                """, Integer.class, interventionId);
        if (activeReservations != null && activeReservations > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede completar la intervención: primero hay que retirar o liberar las reservas que siguen pendientes");
        }
        Integer unresolvedSpareParts = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.orden_repuestos
                 WHERE intervencion_id = ? AND estado <> 'CANCELADO'
                   AND (cantidad_reservada > 0 OR cantidad_faltante > 0 OR cantidad_retirada_pendiente > 0)
                """, Integer.class, interventionId);
        if (unresolvedSpareParts != null && unresolvedSpareParts > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede completar la intervención: quedan repuestos faltantes o retirados pendientes de resolución");
        }
        Instant now = Instant.now();
        int closedPeriods = jdbc.update("""
                UPDATE dimension_tech.intervencion_periodos
                   SET fin_en = COALESCE(fin_en, ?), motivo = COALESCE(motivo, ?)
                 WHERE intervencion_id = ? AND fin_en IS NULL
                """, Timestamp.from(now), blankToNull(notes), interventionId);
        if ("EN_CURSO".equals(scope.state()) && closedPeriods == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No hay un período de trabajo abierto para completar");
        }
        jdbc.update("""
                UPDATE dimension_tech.orden_intervenciones
                   SET estado = 'COMPLETADA', completada_en = ?
                 WHERE id = ?
                """, Timestamp.from(now), interventionId);
        audit(actor.userId(), "INTERVENCION_COMPLETADA", interventionId);
        return getInternal(interventionId);
    }

    @Transactional(readOnly = true)
    public Intervention get(SessionUser actor, UUID interventionId) {
        InterventionScope scope = loadIntervention(interventionId);
        auth.requirePermission(actor, "intervenciones.ver", scope.branchId());
        return getInternal(interventionId);
    }

    private UUID requireAssignedEmployee(SessionUser actor, UUID interventionId) {
        List<UUID> employees = jdbc.query("""
                SELECT u.empleado_id
                  FROM dimension_tech.usuarios u
                  JOIN dimension_tech.intervencion_participantes p ON p.empleado_id = u.empleado_id
                  JOIN dimension_tech.empleados e ON e.id = u.empleado_id
                 WHERE e.fecha_egreso IS NULL AND upper(e.estado_laboral) = 'ACTIVO'
                   AND u.id = ? AND p.intervencion_id = ? AND p.desasignado_en IS NULL
                   AND upper(u.estado) = 'ACTIVO' AND u.empleado_id IS NOT NULL
                """, (rs, row) -> rs.getObject(1, UUID.class), actor.userId(), interventionId);
        if (employees.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo un técnico asignado puede trabajar en esta intervención");
        }
        return employees.get(0);
    }

    private OrderScope loadOrder(UUID orderId) {
        List<OrderScope> rows = jdbc.query("""
                SELECT o.sucursal_id, eo.es_final
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE o.id = ?
                """, (rs, row) -> new OrderScope(rs.getObject(1, UUID.class), rs.getBoolean(2)), orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        return rows.get(0);
    }

    private InterventionScope loadIntervention(UUID id) {
        List<InterventionScope> rows = jdbc.query("""
                SELECT i.orden_id, i.estado, o.sucursal_id, eo.es_final
                  FROM dimension_tech.orden_intervenciones i
                  JOIN dimension_tech.ordenes o ON o.id = i.orden_id
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE i.id = ?
                """, (rs, row) -> new InterventionScope(rs.getObject(1, UUID.class),
                rs.getString(2), rs.getObject(3, UUID.class), rs.getBoolean(4)), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Intervención no encontrada");
        return rows.get(0);
    }

    private InterventionScope loadInterventionForUpdate(UUID id) {
        List<InterventionScope> rows = jdbc.query("""
                SELECT i.orden_id, i.estado, o.sucursal_id, eo.es_final
                  FROM dimension_tech.orden_intervenciones i
                  JOIN dimension_tech.ordenes o ON o.id = i.orden_id
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE i.id = ? FOR UPDATE OF i, o
                """, (rs, row) -> new InterventionScope(rs.getObject(1, UUID.class),
                rs.getString(2), rs.getObject(3, UUID.class), rs.getBoolean(4)), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Intervención no encontrada");
        return rows.get(0);
    }

    private Intervention getInternal(UUID id) {
        List<InterventionHeader> rows = jdbc.query("""
                SELECT id, orden_id, tipo_intervencion, descripcion, estado, prioridad,
                       iniciada_en, completada_en
                  FROM dimension_tech.orden_intervenciones WHERE id = ?
                """, (rs, row) -> new InterventionHeader(rs.getObject("id", UUID.class),
                rs.getObject("orden_id", UUID.class), rs.getString("tipo_intervencion"),
                rs.getString("descripcion"), rs.getString("estado"), rs.getString("prioridad"),
                rs.getTimestamp("iniciada_en") == null ? null : rs.getTimestamp("iniciada_en").toInstant(),
                rs.getTimestamp("completada_en") == null ? null : rs.getTimestamp("completada_en").toInstant()), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Intervención no encontrada");
        InterventionHeader header = rows.get(0);
        List<Participant> participants = jdbc.query("""
                SELECT e.id AS empleado_id, e.legajo, p.nombres, p.apellidos,
                       ip.funcion, ip.asignado_en, ip.desasignado_en
                  FROM dimension_tech.intervencion_participantes ip
                  JOIN dimension_tech.empleados e ON e.id = ip.empleado_id
                  JOIN dimension_tech.personas p ON p.id = e.persona_id
                 WHERE ip.intervencion_id = ?
                 ORDER BY ip.asignado_en, ip.id
                """, (rs, row) -> new Participant(rs.getObject("empleado_id", UUID.class),
                rs.getString("legajo"), rs.getString("nombres"), rs.getString("apellidos"),
                rs.getString("funcion"), rs.getTimestamp("asignado_en").toInstant(),
                rs.getTimestamp("desasignado_en") == null ? null : rs.getTimestamp("desasignado_en").toInstant()), id);
        List<WorkPeriod> periods = jdbc.query("""
                SELECT e.id AS empleado_id, p.nombres, p.apellidos,
                       ip.inicio_en, ip.fin_en, ip.tipo_periodo, ip.motivo
                  FROM dimension_tech.intervencion_periodos ip
                  JOIN dimension_tech.empleados e ON e.id = ip.empleado_id
                  JOIN dimension_tech.personas p ON p.id = e.persona_id
                 WHERE ip.intervencion_id = ?
                 ORDER BY ip.inicio_en, ip.id
                """, (rs, row) -> new WorkPeriod(rs.getObject("empleado_id", UUID.class),
                rs.getString("nombres"), rs.getString("apellidos"),
                rs.getTimestamp("inicio_en").toInstant(),
                rs.getTimestamp("fin_en") == null ? null : rs.getTimestamp("fin_en").toInstant(),
                rs.getString("tipo_periodo"), rs.getString("motivo")), id);
        return new Intervention(header.id(), header.orderId(), header.type(), header.description(),
                header.state(), header.priority(), header.startedAt(), header.completedAt(),
                participants, periods);
    }

    private void audit(UUID actor, String action, UUID interventionId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'INTERVENCIONES', 'orden_intervenciones', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, interventionId);
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }
    private String defaultValue(String value, String fallback) { return blank(value) ? fallback : value.trim().toUpperCase(java.util.Locale.ROOT); }

    private record OrderScope(UUID branchId, boolean finalState) {}
    private record InterventionScope(UUID orderId, String state, UUID branchId, boolean orderFinalState) {}
    public record WorkshopOrder(UUID id, String number, String statusCode, String priority,
                                Instant receivedAt, Instant promisedAt) {}
    public record Employee(UUID id, String employeeNumber, String firstName, String lastName) {}
    public record CreateIntervention(String type, String description, String priority,
                                     Instant estimatedStart, Instant estimatedEnd) {}
    private record InterventionHeader(UUID id, UUID orderId, String type, String description,
                                       String state, String priority, Instant startedAt, Instant completedAt) {}
    public record Participant(UUID employeeId, String employeeNumber, String firstName, String lastName,
                              String function, Instant assignedAt, Instant unassignedAt) {}
    public record WorkPeriod(UUID employeeId, String firstName, String lastName, Instant startedAt,
                             Instant finishedAt, String type, String reason) {}
    public record Intervention(UUID id, UUID orderId, String type, String description,
                               String state, String priority, Instant startedAt, Instant completedAt,
                               List<Participant> participants, List<WorkPeriod> workPeriods) {}
}
