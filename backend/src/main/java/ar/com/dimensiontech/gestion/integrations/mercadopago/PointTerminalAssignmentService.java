package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Administrative association between a Point and a local cash box. */
@Service
public class PointTerminalAssignmentService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final IntegrationProperties.MercadoPago properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MercadoPagoInstallation installation;

    private IntegrationProperties.MercadoPago settings() {
        return installation == null ? properties : installation.resolve(properties);
    }

    public PointTerminalAssignmentService(JdbcTemplate jdbc, AuthService auth, IntegrationProperties properties) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.properties = properties.mercadoPago();
    }

    @Transactional
    public Assignment link(SessionUser actor, LinkCommand command,
            PointTerminalDiscoveryService.Terminal discovered) {
        return save(actor, command, discovered, false);
    }

    @Transactional
    public Assignment register(SessionUser actor, LinkCommand command, String terminalId, String model) {
        auth.requireAdministrator(actor);
        lockConfiguration();
        return save(actor, command, new PointTerminalDiscoveryService.Terminal(
                terminalId, model, null, null, null, null), true);
    }

    private Assignment save(SessionUser actor, LinkCommand command,
            PointTerminalDiscoveryService.Terminal discovered, boolean manual) {
        auth.requireAdministrator(actor);
        var config = requireActive();
        var environment = PointEnvironment.from(config.environment());
        if (command == null || command.branchId() == null || command.boxId() == null
                || discovered == null || discovered.id() == null || discovered.id().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sucursal, caja y terminal son obligatorias");
        }

        List<Integration> integrations = jdbc.query("""
                SELECT id, cuenta_externa_ref
                  FROM dimension_tech.configuracion_integraciones
                 WHERE upper(proveedor) = 'MERCADO_PAGO'
                   AND upper(producto) = 'POINT'
                   AND lower(ambiente) IN (?, ?)
                   AND upper(estado) IN ('ACTIVO','ACTIVA')
                   AND cuenta_externa_ref = ?
                """, (rs, n) -> new Integration(rs.getObject("id", UUID.class),
                        rs.getString("cuenta_externa_ref")), environment.apiName, environment.databaseName, config.accountReference());
        if (integrations.size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Debe existir una única configuración Mercado Pago Point activa para esta cuenta y entorno");
        }
        Integration integration = integrations.get(0);

        Integer boxMatches = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.cajas
                 WHERE id = ? AND sucursal_id = ? AND upper(estado) IN ('ACTIVA','ACTIVO')
                """, Integer.class, command.boxId(), command.branchId());
        if (boxMatches == null || boxMatches != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La caja no existe, no está activa o no pertenece a la sucursal indicada");
        }

        Integer existing = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.integraciones_terminales
                 WHERE configuracion_integracion_id = ? AND terminal_id_externo = ? AND activo = true
                """, Integer.class, integration.id(), discovered.id());
        if (existing != null && existing > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La terminal ya está vinculada a una caja. Desvinculala antes de reasignarla");
        }
        Integer boxOccupied = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.integraciones_terminales
                 WHERE caja_id = ? AND activo = true
                """, Integer.class, command.boxId());
        if (boxOccupied != null && boxOccupied > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La caja ya tiene una terminal activa. Desvinculala antes de asignar otra");
        }

        String state = manual ? "MANUAL" : "VERIFICADA";
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.integraciones_terminales
                        (id, configuracion_integracion_id, sucursal_id, caja_id,
                         terminal_id_externo, pos_id_externo, store_id_externo,
                         modelo, operating_mode, estado_vinculacion, verificado_en, activo)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CASE WHEN ? THEN NULL ELSE now() END, true)
                    """, id, integration.id(), command.branchId(), command.boxId(),
                    discovered.id(), discovered.posId(), discovered.storeId(),
                    discovered.model(), discovered.operatingMode(), state, manual);
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La terminal o la caja fue vinculada por otra operación concurrente");
        }
        audit(actor.userId(), manual ? "POINT_TERMINAL_MANUAL" : "POINT_TERMINAL_VINCULADA", id, command.branchId(), command.boxId());
        return new Assignment(id, command.branchId(), command.boxId(), discovered.id(),
                discovered.model(), discovered.operatingMode(), state, true);
    }

    @Transactional(readOnly = true)
    public List<Assignment> listAssignments(SessionUser actor) {
        auth.requireAdministrator(actor);
        var config = requireActive();
        var environment = PointEnvironment.from(config.environment());
        return jdbc.query("""
                SELECT it.id, it.sucursal_id, it.caja_id, it.terminal_id_externo,
                       it.modelo, it.operating_mode, it.estado_vinculacion, it.activo
                  FROM dimension_tech.integraciones_terminales it
                  JOIN dimension_tech.configuracion_integraciones ci
                    ON ci.id = it.configuracion_integracion_id
                 WHERE it.activo = true
                   AND upper(ci.proveedor) = 'MERCADO_PAGO'
                   AND upper(ci.producto) = 'POINT'
                   AND lower(ci.ambiente) IN (?, ?)
                   AND ci.cuenta_externa_ref = ?
                 ORDER BY it.sucursal_id, it.caja_id
                """, (rs, n) -> new Assignment(rs.getObject("id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getObject("caja_id", UUID.class),
                rs.getString("terminal_id_externo"), rs.getString("modelo"),
                rs.getString("operating_mode"), rs.getString("estado_vinculacion"),
                rs.getBoolean("activo")), environment.apiName, environment.databaseName, config.accountReference());
    }

    @Transactional
    public Assignment editManual(SessionUser actor, UUID id, String terminalId) {
        auth.requireAdministrator(actor);
        lockConfiguration();
        var config = requireActive();
        var environment = PointEnvironment.from(config.environment());
        var linked = jdbc.query("""
                SELECT it.sucursal_id, it.caja_id, it.modelo, it.operating_mode
                  FROM dimension_tech.integraciones_terminales it
                  JOIN dimension_tech.configuracion_integraciones ci ON ci.id = it.configuracion_integracion_id
                 WHERE it.id = ? AND it.activo AND it.estado_vinculacion = 'MANUAL'
                   AND upper(ci.proveedor) = 'MERCADO_PAGO' AND upper(ci.producto) = 'POINT'
                   AND upper(ci.estado) IN ('ACTIVO','ACTIVA') AND lower(ci.ambiente) IN (?, ?)
                   AND ci.cuenta_externa_ref = ?
                 FOR UPDATE OF it
                """, (rs, n) -> new Assignment(id, rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                terminalId, rs.getString(3), rs.getString(4), "MANUAL", true),
                id, environment.apiName, environment.databaseName, config.accountReference())
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No se encontró una terminal manual activa en esta cuenta y entorno"));
        auth.requirePermission(actor, ar.com.dimensiontech.gestion.configuration.ConfigurationAccess.MANAGE, linked.branchId());
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.terminal_operaciones t
                    JOIN dimension_tech.operaciones_pago op ON op.terminal_operacion_id = t.id
                    WHERE t.integracion_terminal_id = ? AND op.estado IN ('PENDIENTE_CONFIRMACION','RESULTADO_INCIERTO'))
                """, Boolean.class, id))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Resolvé el cobro pendiente antes de editar la terminal");
        }
        try {
            jdbc.update("UPDATE dimension_tech.integraciones_terminales SET terminal_id_externo = ? WHERE id = ?", terminalId, id);
        } catch (DuplicateKeyException duplicate) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El ID ya está vinculado a otra terminal");
        }
        audit(actor.userId(), "POINT_TERMINAL_EDITADA", id, linked.branchId(), linked.boxId());
        return linked;
    }

    @Transactional
    public void unlink(SessionUser actor, String externalTerminalId) {
        auth.requireAdministrator(actor);
        lockConfiguration();
        var config = requireActive();
        var environment = PointEnvironment.from(config.environment());
        if (externalTerminalId == null || externalTerminalId.isBlank() || externalTerminalId.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identificador de terminal inválido");
        }
        List<LinkedTerminal> rows = jdbc.query("""
                SELECT it.id, it.sucursal_id, it.caja_id
                  FROM dimension_tech.integraciones_terminales it
                  JOIN dimension_tech.configuracion_integraciones ci
                    ON ci.id = it.configuracion_integracion_id
                 WHERE it.terminal_id_externo = ? AND it.activo = true
                   AND upper(ci.proveedor) = 'MERCADO_PAGO'
                   AND upper(ci.producto) = 'POINT'
                   AND lower(ci.ambiente) IN (?, ?)
                   AND ci.cuenta_externa_ref = ?
                 FOR UPDATE OF it
                """, (rs, n) -> new LinkedTerminal(rs.getObject("id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getObject("caja_id", UUID.class)),
                externalTerminalId, environment.apiName, environment.databaseName, config.accountReference());
        if (rows.size() != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No existe una vinculación activa para esa terminal");
        }
        LinkedTerminal linked = rows.get(0);
        jdbc.update("""
                UPDATE dimension_tech.integraciones_terminales
                   SET activo = false, estado_vinculacion = 'DESVINCULADA'
                 WHERE id = ? AND activo = true
                """, linked.id());
        audit(actor.userId(), "POINT_TERMINAL_DESVINCULADA", linked.id(),
                linked.branchId(), linked.boxId());
    }

    void lockConfiguration() {
        if (installation != null) jdbc.execute("SELECT pg_advisory_xact_lock_shared(104, 1)");
    }

    private IntegrationProperties.MercadoPago requireActive() {
        var config = settings();
        if (config == null || !config.enabled() || PointEnvironment.from(config.environment()) == null
                || config.accountReference() == null || config.accountReference().isBlank()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Activá la cuenta de Mercado Pago antes de administrar terminales Point");
        }
        return config;
    }

    private void audit(UUID actor, String action, UUID entityId, UUID branchId, UUID boxId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id,
                     resultado, motivo, datos_despues, ocurrido_en)
                VALUES (?, ?, ?, 'INTEGRACIONES', 'integraciones_terminales', ?,
                        'EXITO', 'Configuración administrativa Point',
                        jsonb_build_object('sucursalId', ?, 'cajaId', ?), now())
                """, UUID.randomUUID(), actor, action, entityId, branchId, boxId);
    }

    public record LinkCommand(UUID branchId, UUID boxId) {}
    public record Assignment(UUID id, UUID branchId, UUID boxId, String terminalId,
            String model, String operatingMode, String state, boolean active) {}
    private record Integration(UUID id, String accountReference) {}
    private record LinkedTerminal(UUID id, UUID branchId, UUID boxId) {}
}
