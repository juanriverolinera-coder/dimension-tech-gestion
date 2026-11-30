package ar.com.dimensiontech.gestion.auth;

import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.security.SecureRandom;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final Duration LOCK_DURATION = Duration.ofMinutes(15);
    private static final long MAX_SESSION_HOURS = 12;
    private static final long MAX_IDLE_MINUTES = 60;
    private static final Duration TEMPORARY_CREDENTIAL_DURATION = Duration.ofHours(24);
    private static final String ACTIVE = "ACTIVO";
    private static final String INACTIVE = "INACTIVO";
    private static final char[] TEMP_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%".toCharArray();

    private final JdbcTemplate jdbc;
    private final CredentialEncoder credentials;
    private final SessionTokenGenerator tokens;
    private final SecureRandom random = new SecureRandom();

    @Value("${dimension-tech.auth.max-failed-attempts:5}")
    private int maxFailedAttempts;
    @Value("${dimension-tech.auth.lock-minutes:15}")
    private long lockMinutes;
    @Value("${dimension-tech.auth.session-max-hours:12}")
    private long sessionMaxHours;
    @Value("${dimension-tech.auth.session-idle-minutes:60}")
    private long sessionIdleMinutes;
    @Value("${dimension-tech.auth.temporary-credential-hours:24}")
    private long temporaryCredentialHours;

    public AuthService(JdbcTemplate jdbc, CredentialEncoder credentials, SessionTokenGenerator tokens) {
        this.jdbc = jdbc;
        this.credentials = credentials;
        this.tokens = tokens;
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public LoginResult login(String email, String password) {
        return loginInternal(email, password, null, null, null, null, false);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public LoginResult login(String email, String password, String deviceFingerprint,
                             String deviceName, String devicePlatform, String pairingCode) {
        return loginInternal(email, password, deviceFingerprint, deviceName, devicePlatform, pairingCode, true);
    }

    private LoginResult loginInternal(String email, String password, String deviceFingerprint,
                                      String deviceName, String devicePlatform, String pairingCode,
                                      boolean enforceDevice) {
        String normalized = normalizeEmail(email);
        Instant now = Instant.now();
        List<UserRow> rows = jdbc.query("""
                SELECT id, empleado_id, hash_credencial, estado, mfa_obligatorio, debe_cambiar_credencial,
                       credencial_temporal_hasta, intentos_fallidos, bloqueado_hasta
                  FROM dimension_tech.usuarios
                 WHERE lower(email_login) = lower(?)
                 FOR UPDATE
                """, (rs, n) -> mapUser(rs), normalized);

        byte[] loginHash = tokens.digest(normalized);
        if (rows.isEmpty()) {
            recordAttempt(loginHash, null, "FALLIDO", now);
            throw unauthorized();
        }

        UserRow user = rows.get(0);
        if (!ACTIVE.equalsIgnoreCase(user.state)) {
            recordAttempt(loginHash, user.id, "CUENTA_INACTIVA", now);
            throw unauthorized();
        }
        if (user.mfaRequired) {
            recordAttempt(loginHash, user.id, "MFA_REQUERIDO", now);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "La cuenta requiere segundo factor; el acceso queda bloqueado hasta habilitar MFA");
        }
        if (user.lockedUntil != null && user.lockedUntil.isAfter(now)) {
            recordAttempt(loginHash, user.id, "BLOQUEADO", now);
            throw new ResponseStatusException(HttpStatus.LOCKED, "Cuenta temporalmente bloqueada");
        }
        if (user.mustChange && (user.temporaryUntil == null || !user.temporaryUntil.isAfter(now))) {
            recordAttempt(loginHash, user.id, "CREDENCIAL_TEMPORAL_VENCIDA", now);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "La credencial provisional venció. Solicitá al administrador un blanqueo.");
        }

        if (!credentials.matches(password, user.passwordHash)) {
            int attempts = user.failedAttempts + 1;
            Instant lockedUntil = attempts >= maxFailedAttempts
                    ? now.plus(Duration.ofMinutes(lockMinutes)) : null;
            jdbc.update("""
                    UPDATE dimension_tech.usuarios
                       SET intentos_fallidos = ?, bloqueado_hasta = ?, ultimo_intento_fallido_en = ?
                     WHERE id = ?
                    """, attempts, timestamp(lockedUntil), timestamp(now), user.id);
            recordAttempt(loginHash, user.id, "FALLIDO", now);
            audit(user.id, "LOGIN_FALLIDO", "SEGURIDAD", "usuarios", user.id, "FALLIDO", null);
            if (lockedUntil != null) {
                throw new ResponseStatusException(HttpStatus.LOCKED, "Cuenta bloqueada por intentos fallidos");
            }
            throw unauthorized();
        }

        jdbc.update("""
                UPDATE dimension_tech.usuarios
                   SET intentos_fallidos = 0, bloqueado_hasta = NULL,
                       ultimo_intento_fallido_en = NULL, ultimo_acceso_en = ?
                 WHERE id = ?
                """, timestamp(now), user.id);
        UUID deviceId = null;
        if (enforceDevice && user.employeeId != null && !hasAdministratorRole(user.id)) {
            deviceId = resolveEmployeeDevice(user.id, deviceFingerprint, deviceName, devicePlatform, pairingCode, now);
        }
        String rawToken = tokens.generate();
        UUID sessionId = UUID.randomUUID();
        Instant expiresAt = now.plus(sessionMaximumDuration(sessionMaxHours));
        jdbc.update("""
                INSERT INTO dimension_tech.sesiones
                    (id, usuario_id, token_hash, dispositivo_id, creada_en, expira_en, ultima_actividad_en)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, sessionId, user.id, tokens.digest(rawToken), deviceId,
                timestamp(now), timestamp(expiresAt), timestamp(now));
        recordAttempt(loginHash, user.id, "EXITO", now);
        audit(user.id, "LOGIN_EXITOSO", "SEGURIDAD", "sesiones", sessionId, "EXITO", null);
        return new LoginResult(rawToken, sessionId, expiresAt, user.mustChange);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public SessionUser authenticate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) throw unauthorized();
        byte[] tokenHash = tokens.digest(rawToken);
        long idleMinutes = idleTimeout(sessionIdleMinutes).toMinutes();
        long maximumHours = sessionMaximumDuration(sessionMaxHours).toHours();
        List<SessionUser> rows = jdbc.query("""
                UPDATE dimension_tech.sesiones s
                   SET ultima_actividad_en = now()
                  FROM dimension_tech.usuarios u
                 WHERE u.id = s.usuario_id
                   AND s.token_hash = ?
                   AND s.revocada_en IS NULL
                   AND s.expira_en > now()
                   AND s.creada_en > now() - make_interval(hours => ?::int)
                   AND s.ultima_actividad_en > now() - make_interval(mins => ?::int)
                   AND upper(u.estado) = 'ACTIVO'
                   AND (
                     u.empleado_id IS NULL OR s.dispositivo_id IS NULL
                     OR EXISTS (
                       SELECT 1
                         FROM dimension_tech.dispositivos_terminales d
                         JOIN dimension_tech.usuario_sucursal_asignaciones a
                           ON a.usuario_id = u.id AND a.revocado_en IS NULL
                         JOIN dimension_tech.usuario_roles ur
                           ON ur.usuario_id = u.id AND ur.es_puesto = true AND ur.revocado_en IS NULL
                         JOIN dimension_tech.roles r ON r.id = ur.rol_id AND r.activo = true
                         JOIN dimension_tech.asignaciones_laborales la
                           ON la.empleado_id = u.empleado_id AND la.vigente_desde <= CURRENT_DATE
                           AND (la.vigente_hasta IS NULL OR la.vigente_hasta >= CURRENT_DATE)
                          AND la.sucursal_id = a.sucursal_id AND la.puesto_id = ur.puesto_id
                         JOIN dimension_tech.puesto_roles pr
                           ON pr.puesto_id = la.puesto_id AND pr.rol_id = ur.rol_id AND pr.activo = true
                         JOIN dimension_tech.sucursales b ON b.id = a.sucursal_id
                        WHERE d.id = s.dispositivo_id
                          AND d.revocado_en IS NULL
                          AND d.sucursal_id = a.sucursal_id
                          AND d.sucursal_id = ur.sucursal_id
                          AND (
                            (upper(d.puesto_codigo) = 'RECEPCION' AND upper(r.codigo) = 'RECEPCION')
                            OR (upper(d.puesto_codigo) = 'TALLER_TECNICO'
                                AND upper(r.codigo) IN ('TALLER_TECNICO', 'TECNICO', 'TALLER'))
                            OR (upper(d.puesto_codigo) = 'INVENTARIO_COMPRAS'
                                AND upper(r.codigo) IN ('INVENTARIO_COMPRAS', 'INVENTARIO', 'COMPRAS'))
                            OR (upper(d.puesto_codigo) = 'CAJA_VENTAS'
                                AND upper(r.codigo) IN ('CAJA_VENTAS', 'CAJA', 'VENTAS'))
                            OR (upper(d.puesto_codigo) = 'TESORERIA' AND upper(r.codigo) = 'TESORERIA')
                          )
                          AND upper(b.estado) IN ('ACTIVO', 'ACTIVA')
                     )
                   )
                RETURNING s.id AS session_id, u.id AS user_id, u.email_login,
                          u.debe_cambiar_credencial
                """, (rs, n) -> new SessionUser(
                    rs.getObject("session_id", UUID.class),
                    rs.getObject("user_id", UUID.class),
                    rs.getString("email_login"),
                    rs.getBoolean("debe_cambiar_credencial")),
                tokenHash, maximumHours, idleMinutes);
        if (rows.isEmpty()) {
            List<ExpiredSession> expired = jdbc.query("""
                    UPDATE dimension_tech.sesiones
                       SET revocada_en = now(),
                           motivo_revocacion = CASE
                               WHEN creada_en <= now() - make_interval(hours => ?::int)
                                 OR expira_en <= now() THEN 'DURACION_MAXIMA'
                               ELSE 'INACTIVIDAD'
                           END
                     WHERE token_hash = ?
                       AND revocada_en IS NULL
                       AND (creada_en <= now() - make_interval(hours => ?::int)
                            OR expira_en <= now()
                            OR ultima_actividad_en <= now() - make_interval(mins => ?::int))
                    RETURNING id, usuario_id, motivo_revocacion
                    """, (rs, n) -> new ExpiredSession(
                        rs.getObject("id", UUID.class),
                        rs.getObject("usuario_id", UUID.class),
                        rs.getString("motivo_revocacion")),
                    maximumHours, tokenHash, maximumHours, idleMinutes);
            for (ExpiredSession session : expired) {
                audit(session.userId(), "SESION_EXPIRADA", "SEGURIDAD", "sesiones",
                        session.sessionId(), "EXITO", session.reason());
            }
            throw unauthorized();
        }
        return rows.get(0);
    }

    @Transactional(readOnly = true)
    public List<String> effectivePermissions(SessionUser actor, UUID branchId) {
        ensureCredentialChanged(actor);
        if (hasAdministratorRole(actor.userId())) {
            return jdbc.query("""
                    SELECT codigo FROM dimension_tech.permisos ORDER BY codigo
                    """, (rs, row) -> rs.getString(1));
        }
        if (!hasAdministratorRole(actor.userId())) {
            UUID assignedBranch = findActiveEmployeeBranch(actor.userId());
            if (assignedBranch == null) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "El empleado no tiene una sucursal activa asignada por Administración");
            }
            if (branchId != null && !assignedBranch.equals(branchId)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "El empleado solo puede operar en su sucursal asignada");
            }
            branchId = assignedBranch;
        }
        if (branchId == null) {
            List<UUID> activeBranches = jdbc.query("""
                    SELECT id FROM dimension_tech.sucursales
                     WHERE upper(estado) IN ('ACTIVO', 'ACTIVA')
                    """, (rs, row) -> rs.getObject(1, UUID.class));
            if (!activeBranches.isEmpty()) {
                java.util.TreeSet<String> union = new java.util.TreeSet<>();
                for (UUID branch : activeBranches) union.addAll(effectivePermissions(actor, branch));
                return List.copyOf(union);
            }
        }
        boolean puestoExclusivo = !hasAdministratorRole(actor.userId()) && isEmployeeAccount(actor.userId());
        return jdbc.query("""
                SELECT p.codigo
                  FROM dimension_tech.permisos p
                 WHERE (
                    EXISTS (
                      SELECT 1 FROM dimension_tech.usuario_permisos up
                       WHERE up.usuario_id = ? AND up.permiso_id = p.id
                         AND up.efecto = 'PERMITIR'
                         AND (up.sucursal_id IS NULL OR up.sucursal_id = ?)
                         AND (up.vence_en IS NULL OR up.vence_en > now())
                         AND ? = false
                    )
                    OR EXISTS (
                      SELECT 1
                        FROM dimension_tech.usuario_roles ur
                        JOIN dimension_tech.roles r ON r.id = ur.rol_id
                        LEFT JOIN dimension_tech.asignaciones_laborales la
                          ON la.empleado_id = (SELECT empleado_id FROM dimension_tech.usuarios WHERE id = ur.usuario_id)
                         AND la.vigente_desde <= CURRENT_DATE
                          AND (la.vigente_hasta IS NULL OR la.vigente_hasta >= CURRENT_DATE)
                          AND la.sucursal_id = ur.sucursal_id
                       LEFT JOIN dimension_tech.puesto_roles pr
                          ON pr.puesto_id = la.puesto_id AND pr.rol_id = ur.rol_id AND pr.activo = true
                       JOIN dimension_tech.rol_permisos rp ON rp.rol_id = r.id
                       WHERE ur.usuario_id = ? AND ur.revocado_en IS NULL AND r.activo = true
                         AND (? = false OR (ur.es_puesto = true AND ur.puesto_id = la.puesto_id AND pr.rol_id = ur.rol_id))
                         AND rp.permiso_id = p.id
                         AND (rp.alcance = 'GLOBAL' OR
                              (rp.alcance = 'SUCURSAL' AND ur.sucursal_id = ?))
                    )
                 )
                 AND NOT EXISTS (
                    SELECT 1 FROM dimension_tech.usuario_permisos denied
                     WHERE denied.usuario_id = ? AND denied.permiso_id = p.id
                       AND denied.efecto = 'DENEGAR'
                       AND (denied.sucursal_id IS NULL OR denied.sucursal_id = ?)
                       AND (denied.vence_en IS NULL OR denied.vence_en > now())
                       AND ? = false
                 )
                 ORDER BY p.codigo
                """, (rs, n) -> rs.getString(1),
                actor.userId(), branchId, puestoExclusivo,
                actor.userId(), puestoExclusivo, branchId,
                actor.userId(), branchId, puestoExclusivo);
    }

    @Transactional(readOnly = true)
    public void requirePermission(SessionUser actor, String permissionCode, UUID branchId) {
        if (!effectivePermissions(actor, branchId).contains(permissionCode)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tenés permiso para esta operación");
        }
    }

    @Transactional(readOnly = true)
    public void requireAdministrator(SessionUser actor) {
        ensureCredentialChanged(actor);
        if (!hasAdministratorRole(actor.userId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Esta operación está reservada a administradores");
        }
    }

    @Transactional
    public void logout(SessionUser actor) {
        jdbc.update("""
                UPDATE dimension_tech.sesiones
                   SET revocada_en = now(), motivo_revocacion = 'CIERRE_USUARIO'
                 WHERE id = ? AND usuario_id = ? AND revocada_en IS NULL
                """, actor.sessionId(), actor.userId());
        audit(actor.userId(), "LOGOUT", "SEGURIDAD", "sesiones", actor.sessionId(), "EXITO", null);
    }

    @Transactional
    public void changeOwnPassword(SessionUser actor, String currentPassword, String newPassword) {
        validateNewPassword(newPassword);
        UserRow user = loadUserForUpdate(actor.userId());
        if (!credentials.matches(currentPassword, user.passwordHash)) throw unauthorized();
        jdbc.update("""
                UPDATE dimension_tech.usuarios
                   SET hash_credencial = ?, debe_cambiar_credencial = false,
                       credencial_temporal_hasta = NULL, credencial_actualizada_en = now(),
                       intentos_fallidos = 0, bloqueado_hasta = NULL,
                       ultimo_intento_fallido_en = NULL
                 WHERE id = ?
                """, credentials.encode(newPassword), actor.userId());
        jdbc.update("""
                UPDATE dimension_tech.sesiones
                   SET revocada_en = now(), motivo_revocacion = 'CLAVE_ACTUALIZADA'
                 WHERE usuario_id = ? AND id <> ? AND revocada_en IS NULL
                """, actor.userId(), actor.sessionId());
        audit(actor.userId(), "CAMBIO_CREDENCIAL", "SEGURIDAD", "usuarios", actor.userId(), "EXITO", null);
    }

    @Transactional
    public void assignEmployeeAtHire(SessionUser actor, UUID employeeId, UUID branchId,
                                     UUID positionId, java.time.LocalDate hireDate) {
        requireAdmin(actor);
        if (employeeId == null || branchId == null || positionId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Empleado, sucursal y puesto laboral son obligatorios");
        }
        List<UUID> employees = jdbc.query("""
                SELECT id FROM dimension_tech.empleados
                 WHERE id = ? AND fecha_egreso IS NULL AND upper(estado_laboral) = 'ACTIVO'
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), employeeId);
        if (employees.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El empleado debe estar activo para asignarle sucursal y puesto");
        }
        List<UUID> activeBranches = jdbc.query("""
                SELECT id FROM dimension_tech.sucursales
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), branchId);
        if (activeBranches.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La sucursal no existe o no está habilitada");
        }
        PositionMapping mapping = findActivePositionMapping(positionId);
        if (mapping == null || isAdministratorRole(mapping.roleId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El puesto no está activo o no tiene un perfil operativo de permisos asignado");
        }
        java.time.LocalDate effectiveDate = hireDate == null
                ? java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires"))
                : hireDate;
        Integer existing = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde <= ?
                   AND (vigente_hasta IS NULL OR vigente_hasta >= ?)
                """, Integer.class, employeeId, java.sql.Date.valueOf(effectiveDate),
                java.sql.Date.valueOf(effectiveDate));
        if (existing != null && existing > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El empleado ya tiene una asignación laboral vigente en la fecha indicada");
        }
        Integer futureHireAssignments = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde > ?
                   AND (vigente_hasta IS NULL OR vigente_hasta >= vigente_desde)
                """, Integer.class, employeeId, java.sql.Date.valueOf(effectiveDate));
        if (futureHireAssignments != null && futureHireAssignments > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El empleado tiene una asignación futura que se superpondría con la nueva vigencia");
        }
        jdbc.update("""
                INSERT INTO dimension_tech.asignaciones_laborales
                    (id, empleado_id, sucursal_id, area_id, puesto_id, jornada, vigente_desde, motivo_cambio)
                VALUES (?, ?, ?, ?, ?, 'COMPLETA', ?, 'ALTA DE EMPLEADO')
                """, UUID.randomUUID(), employeeId, branchId, mapping.areaId(), positionId,
                java.sql.Date.valueOf(effectiveDate));
        audit(actor.userId(), "ASIGNACION_LABORAL_CREADA", "ADMINISTRACION",
                "empleados", employeeId, "EXITO",
                "Sucursal " + branchId + " · puesto " + positionId);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public CreatedUser createEmployeeUser(SessionUser actor, CreateUserCommand command) {
        requireAdmin(actor);
        String email = normalizeEmail(command.email());
        if (command.employeeId() == null || command.personId() == null || command.positionId() == null
                || command.branchId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Persona, empleado, puesto laboral y sucursal son obligatorios");
        }
        List<UUID> employeeRows = jdbc.query("""
                SELECT id FROM dimension_tech.empleados
                 WHERE id = ? AND persona_id = ? AND fecha_egreso IS NULL
                   AND upper(estado_laboral) = 'ACTIVO'
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class),
                command.employeeId(), command.personId());
        if (employeeRows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El empleado debe existir, pertenecer a la persona indicada y estar vigente");
        }
        List<UUID> activeBranches = jdbc.query("""
                SELECT id FROM dimension_tech.sucursales
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), command.branchId());
        if (activeBranches.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La sucursal no existe o no está habilitada");
        }
        PositionMapping mapping = findActivePositionMapping(command.positionId());
        if (mapping == null || isAdministratorRole(mapping.roleId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El puesto no está activo o no tiene un perfil operativo de permisos asignado");
        }
        List<EmploymentAssignment> existingAssignments = jdbc.query("""
                SELECT id, sucursal_id, area_id, puesto_id, jornada, supervisor_empleado_id
                  FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde <= CURRENT_DATE
                   AND (vigente_hasta IS NULL OR vigente_hasta >= CURRENT_DATE)
                 FOR UPDATE
                """, (rs, row) -> new EmploymentAssignment(
                    rs.getObject("id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                    rs.getObject("area_id", UUID.class), rs.getObject("puesto_id", UUID.class),
                    rs.getString("jornada"), rs.getObject("supervisor_empleado_id", UUID.class)),
                command.employeeId());
        Integer futureAssignments = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde > CURRENT_DATE
                   AND (vigente_hasta IS NULL OR vigente_hasta >= vigente_desde)
                """, Integer.class, command.employeeId());
        if (existingAssignments.size() > 1 || (futureAssignments != null && futureAssignments > 0)
                || (!existingAssignments.isEmpty()
                    && (!existingAssignments.get(0).branchId().equals(command.branchId())
                        || !existingAssignments.get(0).positionId().equals(command.positionId())))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El empleado tiene una asignación laboral vigente, duplicada o futura incompatible. Corregila desde Administración antes de crear el acceso.");
        }
        String temporary = generateTemporaryCredential();
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        Instant temporaryUntil = now.plus(Duration.ofHours(temporaryCredentialHours));
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.usuarios
                        (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                         mfa_obligatorio, credencial_actualizada_en, creado_en,
                         debe_cambiar_credencial, credencial_temporal_hasta)
                    VALUES (?, ?, ?, ?, ?, 'ACTIVO', false, ?, ?, true, ?)
                    """, userId, command.personId(), command.employeeId(), email,
                    credentials.encode(temporary), timestamp(now), timestamp(now), timestamp(temporaryUntil));
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El empleado o email ya tiene una cuenta");
        }
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto, puesto_id)
                VALUES (?, ?, ?, ?, ?, ?, true, ?)
                """, UUID.randomUUID(), userId, mapping.roleId(), command.branchId(),
                actor.userId(), timestamp(now), command.positionId());
        if (existingAssignments.isEmpty()) {
            jdbc.update("""
                    INSERT INTO dimension_tech.asignaciones_laborales
                        (id, empleado_id, sucursal_id, area_id, puesto_id, jornada, vigente_desde, motivo_cambio)
                    VALUES (?, ?, ?, ?, ?, 'COMPLETA', ?, 'ALTA DE ACCESO')
                    """, UUID.randomUUID(), command.employeeId(), command.branchId(),
                    mapping.areaId(), command.positionId(),
                    java.sql.Date.valueOf(java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires"))));
        }
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_sucursal_asignaciones
                    (id, usuario_id, sucursal_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), userId, command.branchId(), actor.userId(), timestamp(now));
        audit(actor.userId(), "USUARIO_CREADO", "SEGURIDAD", "usuarios", userId, "EXITO", null);
        return new CreatedUser(userId, email, temporary, temporaryUntil);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public EmployeeBranchTransfer transferEmployeeBranch(SessionUser actor, UUID targetUserId,
                                                          UUID newBranchId, String reason) {
        requireAdmin(actor);
        if (newBranchId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La sucursal de destino es obligatoria");
        }
        List<UUID> targetEmployeeIds = jdbc.query("""
                SELECT empleado_id FROM dimension_tech.usuarios WHERE id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), targetUserId);
        if (targetEmployeeIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado");
        }
        UUID employeeId = targetEmployeeIds.get(0);
        if (employeeId == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cuenta no está vinculada a un empleado operativo");
        }
        List<UUID> activeEmployeeRows = jdbc.query("""
                SELECT id FROM dimension_tech.empleados
                 WHERE id = ? AND upper(estado_laboral) = 'ACTIVO' AND fecha_egreso IS NULL
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), employeeId);
        List<UUID> targetBranchRows = jdbc.query("""
                SELECT id FROM dimension_tech.sucursales
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), newBranchId);
        if (targetBranchRows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La sucursal de destino no existe o no está habilitada");
        }
        UserRow target = loadUserForUpdate(targetUserId);
        if (!employeeId.equals(target.employeeId()) || activeEmployeeRows.isEmpty()
                || !"ACTIVO".equalsIgnoreCase(target.status())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La cuenta no está vinculada a un empleado activo");
        }
        if (hasAdministratorRole(targetUserId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Las cuentas de Administración no se transfieren como puestos operativos");
        }
        List<UUID> currentAssignments = jdbc.query("""
                SELECT sucursal_id FROM dimension_tech.usuario_sucursal_asignaciones
                 WHERE usuario_id = ? AND revocado_en IS NULL FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), targetUserId);
        if (currentAssignments.size() > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El empleado tiene asignaciones activas contradictorias; deben corregirse desde Administración");
        }
        UUID previousBranchId = currentAssignments.isEmpty() ? null : currentAssignments.get(0);
        if (newBranchId.equals(previousBranchId)) {
            return new EmployeeBranchTransfer(targetUserId, previousBranchId, newBranchId, false);
        }
        List<EmploymentAssignment> employment = jdbc.query("""
                SELECT id, sucursal_id, area_id, puesto_id, jornada, supervisor_empleado_id
                  FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde <= CURRENT_DATE
                   AND (vigente_hasta IS NULL OR vigente_hasta >= CURRENT_DATE)
                 FOR UPDATE
                """, (rs, row) -> new EmploymentAssignment(
                    rs.getObject("id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                    rs.getObject("area_id", UUID.class), rs.getObject("puesto_id", UUID.class),
                    rs.getString("jornada"), rs.getObject("supervisor_empleado_id", UUID.class)),
                employeeId);
        if (employment.size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El empleado debe tener exactamente un puesto laboral vigente antes de transferirlo");
        }
        Integer futureEmployment = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde > CURRENT_DATE
                   AND (vigente_hasta IS NULL OR vigente_hasta >= vigente_desde)
                """, Integer.class, employeeId);
        if (futureEmployment != null && futureEmployment > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El empleado tiene una asignación futura programada; corregirla antes de transferirlo");
        }
        EmploymentAssignment currentEmployment = employment.get(0);
        if (previousBranchId != null && !previousBranchId.equals(currentEmployment.branchId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La sucursal laboral no coincide con la sucursal operativa del empleado");
        }
        PositionMapping position = findActivePositionMapping(currentEmployment.positionId());
        List<CurrentRole> activeRoles = jdbc.query("""
                SELECT rol_id, puesto_id FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                 FOR UPDATE
                """, (rs, row) -> new CurrentRole(
                    rs.getObject("rol_id", UUID.class), rs.getObject("puesto_id", UUID.class)), targetUserId);
        if (position == null || activeRoles.size() != 1
                || !currentEmployment.positionId().equals(activeRoles.get(0).positionId())
                || !position.roleId().equals(activeRoles.get(0).roleId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El puesto laboral y el perfil de permisos no coinciden. Corregí la asignación desde Administración.");
        }
        Instant now = Instant.now();
        java.sql.Date today = java.sql.Date.valueOf(
                java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")));
        jdbc.update("""
                UPDATE dimension_tech.usuario_sucursal_asignaciones
                   SET revocado_en = ?, revocado_por = ?, motivo = ?
                 WHERE usuario_id = ? AND revocado_en IS NULL
                """, timestamp(now), actor.userId(), reason, targetUserId);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_sucursal_asignaciones
                    (id, usuario_id, sucursal_id, asignado_por, asignado_en, motivo)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), targetUserId, newBranchId, actor.userId(), timestamp(now), reason);
        jdbc.update("""
                UPDATE dimension_tech.asignaciones_laborales
                   SET vigente_hasta = ?, motivo_cambio = ?
                 WHERE id = ? AND vigente_desde <= CURRENT_DATE
                    AND (vigente_hasta IS NULL OR vigente_hasta >= CURRENT_DATE)
                """, today, reason == null ? "TRANSFERENCIA DE SUCURSAL" : reason, currentEmployment.id());
        jdbc.update("""
                INSERT INTO dimension_tech.asignaciones_laborales
                    (id, empleado_id, sucursal_id, area_id, puesto_id, supervisor_empleado_id,
                     jornada, vigente_desde, motivo_cambio)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), employeeId, newBranchId, currentEmployment.areaId(),
                currentEmployment.positionId(), currentEmployment.supervisorEmployeeId(),
                currentEmployment.workday(), today,
                reason == null ? "TRANSFERENCIA DE SUCURSAL" : reason);
        jdbc.update("""
                UPDATE dimension_tech.usuario_roles
                   SET revocado_en = ?
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, timestamp(now), targetUserId);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto, puesto_id)
                VALUES (?, ?, ?, ?, ?, ?, true, ?)
                """, UUID.randomUUID(), targetUserId, position.roleId(), newBranchId,
                actor.userId(), timestamp(now), currentEmployment.positionId());
        jdbc.update("""
                UPDATE dimension_tech.sesiones
                   SET revocada_en = ?, motivo_revocacion = 'TRANSFERENCIA_SUCURSAL'
                  WHERE usuario_id = ? AND revocada_en IS NULL
                """, timestamp(now), targetUserId);
        audit(actor.userId(), "EMPLEADO_TRANSFERIDO_SUCURSAL", "ADMINISTRACION",
                "usuarios", targetUserId, "EXITO",
                previousBranchId + " -> " + newBranchId + " · puesto " + currentEmployment.positionId()
                        + (reason == null || reason.isBlank() ? "" : ": " + reason));
        return new EmployeeBranchTransfer(targetUserId, previousBranchId, newBranchId, true);
    }

    private PositionMapping findActivePositionMapping(UUID positionId) {
        List<PositionMapping> mappings = jdbc.query("""
                SELECT p.id AS puesto_id, p.area_id, p.nombre AS puesto_nombre,
                       pr.rol_id, r.codigo AS rol_codigo, r.nombre AS rol_nombre
                  FROM dimension_tech.puestos p
                  JOIN dimension_tech.areas a ON a.id = p.area_id AND a.activa = true
                  JOIN dimension_tech.puesto_roles pr ON pr.puesto_id = p.id AND pr.activo = true
                  JOIN dimension_tech.roles r ON r.id = pr.rol_id AND r.activo = true
                 WHERE p.id = ? AND p.activo = true
                 FOR UPDATE OF p
                """, (rs, row) -> new PositionMapping(
                    rs.getObject("puesto_id", UUID.class), rs.getObject("area_id", UUID.class),
                    rs.getObject("rol_id", UUID.class), rs.getString("puesto_nombre"),
                    rs.getString("rol_codigo"), rs.getString("rol_nombre")), positionId);
        return mappings.size() == 1 ? mappings.get(0) : null;
    }

    private boolean isAdministratorRole(UUID roleId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.roles
                 WHERE id = ? AND activo = true
                   AND upper(codigo) IN (
                     'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                     'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
                   )
                """, Integer.class, roleId);
        return count != null && count > 0;
    }

    private boolean isEmployeeAccount(UUID userId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.usuarios
                 WHERE id = ? AND empleado_id IS NOT NULL
                """, Integer.class, userId);
        return count != null && count > 0;
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public EmployeePositionChange changeEmployeePosition(SessionUser actor, UUID targetUserId,
                                                          UUID newPositionId, String reason) {
        requireAdmin(actor);
        if (newPositionId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nuevo puesto laboral es obligatorio");
        }
        List<UUID> targetEmployeeIds = jdbc.query("""
                SELECT empleado_id FROM dimension_tech.usuarios WHERE id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), targetUserId);
        if (targetEmployeeIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado");
        }
        UUID employeeId = targetEmployeeIds.get(0);
        if (employeeId == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cuenta no está vinculada a un empleado operativo");
        }
        List<UUID> activeEmployeeRows = jdbc.query("""
                SELECT id FROM dimension_tech.empleados
                 WHERE id = ? AND upper(estado_laboral) = 'ACTIVO' AND fecha_egreso IS NULL
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), employeeId);
        UserRow target = loadUserForUpdate(targetUserId);
        if (!employeeId.equals(target.employeeId()) || activeEmployeeRows.isEmpty()
                || !"ACTIVO".equalsIgnoreCase(target.status()) || hasAdministratorRole(targetUserId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El cambio de puesto solo se aplica a empleados operativos activos");
        }
        PositionMapping mapping = findActivePositionMapping(newPositionId);
        if (mapping == null || isAdministratorRole(mapping.roleId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El puesto no está activo o no tiene un perfil de permisos operativo");
        }
        List<UUID> branches = jdbc.query("""
                SELECT sucursal_id FROM dimension_tech.usuario_sucursal_asignaciones
                 WHERE usuario_id = ? AND revocado_en IS NULL FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), targetUserId);
        if (branches.size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El empleado debe tener exactamente una sucursal activa asignada");
        }
        UUID branchId = branches.get(0);
        List<EmploymentAssignment> currentAssignments = jdbc.query("""
                SELECT id, sucursal_id, area_id, puesto_id, jornada, supervisor_empleado_id
                  FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde <= CURRENT_DATE
                   AND (vigente_hasta IS NULL OR vigente_hasta >= CURRENT_DATE)
                 FOR UPDATE
                """, (rs, row) -> new EmploymentAssignment(
                    rs.getObject("id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                    rs.getObject("area_id", UUID.class), rs.getObject("puesto_id", UUID.class),
                    rs.getString("jornada"), rs.getObject("supervisor_empleado_id", UUID.class)),
                employeeId);
        if (currentAssignments.size() > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El empleado tiene más de un puesto laboral vigente");
        }
        Integer futurePositionAssignments = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde > CURRENT_DATE
                   AND (vigente_hasta IS NULL OR vigente_hasta >= vigente_desde)
                """, Integer.class, employeeId);
        if (futurePositionAssignments != null && futurePositionAssignments > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El empleado tiene un cambio de puesto futuro programado; corregirlo antes de modificar el puesto actual");
        }
        EmploymentAssignment current = currentAssignments.isEmpty() ? null : currentAssignments.get(0);
        if (current != null && !branchId.equals(current.branchId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La sucursal de la asignación laboral no coincide con la sucursal operativa");
        }
        List<CurrentRole> currentRoles = jdbc.query("""
                SELECT rol_id, puesto_id FROM dimension_tech.usuario_roles
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                 FOR UPDATE
                """, (rs, row) -> new CurrentRole(
                    rs.getObject("rol_id", UUID.class), rs.getObject("puesto_id", UUID.class)), targetUserId);
        if (currentRoles.size() > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cuenta tiene más de un perfil de permisos operativo activo");
        }
        UUID previousPositionId = current == null ? null : current.positionId();
        UUID previousRoleId = currentRoles.isEmpty() ? null : currentRoles.get(0).roleId();
        if (!currentRoles.isEmpty()
                && newPositionId.equals(previousPositionId)
                && mapping.roleId().equals(previousRoleId)
                && currentRoles.get(0).positionId() != null
                && newPositionId.equals(currentRoles.get(0).positionId())) {
            return new EmployeePositionChange(targetUserId, previousPositionId, newPositionId,
                    previousRoleId, mapping.roleId(), branchId, false);
        }
        Instant now = Instant.now();
        java.sql.Date today = java.sql.Date.valueOf(
                java.time.LocalDate.now(java.time.ZoneId.of("America/Argentina/Buenos_Aires")));
        if (current != null) {
            jdbc.update("""
                    UPDATE dimension_tech.asignaciones_laborales
                       SET vigente_hasta = ?, motivo_cambio = ?
                     WHERE id = ? AND vigente_desde <= CURRENT_DATE
                    AND (vigente_hasta IS NULL OR vigente_hasta >= CURRENT_DATE)
                    """, today, reason == null ? "CAMBIO DE PUESTO" : reason, current.id());
        }
        jdbc.update("""
                INSERT INTO dimension_tech.asignaciones_laborales
                    (id, empleado_id, sucursal_id, area_id, puesto_id, supervisor_empleado_id,
                     jornada, vigente_desde, motivo_cambio)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), employeeId, branchId, mapping.areaId(), newPositionId,
                current == null ? null : current.supervisorEmployeeId(),
                current == null ? "COMPLETA" : current.workday(), today,
                reason == null ? "CAMBIO DE PUESTO" : reason);
        jdbc.update("""
                UPDATE dimension_tech.usuario_roles SET revocado_en = ?
                 WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                """, timestamp(now), targetUserId);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto, puesto_id)
                VALUES (?, ?, ?, ?, ?, ?, true, ?)
                """, UUID.randomUUID(), targetUserId, mapping.roleId(), branchId,
                actor.userId(), timestamp(now), newPositionId);
        jdbc.update("""
                UPDATE dimension_tech.sesiones
                   SET revocada_en = ?, motivo_revocacion = 'CAMBIO_PUESTO'
                 WHERE usuario_id = ? AND revocada_en IS NULL
                """, timestamp(now), targetUserId);
        audit(actor.userId(), "EMPLEADO_CAMBIO_PUESTO", "ADMINISTRACION",
                "usuarios", targetUserId, "EXITO",
                previousPositionId + " -> " + newPositionId + " · rol " + previousRoleId + " -> " + mapping.roleId()
                        + (reason == null || reason.isBlank() ? "" : ": " + reason));
        return new EmployeePositionChange(targetUserId, previousPositionId, newPositionId,
                previousRoleId, mapping.roleId(), branchId, true);
    }

    private UUID findActiveEmployeeBranch(UUID userId) {
        List<UUID> branches = jdbc.query("""
                SELECT a.sucursal_id
                  FROM dimension_tech.usuario_sucursal_asignaciones a
                  JOIN dimension_tech.usuarios u ON u.id = a.usuario_id
                  JOIN dimension_tech.asignaciones_laborales la
                    ON la.empleado_id = u.empleado_id AND la.vigente_desde <= CURRENT_DATE
                           AND (la.vigente_hasta IS NULL OR la.vigente_hasta >= CURRENT_DATE)
                   AND la.sucursal_id = a.sucursal_id
                  JOIN dimension_tech.sucursales b ON b.id = a.sucursal_id
                 WHERE a.usuario_id = ? AND a.revocado_en IS NULL
                   AND upper(b.estado) IN ('ACTIVO', 'ACTIVA')
                """, (rs, row) -> rs.getObject(1, UUID.class), userId);
        return branches.size() == 1 ? branches.get(0) : null;
    }

    private UUID resolveEmployeeDevice(UUID userId, String fingerprint, String deviceName,
                                       String platform, String pairingCode, Instant now) {
        if (fingerprint == null || fingerprint.isBlank() || fingerprint.length() > 160) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Este acceso requiere identificar el equipo. Ingresá desde un dispositivo habilitado.");
        }
        String normalizedPlatform = platform == null ? "" : platform.trim().toUpperCase(java.util.Locale.ROOT);
        if (!List.of("WEB", "ANDROID").contains(normalizedPlatform)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Plataforma de dispositivo no válida");
        }
        UUID branchId = findActiveEmployeeBranch(userId);
        List<String> roleCodes = jdbc.query("""
                SELECT r.codigo
                  FROM dimension_tech.usuario_roles ur
                  JOIN dimension_tech.roles r ON r.id = ur.rol_id AND r.activo = true
                  JOIN dimension_tech.asignaciones_laborales la
                    ON la.empleado_id = ? AND la.vigente_desde <= CURRENT_DATE
                    AND (la.vigente_hasta IS NULL OR la.vigente_hasta >= CURRENT_DATE)
                   AND la.puesto_id = ur.puesto_id AND la.sucursal_id = ur.sucursal_id
                  JOIN dimension_tech.puesto_roles pr
                    ON pr.puesto_id = la.puesto_id AND pr.rol_id = ur.rol_id AND pr.activo = true
                 WHERE ur.usuario_id = ? AND ur.es_puesto = true AND ur.revocado_en IS NULL
                """, (rs, row) -> rs.getString(1),
                jdbc.queryForObject("SELECT empleado_id FROM dimension_tech.usuarios WHERE id = ?", UUID.class, userId),
                userId);
        if (branchId == null || roleCodes.size() != 1) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "La cuenta no tiene una única sucursal y un puesto activo asignados");
        }
        String roleCode = roleCodes.get(0);
        List<DeviceBinding> existing = jdbc.query("""
                SELECT id, sucursal_id, puesto_codigo, revocado_en
                  FROM dimension_tech.dispositivos_terminales
                 WHERE identificador_hash = ?
                 FOR UPDATE
                """, (rs, row) -> new DeviceBinding(
                    rs.getObject("id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                    rs.getString("puesto_codigo"), rs.getTimestamp("revocado_en") != null),
                tokens.digest(fingerprint));
        if (existing.size() > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El identificador del equipo está duplicado; requiere revisión administrativa");
        }
        DeviceBinding binding = existing.isEmpty() ? null : existing.get(0);
        if (binding != null && binding.revoked()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Este equipo fue revocado por Administración");
        }
        if (binding != null && (!branchId.equals(binding.branchId())
                || !roleMatchesDevice(roleCode, binding.workstationCode()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Esta computadora está asignada a otra sucursal o puesto. Solo Administración puede reasignarla.");
        }
        if (binding != null) {
            recordDeviceAccess(userId, binding.deviceId(), fingerprint, deviceName, platform, now);
            return binding.deviceId();
        }
        if (pairingCode == null || pairingCode.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Equipo pendiente de habilitación. Solicitá a Administración un código de vinculación.");
        }
        List<DevicePairing> pairings = jdbc.query("""
                SELECT id, sucursal_id, puesto_codigo, creado_por
                  FROM dimension_tech.dispositivo_vinculaciones
                 WHERE codigo_hash = ? AND consumido_en IS NULL AND revocado_en IS NULL
                   AND vence_en > ?
                 FOR UPDATE
                """, (rs, row) -> new DevicePairing(
                    rs.getObject("id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                    rs.getString("puesto_codigo"), rs.getObject("creado_por", UUID.class)),
                tokens.digest(pairingCode.trim().toUpperCase(java.util.Locale.ROOT)), timestamp(now));
        if (pairings.size() != 1) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "El código de vinculación es inválido, venció o ya fue utilizado");
        }
        DevicePairing pairing = pairings.get(0);
        if (!branchId.equals(pairing.branchId()) || !roleMatchesDevice(roleCode, pairing.workstationCode())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "El código corresponde a otra sucursal o puesto. Solicitá el código correcto a Administración.");
        }
        UUID deviceId = UUID.randomUUID();
        String name = deviceName == null || deviceName.isBlank() ? "Equipo registrado" : deviceName.trim();
        jdbc.update("""
                INSERT INTO dimension_tech.dispositivos_terminales
                    (id, identificador_hash, nombre, plataforma, confianza, sucursal_id,
                     puesto_codigo, asignado_por, asignado_en, registrado_en, ultimo_acceso_en)
                VALUES (?, ?, ?, ?, 'CONFIABLE', ?, ?, ?, ?, ?, ?)
                """, deviceId, tokens.digest(fingerprint), name, normalizedPlatform,
                branchId, pairing.workstationCode(), pairing.createdBy(),
                timestamp(now), timestamp(now), timestamp(now));
        recordDeviceAccess(userId, deviceId, fingerprint, deviceName, platform, now);
        jdbc.update("""
                UPDATE dimension_tech.dispositivo_vinculaciones
                   SET consumido_en = ?, consumido_por = ?
                 WHERE id = ? AND consumido_en IS NULL
                """, timestamp(now), userId, pairing.id());
        audit(userId, "DISPOSITIVO_VINCULADO", "SEGURIDAD", "dispositivos_acceso",
                deviceId, "EXITO", branchId + " / " + pairing.workstationCode());
        return deviceId;
    }

    private void recordDeviceAccess(UUID userId, UUID terminalId, String fingerprint,
                                    String deviceName, String platform, Instant now) {
        Integer existing = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.dispositivos_acceso
                 WHERE usuario_id = ? AND terminal_id = ? AND revocado_en IS NULL
                """, Integer.class, userId, terminalId);
        if (existing == null || existing == 0) {
            jdbc.update("""
                    INSERT INTO dimension_tech.dispositivos_acceso
                        (id, usuario_id, identificador_hash, nombre, plataforma, confianza,
                         registrado_en, ultimo_acceso_en, terminal_id)
                    VALUES (?, ?, ?, ?, ?, 'CONFIABLE', ?, ?, ?)
                    """, UUID.randomUUID(), userId, tokens.digest(fingerprint),
                    deviceName == null || deviceName.isBlank() ? "Equipo registrado" : deviceName.trim(),
                    platform.trim().toUpperCase(java.util.Locale.ROOT),
                    timestamp(now), timestamp(now), terminalId);
        } else {
            jdbc.update("""
                    UPDATE dimension_tech.dispositivos_acceso
                       SET ultimo_acceso_en = ?, nombre = ?, plataforma = ?
                     WHERE usuario_id = ? AND terminal_id = ? AND revocado_en IS NULL
                    """, timestamp(now), deviceName == null || deviceName.isBlank()
                        ? "Equipo registrado" : deviceName.trim(),
                    platform.trim().toUpperCase(java.util.Locale.ROOT), userId, terminalId);
        }
        jdbc.update("UPDATE dimension_tech.dispositivos_terminales SET ultimo_acceso_en = ? WHERE id = ?",
                timestamp(now), terminalId);
    }

    private boolean roleMatchesDevice(String roleCode, String workstationCode) {
        if (roleCode == null || workstationCode == null) return false;
        String role = roleCode.toUpperCase(java.util.Locale.ROOT);
        return switch (workstationCode.toUpperCase(java.util.Locale.ROOT)) {
            case "RECEPCION" -> List.of("RECEPCION").contains(role);
            case "TALLER_TECNICO" -> List.of("TALLER_TECNICO", "TECNICO", "TALLER").contains(role);
            case "INVENTARIO_COMPRAS" -> List.of("INVENTARIO_COMPRAS", "INVENTARIO", "COMPRAS").contains(role);
            case "CAJA_VENTAS" -> List.of("CAJA_VENTAS", "CAJA", "VENTAS").contains(role);
            case "TESORERIA" -> List.of("TESORERIA").contains(role);
            default -> false;
        };
    }

    @Transactional(readOnly = true)
    public WorkContext workContext(SessionUser actor) {
        ensureCredentialChanged(actor);
        if (hasAdministratorRole(actor.userId())) {
            return new WorkContext(true, null, "Administración central", null, "Administración central",
                    "ADMINISTRACION", "Administración central", "Administración central");
        }
        UUID branchId = findActiveEmployeeBranch(actor.userId());
        if (branchId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "No hay una única sucursal y asignación laboral vigente para esta cuenta");
        }
        List<WorkContext> contexts = jdbc.query("""
                SELECT b.id, b.nombre, p.id AS puesto_id, p.nombre AS puesto_nombre,
                       r.codigo AS rol_codigo, r.nombre AS rol_nombre
                  FROM dimension_tech.usuarios u
                  JOIN dimension_tech.asignaciones_laborales al
                    ON al.empleado_id = u.empleado_id AND al.vigente_desde <= CURRENT_DATE
                    AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= CURRENT_DATE)
                  JOIN dimension_tech.puestos p ON p.id = al.puesto_id AND p.activo = true
                  JOIN dimension_tech.areas a ON a.id = p.area_id AND a.activa = true
                  JOIN dimension_tech.puesto_roles pr
                    ON pr.puesto_id = p.id AND pr.activo = true
                  JOIN dimension_tech.roles r ON r.id = pr.rol_id AND r.activo = true
                  JOIN dimension_tech.usuario_sucursal_asignaciones usa
                    ON usa.usuario_id = u.id AND usa.sucursal_id = al.sucursal_id
                   AND usa.revocado_en IS NULL
                  JOIN dimension_tech.usuario_roles ur
                    ON ur.usuario_id = u.id AND ur.puesto_id = p.id
                   AND ur.rol_id = r.id AND ur.sucursal_id = usa.sucursal_id
                   AND ur.es_puesto = true AND ur.revocado_en IS NULL
                  JOIN dimension_tech.sucursales b ON b.id = al.sucursal_id
                 WHERE u.id = ? AND al.sucursal_id = ?
                   AND upper(b.estado) IN ('ACTIVO', 'ACTIVA')
                """, (rs, row) -> new WorkContext(false,
                    rs.getObject("id", UUID.class), rs.getString("nombre"),
                    rs.getObject("puesto_id", UUID.class), rs.getString("puesto_nombre"),
                    rs.getString("rol_codigo"), rs.getString("rol_nombre"),
                    workstationTitle(rs.getString("rol_codigo"))),
                actor.userId(), branchId);
        if (contexts.size() != 1) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "El empleado debe tener exactamente un puesto laboral y un perfil de permisos asociado");
        }
        return contexts.get(0);
    }

    private String workstationTitle(String roleCode) {
        if (roleCode == null) return "Puesto no asignado";
        return switch (roleCode.toUpperCase(java.util.Locale.ROOT)) {
            case "RECEPCION" -> "Recepción";
            case "TALLER_TECNICO", "TECNICO", "TALLER" -> "Taller técnico";
            case "INVENTARIO_COMPRAS", "INVENTARIO", "COMPRAS" -> "Inventario y compras";
            case "CAJA_VENTAS", "CAJA", "VENTAS" -> "Caja y ventas";
            case "TESORERIA" -> "Tesorería";
            default -> roleCode;
        };
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public ResetCredential resetEmployeeCredential(SessionUser actor, UUID targetUserId) {
        requireAdmin(actor);
        UserRow target = loadUserForUpdate(targetUserId);
        if (!ACTIVE.equalsIgnoreCase(target.state)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede blanquear una cuenta inactiva");
        }
        String temporary = generateTemporaryCredential();
        Instant now = Instant.now();
        Instant expires = now.plus(Duration.ofHours(temporaryCredentialHours));
        jdbc.update("""
                UPDATE dimension_tech.usuarios
                   SET hash_credencial = ?, debe_cambiar_credencial = true,
                       credencial_temporal_hasta = ?, credencial_actualizada_en = ?,
                       intentos_fallidos = 0, bloqueado_hasta = NULL,
                       ultimo_intento_fallido_en = NULL
                 WHERE id = ?
                """, credentials.encode(temporary), timestamp(expires), timestamp(now), targetUserId);
        jdbc.update("""
                UPDATE dimension_tech.sesiones
                   SET revocada_en = ?, motivo_revocacion = 'BLANQUEO_ADMIN'
                 WHERE usuario_id = ? AND revocada_en IS NULL
                """, timestamp(now), targetUserId);
        audit(actor.userId(), "CREDENCIAL_BLANQUEADA", "SEGURIDAD", "usuarios", targetUserId, "EXITO", null);
        return new ResetCredential(targetUserId, temporary, expires);
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void deactivateEmployeeUser(SessionUser actor, UUID targetUserId) {
        requireAdmin(actor);
        loadUserForUpdate(targetUserId);
        Instant now = Instant.now();
        jdbc.update("UPDATE dimension_tech.usuarios SET estado = 'INACTIVO' WHERE id = ?", targetUserId);
        jdbc.update("""
                UPDATE dimension_tech.dispositivos_acceso
                   SET revocado_en = ?
                 WHERE usuario_id = ? AND revocado_en IS NULL
                """, timestamp(now), targetUserId);
        jdbc.update("""
                UPDATE dimension_tech.sesiones
                   SET revocada_en = ?, motivo_revocacion = 'CUENTA_DESACTIVADA'
                 WHERE usuario_id = ? AND revocada_en IS NULL
                """, timestamp(now), targetUserId);
        audit(actor.userId(), "CUENTA_DESACTIVADA", "SEGURIDAD", "usuarios", targetUserId, "EXITO", null);
    }

    private void requireAdmin(SessionUser actor) {
        ensureCredentialChanged(actor);
        if (!hasAdministratorRole(actor.userId())) {
            audit(actor.userId(), "ACCION_ADMIN_DENEGADA", "SEGURIDAD", "usuarios", actor.userId(), "DENEGADO", null);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Se requiere un rol administrador");
        }
    }

    private boolean hasAdministratorRole(UUID userId) {
        Integer administrators = jdbc.queryForObject("""
                SELECT count(*)
                  FROM dimension_tech.usuario_roles ur
                  JOIN dimension_tech.roles r ON r.id = ur.rol_id
                 WHERE ur.usuario_id = ?
                   AND ur.revocado_en IS NULL
                   AND r.activo = true
                   AND upper(r.codigo) IN (
                       'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                       'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
                   )
                """, Integer.class, userId);
        return administrators != null && administrators > 0;
    }

    private void ensureCredentialChanged(SessionUser actor) {
        if (actor.mustChangeCredential()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Debés cambiar la credencial provisional antes de continuar");
        }
    }

    private UserRow loadUserForUpdate(UUID id) {
        try {
            return jdbc.queryForObject("""
                    SELECT id, empleado_id, hash_credencial, estado, mfa_obligatorio, debe_cambiar_credencial,
                           credencial_temporal_hasta, intentos_fallidos, bloqueado_hasta
                      FROM dimension_tech.usuarios WHERE id = ? FOR UPDATE
                    """, (rs, n) -> mapUser(rs), id);
        } catch (EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Usuario no encontrado");
        }
    }

    private UserRow mapUser(ResultSet rs) throws SQLException {
        Timestamp temporary = rs.getTimestamp("credencial_temporal_hasta");
        Timestamp locked = rs.getTimestamp("bloqueado_hasta");
        return new UserRow(rs.getObject("id", UUID.class), rs.getObject("empleado_id", UUID.class),
                rs.getString("hash_credencial"), rs.getString("estado"), rs.getBoolean("mfa_obligatorio"),
                rs.getBoolean("debe_cambiar_credencial"), temporary == null ? null : temporary.toInstant(),
                rs.getInt("intentos_fallidos"), locked == null ? null : locked.toInstant());
    }

    private void recordAttempt(byte[] loginHash, UUID userId, String result, Instant at) {
        jdbc.update("""
                INSERT INTO dimension_tech.intentos_acceso
                    (id, identificador_login_hash, usuario_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), loginHash, userId, result, timestamp(at));
    }

    private void audit(UUID actor, String action, String module, String entity, UUID entityId,
                       String result, String reason) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id,
                     resultado, motivo, ocurrido_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, now())
                """, UUID.randomUUID(), actor, action, module, entity, entityId, result, reason);
    }

    private String generateTemporaryCredential() {
        char[] chars = new char[20];
        for (int i = 0; i < chars.length; i++) chars[i] = TEMP_CHARS[random.nextInt(TEMP_CHARS.length)];
        return new String(chars);
    }

    private void validateNewPassword(String password) {
        if (password == null || password.length() < 12 || password.length() > 128
                || password.chars().noneMatch(Character::isUpperCase)
                || password.chars().noneMatch(Character::isLowerCase)
                || password.chars().noneMatch(Character::isDigit)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La clave debe tener entre 12 y 128 caracteres, con mayúscula, minúscula y número");
        }
    }

    private String normalizeEmail(String email) {
        if (email == null || email.isBlank() || email.length() > 254 || !email.contains("@")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email de acceso inválido");
        }
        return email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    static Duration sessionMaximumDuration(long configuredHours) {
        return Duration.ofHours(Math.min(Math.max(configuredHours, 1), MAX_SESSION_HOURS));
    }

    static Duration idleTimeout(long configuredMinutes) {
        return Duration.ofMinutes(Math.min(Math.max(configuredMinutes, 1), MAX_IDLE_MINUTES));
    }

    private Timestamp timestamp(Instant value) { return value == null ? null : Timestamp.from(value); }
    private ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales inválidas o sesión no válida");
    }

    public record LoginResult(String accessToken, UUID sessionId, Instant expiresAt, boolean mustChangeCredential) {}
    public record SessionUser(UUID sessionId, UUID userId, String email, boolean mustChangeCredential) {}
    private record ExpiredSession(UUID sessionId, UUID userId, String reason) {}
    private record DeviceBinding(UUID deviceId, UUID branchId, String workstationCode, boolean revoked) {}
    private record DevicePairing(UUID id, UUID branchId, String workstationCode, UUID createdBy) {}
    private record PositionMapping(UUID positionId, UUID areaId, UUID roleId, String positionName,
                                   String roleCode, String roleName) {}
    private record EmploymentAssignment(UUID id, UUID branchId, UUID areaId, UUID positionId,
                                         String workday, UUID supervisorEmployeeId) {}
    private record CurrentRole(UUID roleId, UUID positionId) {}
    public record CreateUserCommand(UUID personId, UUID employeeId, String email, UUID positionId, UUID branchId) {}
    public record CreatedUser(UUID userId, String email, String temporaryCredential, Instant temporaryCredentialExpiresAt) {}
    public record ResetCredential(UUID userId, String temporaryCredential, Instant expiresAt) {}
    public record EmployeeBranchTransfer(UUID userId, UUID previousBranchId, UUID newBranchId, boolean changed) {}
    public record EmployeePositionChange(UUID userId, UUID previousPositionId, UUID newPositionId,
                                         UUID previousRoleId, UUID newRoleId,
                                         UUID branchId, boolean changed) {}
    public record WorkContext(boolean isAdministrator, UUID branchId, String branchName,
                              UUID positionId, String positionName, String roleCode,
                              String roleName, String workstationTitle) {}
    private record UserRow(UUID id, UUID employeeId, String passwordHash, String state, boolean mfaRequired,
                           boolean mustChange, Instant temporaryUntil, int failedAttempts, Instant lockedUntil) {}
}
