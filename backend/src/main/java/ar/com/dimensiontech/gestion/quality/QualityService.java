package ar.com.dimensiontech.gestion.quality;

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
public class QualityService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public QualityService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional(readOnly = true)
    public List<QualityControl> list(SessionUser actor, UUID orderId) {
        OrderScope order = loadOrder(orderId);
        auth.requirePermission(actor, "calidad.ver", order.branchId());
        List<UUID> ids = jdbc.query("""
                SELECT id FROM dimension_tech.controles_calidad
                 WHERE orden_id = ? ORDER BY iniciado_en DESC, id DESC
                """, (rs, row) -> rs.getObject(1, UUID.class), orderId);
        return ids.stream().map(this::getInternal).toList();
    }

    @Transactional
    public QualityControl create(SessionUser actor, UUID orderId, UUID interventionId) {
        OrderScope order = loadOrderForUpdate(orderId);
        auth.requirePermission(actor, "calidad.crear", order.branchId());
        if (order.finalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede abrir un control de calidad sobre una orden finalizada");
        Integer openControls = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.controles_calidad
                 WHERE orden_id = ? AND finalizado_en IS NULL
                """, Integer.class, orderId);
        if (openControls != null && openControls > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La orden ya tiene un control de calidad pendiente");
        }
        UUID reviewerEmployee = activeEmployee(actor.userId());
        if (interventionId != null) {
            Integer intervention = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.orden_intervenciones
                     WHERE id = ? AND orden_id = ?
                    """, Integer.class, interventionId, orderId);
            if (intervention == null || intervention == 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La intervención no pertenece a esta orden");
            }
        }
        List<CatalogTest> tests = jdbc.query("""
                SELECT id, obligatoria_por_defecto
                  FROM dimension_tech.catalogo_pruebas
                 WHERE activa = true
                 ORDER BY categoria, nombre
                """, (rs, row) -> new CatalogTest(rs.getObject("id", UUID.class),
                rs.getBoolean("obligatoria_por_defecto")));
        if (tests.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No hay pruebas activas en el catálogo de calidad");
        UUID controlId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.controles_calidad
                    (id, orden_id, intervencion_id, tipo_control, resultado_general,
                     tecnico_revisor_id, iniciado_en)
                VALUES (?, ?, ?, 'PRE_ENTREGA', 'PENDIENTE', ?, ?)
                """, controlId, orderId, interventionId, reviewerEmployee, Timestamp.from(now));
        for (CatalogTest test : tests) {
            jdbc.update("""
                    INSERT INTO dimension_tech.resultados_pruebas
                        (id, control_calidad_id, catalogo_prueba_id, resultado,
                         obligatorio_en_este_caso, probado_por, probado_en)
                    VALUES (?, ?, ?, 'PENDIENTE', ?, ?, ?)
                    """, UUID.randomUUID(), controlId, test.id(), test.mandatory(),
                    reviewerEmployee, Timestamp.from(now));
        }
        audit(actor.userId(), "CONTROL_CALIDAD_CREADO", controlId);
        return getInternal(controlId);
    }

    @Transactional
    public QualityResult recordResult(SessionUser actor, UUID controlId, UUID resultId,
                                      RecordResult command) {
        ControlScope control = loadControlForUpdate(controlId);
        auth.requirePermission(actor, "calidad.registrar", control.branchId());
        if (control.orderFinalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pueden registrar pruebas de una orden finalizada");
        if (control.finishedAt() != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "El control de calidad ya fue finalizado");
        if (command == null || !List.of("APROBADO", "FALLIDO", "NO_APLICA").contains(command.result())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Resultado inválido");
        }
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.resultados_pruebas
                 WHERE id = ? AND control_calidad_id = ?
                """, Integer.class, resultId, controlId);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La prueba no pertenece a este control");
        UUID testerEmployee = activeEmployee(actor.userId());
        jdbc.update("""
                UPDATE dimension_tech.resultados_pruebas
                   SET resultado = ?, observaciones = ?, probado_por = ?, probado_en = now()
                 WHERE id = ?
                """, command.result(), blankToNull(command.notes()), testerEmployee, resultId);
        audit(actor.userId(), "RESULTADO_PRUEBA_REGISTRADO", resultId);
        return getResult(resultId);
    }

    @Transactional
    public QualityControl finalizeControl(SessionUser actor, UUID controlId) {
        ControlScope control = loadControlForUpdate(controlId);
        auth.requirePermission(actor, "calidad.finalizar", control.branchId());
        if (control.orderFinalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede finalizar calidad sobre una orden ya entregada");
        if (control.finishedAt() != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "El control ya fue finalizado");
        Integer pending = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.resultados_pruebas
                 WHERE control_calidad_id = ? AND obligatorio_en_este_caso = true
                   AND resultado = 'PENDIENTE'
                """, Integer.class, controlId);
        if (pending != null && pending > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Faltan pruebas obligatorias por registrar");
        }
        Integer failures = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.resultados_pruebas
                 WHERE control_calidad_id = ? AND obligatorio_en_este_caso = true
                   AND resultado IN ('FALLIDO', 'NO_APLICA')
                """, Integer.class, controlId);
        String result = failures != null && failures > 0 ? "RECHAZADO" : "APROBADO";
        jdbc.update("""
                UPDATE dimension_tech.controles_calidad
                   SET resultado_general = ?, finalizado_en = now()
                 WHERE id = ?
                """, result, controlId);
        audit(actor.userId(), "CONTROL_CALIDAD_FINALIZADO", controlId);
        return getInternal(controlId);
    }

    @Transactional
    public QualityControl approveException(SessionUser actor, UUID controlId, String reason) {
        ControlScope control = loadControlForUpdate(controlId);
        auth.requirePermission(actor, "calidad.excepcion", control.branchId());
        if (control.orderFinalState()) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede aprobar una excepción sobre una orden finalizada");
        if (blank(reason)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El motivo de excepción es obligatorio");
        if (!"RECHAZADO".equals(control.result())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se puede aprobar una excepción sobre un control rechazado");
        }
        jdbc.update("""
                UPDATE dimension_tech.controles_calidad
                   SET resultado_general = 'APROBADO_EXC', excepcion_aprobada_por = ?,
                       motivo_excepcion = ?, finalizado_en = COALESCE(finalizado_en, now())
                 WHERE id = ?
                """, actor.userId(), reason.trim(), controlId);
        audit(actor.userId(), "EXCEPCION_CALIDAD_APROBADA", controlId);
        return getInternal(controlId);
    }

    @Transactional(readOnly = true)
    public QualityControl get(SessionUser actor, UUID controlId) {
        ControlScope control = loadControl(controlId);
        auth.requirePermission(actor, "calidad.ver", control.branchId());
        return getInternal(controlId);
    }

    private QualityControl getInternal(UUID controlId) {
        List<QualityControl> rows = jdbc.query("""
                SELECT id, orden_id, intervencion_id, tipo_control, resultado_general,
                       tecnico_revisor_id, excepcion_aprobada_por, motivo_excepcion,
                       iniciado_en, finalizado_en
                  FROM dimension_tech.controles_calidad WHERE id = ?
                """, (rs, row) -> new QualityControl(rs.getObject("id", UUID.class),
                rs.getObject("orden_id", UUID.class), rs.getObject("intervencion_id", UUID.class),
                rs.getString("tipo_control"), rs.getString("resultado_general"),
                rs.getObject("tecnico_revisor_id", UUID.class),
                rs.getObject("excepcion_aprobada_por", UUID.class), rs.getString("motivo_excepcion"),
                rs.getTimestamp("iniciado_en").toInstant(),
                rs.getTimestamp("finalizado_en") == null ? null : rs.getTimestamp("finalizado_en").toInstant(),
                List.of()), controlId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Control de calidad no encontrado");
        QualityControl control = rows.get(0);
        List<QualityResult> results = jdbc.query("""
                SELECT rp.id, rp.catalogo_prueba_id, cp.codigo, cp.nombre, rp.resultado,
                       rp.obligatorio_en_este_caso, rp.observaciones, rp.probado_por, rp.probado_en
                  FROM dimension_tech.resultados_pruebas rp
                  JOIN dimension_tech.catalogo_pruebas cp ON cp.id = rp.catalogo_prueba_id
                 WHERE rp.control_calidad_id = ?
                 ORDER BY cp.categoria, cp.nombre
                """, (rs, row) -> new QualityResult(rs.getObject("id", UUID.class),
                rs.getObject("catalogo_prueba_id", UUID.class), rs.getString("codigo"),
                rs.getString("nombre"), rs.getString("resultado"),
                rs.getBoolean("obligatorio_en_este_caso"), rs.getString("observaciones"),
                rs.getObject("probado_por", UUID.class), rs.getTimestamp("probado_en").toInstant()), controlId);
        return new QualityControl(control.id(), control.orderId(), control.interventionId(),
                control.type(), control.result(), control.reviewerEmployeeId(),
                control.exceptionApprovedBy(), control.exceptionReason(), control.startedAt(),
                control.finishedAt(), results);
    }

    private QualityResult getResult(UUID resultId) {
        return jdbc.queryForObject("""
                SELECT rp.id, rp.catalogo_prueba_id, cp.codigo, cp.nombre, rp.resultado,
                       rp.obligatorio_en_este_caso, rp.observaciones, rp.probado_por, rp.probado_en
                  FROM dimension_tech.resultados_pruebas rp
                  JOIN dimension_tech.catalogo_pruebas cp ON cp.id = rp.catalogo_prueba_id
                 WHERE rp.id = ?
                """, (rs, row) -> new QualityResult(rs.getObject("id", UUID.class),
                rs.getObject("catalogo_prueba_id", UUID.class), rs.getString("codigo"),
                rs.getString("nombre"), rs.getString("resultado"),
                rs.getBoolean("obligatorio_en_este_caso"), rs.getString("observaciones"),
                rs.getObject("probado_por", UUID.class), rs.getTimestamp("probado_en").toInstant()), resultId);
    }

    private OrderScope loadOrderForUpdate(UUID orderId) {
        List<OrderScope> rows = jdbc.query("""
                SELECT o.sucursal_id, eo.es_final
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE o.id = ? FOR UPDATE OF o
                """, (rs, row) -> new OrderScope(rs.getObject(1, UUID.class),
                rs.getBoolean(2)), orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        return rows.get(0);
    }

    private OrderScope loadOrder(UUID orderId) {
        List<OrderScope> rows = jdbc.query("""
                SELECT o.sucursal_id, eo.es_final
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE o.id = ?
                """, (rs, row) -> new OrderScope(rs.getObject("sucursal_id", UUID.class),
                rs.getBoolean("es_final")), orderId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        return rows.get(0);
    }

    private ControlScope loadControl(UUID controlId) {
        List<ControlScope> rows = jdbc.query("""
                SELECT c.orden_id, c.resultado_general, c.finalizado_en, o.sucursal_id, eo.es_final
                  FROM dimension_tech.controles_calidad c
                  JOIN dimension_tech.ordenes o ON o.id = c.orden_id
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE c.id = ?
                """, (rs, row) -> new ControlScope(rs.getObject("orden_id", UUID.class),
                rs.getString("resultado_general"),
                rs.getTimestamp("finalizado_en") == null ? null : rs.getTimestamp("finalizado_en").toInstant(),
                rs.getObject("sucursal_id", UUID.class), rs.getBoolean("es_final")), controlId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Control de calidad no encontrado");
        return rows.get(0);
    }

    private ControlScope loadControlForUpdate(UUID controlId) {
        List<ControlScope> rows = jdbc.query("""
                SELECT c.orden_id, c.resultado_general, c.finalizado_en, o.sucursal_id, eo.es_final
                  FROM dimension_tech.controles_calidad c
                  JOIN dimension_tech.ordenes o ON o.id = c.orden_id
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE c.id = ? FOR UPDATE OF c, o
                """, (rs, row) -> new ControlScope(rs.getObject("orden_id", UUID.class),
                rs.getString("resultado_general"),
                rs.getTimestamp("finalizado_en") == null ? null : rs.getTimestamp("finalizado_en").toInstant(),
                rs.getObject("sucursal_id", UUID.class), rs.getBoolean("es_final")), controlId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Control de calidad no encontrado");
        return rows.get(0);
    }

    private UUID activeEmployee(UUID userId) {
        List<UUID> employees = jdbc.query("""
                SELECT e.id FROM dimension_tech.usuarios u
                  JOIN dimension_tech.empleados e ON e.id = u.empleado_id
                 WHERE u.id = ? AND upper(u.estado) = 'ACTIVO'
                   AND upper(e.estado_laboral) = 'ACTIVO' AND e.fecha_egreso IS NULL
                """, (rs, row) -> rs.getObject(1, UUID.class), userId);
        if (employees.isEmpty()) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El revisor debe ser un empleado vigente");
        return employees.get(0);
    }

    private void audit(UUID actor, String action, UUID entityId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'CALIDAD', 'controles_calidad', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, entityId);
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }

    private record OrderScope(UUID branchId, boolean finalState) {}
    private record CatalogTest(UUID id, boolean mandatory) {}
    private record ControlScope(UUID orderId, String result, Instant finishedAt, UUID branchId, boolean orderFinalState) {}
    public record RecordResult(String result, String notes) {}
    public record QualityResult(UUID id, UUID catalogTestId, String code, String name,
                                String result, boolean mandatory, String notes,
                                UUID testedBy, Instant testedAt) {}
    public record QualityControl(UUID id, UUID orderId, UUID interventionId, String type,
                                 String result, UUID reviewerEmployeeId, UUID exceptionApprovedBy,
                                 String exceptionReason, Instant startedAt, Instant finishedAt,
                                 List<QualityResult> results) {}
}
