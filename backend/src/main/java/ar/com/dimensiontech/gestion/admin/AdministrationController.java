package ar.com.dimensiontech.gestion.admin;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin")
public class AdministrationController {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final SessionTokenGenerator tokens;

    public AdministrationController(JdbcTemplate jdbc, AuthService auth, SessionTokenGenerator tokens) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.tokens = tokens;
    }

    @GetMapping("/access")
    public Access access(@RequestHeader(value = "Authorization", required = false) String authorization) {
        auth.requireAdministrator(auth.authenticate(bearer(authorization)));
        return new Access(true);
    }

    @GetMapping("/organizations")
    public List<OrganizationItem> organizations(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        AuthService.SessionUser actor = administrator(authorization);
        return jdbc.query("""
                SELECT id, COALESCE(nombre_fantasia, razon_social) AS nombre
                  FROM dimension_tech.organizaciones
                 WHERE upper(estado) IN ('ACTIVA', 'ACTIVO')
                 ORDER BY COALESCE(nombre_fantasia, razon_social)
                """, (rs, row) -> new OrganizationItem(
                    rs.getObject("id", UUID.class), rs.getString("nombre")));
    }

    @GetMapping("/branches")
    public List<BranchItem> branches(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        administrator(authorization);
        return jdbc.query("""
                SELECT b.id, b.codigo, b.nombre, b.direccion_linea, b.localidad,
                       b.provincia, b.estado,
                       count(DISTINCT a.usuario_id) FILTER (WHERE a.revocado_en IS NULL) AS empleados,
                       count(DISTINCT d.id) FILTER (WHERE d.revocado_en IS NULL) AS dispositivos
                  FROM dimension_tech.sucursales b
                  LEFT JOIN dimension_tech.usuario_sucursal_asignaciones a ON a.sucursal_id = b.id
                  LEFT JOIN dimension_tech.dispositivos_terminales d ON d.sucursal_id = b.id
                 GROUP BY b.id
                 ORDER BY b.nombre
                """, (rs, row) -> new BranchItem(
                    rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("nombre"),
                    rs.getString("direccion_linea"), rs.getString("localidad"), rs.getString("provincia"),
                    rs.getString("estado"), rs.getInt("empleados"), rs.getInt("dispositivos")));
    }

    @PostMapping("/branches")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public BranchCreated createBranch(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CreateBranchRequest request) {
        AuthService.SessionUser actor = administrator(authorization);
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        String name = request.name().trim();
        Integer organizationExists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.organizaciones
                 WHERE id = ? AND upper(estado) IN ('ACTIVA', 'ACTIVO')
                """, Integer.class, request.organizationId());
        if (organizationExists == null || organizationExists == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La organización no existe o está inactiva");
        }
        Integer duplicate = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.sucursales
                 WHERE organizacion_id = ? AND upper(codigo) = upper(?)
                """, Integer.class, request.organizationId(), code);
        if (duplicate != null && duplicate > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una sucursal con ese código");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales
                    (id, organizacion_id, codigo, nombre, tipo, direccion_linea,
                     localidad, provincia, pais, zona_horaria, estado, creada_en, actualizada_en)
                VALUES (?, ?, ?, ?, 'LOCAL', ?, ?, ?, 'AR',
                        'America/Argentina/Buenos_Aires', 'SUSPENDIDO', now(), now())
                """, id, request.organizationId(), code, name, blankToNull(request.address()),
                blankToNull(request.city()), blankToNull(request.province()));
        audit(actor.userId(), "SUCURSAL_CREADA", "sucursales", id, code + " - " + name);
        return new BranchCreated(id, code, name, "SUSPENDIDO");
    }

    @PatchMapping("/branches/{branchId}/status")
    @Transactional
    public BranchStatus setBranchStatus(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID branchId,
            @Valid @RequestBody BranchStatusRequest request) {
        AuthService.SessionUser actor = administrator(authorization);
        String status = request.status().trim().toUpperCase(Locale.ROOT);
        if (!List.of("ACTIVO", "SUSPENDIDO").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Estado permitido: ACTIVO o SUSPENDIDO");
        }
        List<UUID> lockedBranch = jdbc.query("""
                SELECT id FROM dimension_tech.sucursales WHERE id = ? FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), branchId);
        if (lockedBranch.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sucursal inexistente");
        }
        jdbc.update("UPDATE dimension_tech.sucursales SET estado = ?, actualizada_en = now() WHERE id = ?",
                status, branchId);
        if ("SUSPENDIDO".equals(status)) {
            jdbc.update("""
                    UPDATE dimension_tech.sesiones s
                       SET revocada_en = now(), motivo_revocacion = 'SUCURSAL_SUSPENDIDA'
                      FROM dimension_tech.usuario_sucursal_asignaciones a
                     WHERE a.usuario_id = s.usuario_id AND a.sucursal_id = ?
                       AND a.revocado_en IS NULL AND s.revocada_en IS NULL
                    """, branchId);
        }
        audit(actor.userId(), "SUCURSAL_ESTADO_CAMBIADO", "sucursales", branchId, status);
        return new BranchStatus(branchId, status);
    }

    @GetMapping("/indicators")
    public List<BranchIndicator> indicators(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        administrator(authorization);
        return jdbc.query("""
                SELECT b.id, b.nombre,
                       (SELECT count(*)
                          FROM dimension_tech.ordenes o
                          JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                         WHERE o.sucursal_id = b.id AND eo.es_final = false) AS ordenes_abiertas,
                       (SELECT count(*)
                          FROM dimension_tech.ordenes o
                          JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                         WHERE o.sucursal_id = b.id AND eo.es_final = false
                           AND o.fecha_prometida IS NOT NULL AND o.fecha_prometida < now()) AS ordenes_vencidas,
                       (SELECT count(*)
                          FROM dimension_tech.ventas v
                         WHERE v.sucursal_id = b.id AND v.estado = 'CONFIRMADA'
                           AND v.anulada_en IS NULL
                           AND v.confirmado_en >= (date_trunc('day', now() AT TIME ZONE b.zona_horaria)
                                                    AT TIME ZONE b.zona_horaria)
                           AND v.confirmado_en < ((date_trunc('day', now() AT TIME ZONE b.zona_horaria)
                                                    + interval '1 day') AT TIME ZONE b.zona_horaria)) AS ventas_hoy,
                       (SELECT count(*)
                          FROM dimension_tech.caja_sesiones cs
                          JOIN dimension_tech.cajas c ON c.id = cs.caja_id
                         WHERE c.sucursal_id = b.id AND upper(cs.estado) = 'ABIERTA') AS cajas_abiertas,
                       (SELECT count(*) FROM (
                          SELECT ie.producto_id
                            FROM dimension_tech.inventario_existencias ie
                            JOIN dimension_tech.depositos d ON d.id = ie.deposito_id
                            JOIN dimension_tech.productos p ON p.id = ie.producto_id
                           WHERE d.sucursal_id = b.id AND d.activo = true AND p.controla_stock = true
                           GROUP BY ie.producto_id, p.stock_minimo
                          HAVING sum(ie.cantidad_disponible) <= p.stock_minimo
                       ) low_stock) AS productos_bajo_minimo
                  FROM dimension_tech.sucursales b
                 ORDER BY b.nombre
                """, (rs, row) -> new BranchIndicator(
                    rs.getObject("id", UUID.class), rs.getString("nombre"),
                    rs.getInt("ordenes_abiertas"), rs.getInt("ordenes_vencidas"),
                    rs.getInt("ventas_hoy"), rs.getInt("cajas_abiertas"),
                    rs.getInt("productos_bajo_minimo")));
    }

    @GetMapping("/employees")
    public List<EmployeeItem> employees(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        administrator(authorization);
        return jdbc.query("""
                SELECT e.id AS empleado_id, e.persona_id,
                       u.id AS usuario_id, p.nombres || ' ' || p.apellidos AS nombre,
                       u.email_login, e.legajo,
                       CASE WHEN e.fecha_egreso IS NOT NULL THEN 'INACTIVO'
                            ELSE upper(e.estado_laboral) END AS estado,
                       COALESCE(usa.sucursal_id, la.sucursal_id) AS sucursal_id,
                       b.nombre AS sucursal_nombre,
                       la.puesto_id, puesto.nombre AS puesto_nombre,
                       pr.rol_id, r.nombre AS perfil_nombre, r.codigo AS perfil_codigo
                  FROM dimension_tech.empleados e
                  JOIN dimension_tech.personas p ON p.id = e.persona_id
                  LEFT JOIN dimension_tech.usuarios u ON u.empleado_id = e.id
                  LEFT JOIN dimension_tech.usuario_sucursal_asignaciones usa
                    ON usa.usuario_id = u.id AND usa.revocado_en IS NULL
                  LEFT JOIN dimension_tech.asignaciones_laborales la
                    ON la.empleado_id = e.id AND la.vigente_hasta IS NULL
                  LEFT JOIN dimension_tech.sucursales b ON b.id = COALESCE(usa.sucursal_id, la.sucursal_id)
                  LEFT JOIN dimension_tech.puestos puesto ON puesto.id = la.puesto_id
                  LEFT JOIN dimension_tech.puesto_roles pr ON pr.puesto_id = la.puesto_id AND pr.activo = true
                  LEFT JOIN dimension_tech.roles r ON r.id = pr.rol_id
                 ORDER BY p.apellidos, p.nombres
                """, (rs, row) -> new EmployeeItem(
                    rs.getObject("empleado_id", UUID.class), rs.getObject("persona_id", UUID.class),
                    rs.getObject("usuario_id", UUID.class), rs.getString("nombre"),
                    rs.getString("email_login"), rs.getString("legajo"), rs.getString("estado"),
                    rs.getObject("sucursal_id", UUID.class), rs.getString("sucursal_nombre"),
                    rs.getObject("puesto_id", UUID.class), rs.getString("puesto_nombre"),
                    rs.getObject("rol_id", UUID.class), rs.getString("perfil_nombre"),
                    rs.getString("perfil_codigo")));
    }

    @PostMapping("/employees")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public EmployeeCreated createEmployee(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CreateEmployeeRequest request) {
        AuthService.SessionUser actor = administrator(authorization);
        String firstName = request.firstName().trim();
        String lastName = request.lastName().trim();
        String documentNumber = request.documentNumber().replaceAll("[^0-9]", "");
        if (!documentNumber.matches("\\d{7,9}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El DNI debe contener entre 7 y 9 dígitos");
        }
        String employeeCode = request.employeeCode().trim().toUpperCase(Locale.ROOT);
        Integer duplicateDocument = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.personas
                 WHERE tipo_documento = 'DNI' AND numero_documento = ? AND pais_documento = 'AR'
                """, Integer.class, documentNumber);
        Integer duplicateCode = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.empleados WHERE upper(legajo) = upper(?)
                """, Integer.class, employeeCode);
        if (duplicateDocument != null && duplicateDocument > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una persona con ese DNI");
        }
        if (duplicateCode != null && duplicateCode > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El legajo ya está utilizado");
        }
        UUID personId = UUID.randomUUID();
        UUID employeeId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento,
                     email_principal, telefono_principal, estado, creado_en, actualizado_en,
                     creado_por, actualizado_por)
                VALUES (?, ?, ?, 'DNI', ?, 'AR', ?, ?, 'ACTIVO', ?, ?, ?, ?)
                """, personId, firstName, lastName, documentNumber,
                blankToNull(request.email()), blankToNull(request.phone()),
                timestamp(now), timestamp(now), actor.userId(), actor.userId());
        LocalDate hireDate = request.hireDate() == null
                ? LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires")) : request.hireDate();
        jdbc.update("""
                INSERT INTO dimension_tech.empleados
                    (id, persona_id, legajo, fecha_ingreso, estado_laboral, tipo_contratacion, creado_en)
                VALUES (?, ?, ?, ?, 'ACTIVO', 'EMPLEADO', ?)
                """, employeeId, personId, employeeCode, java.sql.Date.valueOf(hireDate), timestamp(now));
        audit(actor.userId(), "EMPLEADO_CREADO", "empleados", employeeId, employeeCode + " - " + firstName + " " + lastName);
        return new EmployeeCreated(employeeId, personId, employeeCode, firstName + " " + lastName, "ACTIVO");
    }

    @PostMapping("/employees/{employeeId}/deactivate")
    @Transactional
    public EmployeeStatus deactivateEmployee(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID employeeId) {
        AuthService.SessionUser actor = administrator(authorization);
        List<UUID> employees = jdbc.query("""
                SELECT id FROM dimension_tech.empleados WHERE id = ? FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), employeeId);
        if (employees.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Empleado inexistente");
        List<UUID> users = jdbc.query("""
                SELECT id FROM dimension_tech.usuarios WHERE empleado_id = ? FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), employeeId);
        for (UUID userId : users) {
            Integer administratorCount = jdbc.queryForObject("""
                    SELECT count(*)
                      FROM dimension_tech.usuario_roles ur
                      JOIN dimension_tech.roles r ON r.id = ur.rol_id
                     WHERE ur.usuario_id = ? AND ur.revocado_en IS NULL AND r.activo = true
                       AND upper(r.codigo) IN (
                         'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                         'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
                       )
                    """, Integer.class, userId);
            if (administratorCount != null && administratorCount > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "No se puede dar de baja una cuenta de Administración desde el legajo operativo");
            }
        }
        Instant now = Instant.now();
        jdbc.update("""
                UPDATE dimension_tech.empleados
                   SET fecha_egreso = COALESCE(fecha_egreso, ?), estado_laboral = 'INACTIVO'
                 WHERE id = ?
                """, java.sql.Date.valueOf(LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"))), employeeId);
        for (UUID userId : users) {
            jdbc.update("UPDATE dimension_tech.usuarios SET estado = 'INACTIVO' WHERE id = ?", userId);
            jdbc.update("""
                    UPDATE dimension_tech.sesiones
                       SET revocada_en = ?, motivo_revocacion = 'EMPLEADO_BAJA'
                     WHERE usuario_id = ? AND revocada_en IS NULL
                    """, timestamp(now), userId);
            jdbc.update("""
                    UPDATE dimension_tech.dispositivos_acceso SET revocado_en = ?
                     WHERE usuario_id = ? AND revocado_en IS NULL
                    """, timestamp(now), userId);
            jdbc.update("""
                    UPDATE dimension_tech.usuario_sucursal_asignaciones SET revocado_en = ?
                     WHERE usuario_id = ? AND revocado_en IS NULL
                    """, timestamp(now), userId);
            jdbc.update("""
                    UPDATE dimension_tech.usuario_roles SET revocado_en = ?
                     WHERE usuario_id = ? AND revocado_en IS NULL
                    """, timestamp(now), userId);
        }
        audit(actor.userId(), "EMPLEADO_DADO_DE_BAJA", "empleados", employeeId, "Baja administrativa");
        return new EmployeeStatus(employeeId, "INACTIVO");
    }

    @GetMapping("/positions")
    public List<PositionItem> positions(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        administrator(authorization);
        return jdbc.query("""
                SELECT p.id, p.id::text AS codigo, p.nombre, a.nombre AS area_nombre,
                       r.codigo AS role_code, r.nombre AS role_name
                  FROM dimension_tech.puestos p
                  JOIN dimension_tech.areas a ON a.id = p.area_id AND a.activa = true
                  LEFT JOIN dimension_tech.puesto_roles pr ON pr.puesto_id = p.id AND pr.activo = true
                  LEFT JOIN dimension_tech.roles r ON r.id = pr.rol_id AND r.activo = true
                 WHERE p.activo = true
                 ORDER BY a.nombre, p.nombre
                """, (rs, row) -> new PositionItem(
                    rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("nombre"),
                    rs.getString("area_nombre"), rs.getString("role_code"), rs.getString("role_name")));
    }

    @GetMapping("/areas")
    public List<AreaItem> areas(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        administrator(authorization);
        return jdbc.query("""
                SELECT id, nombre FROM dimension_tech.areas
                 WHERE activa = true ORDER BY nombre
                """, (rs, row) -> new AreaItem(rs.getObject("id", UUID.class), rs.getString("nombre")));
    }

    @GetMapping("/positions")
    public List<PositionItem> positions(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        administrator(authorization);
        return jdbc.query("""
                SELECT p.id, p.area_id, a.nombre AS area_nombre, p.nombre,
                       pr.rol_id, r.nombre AS rol_nombre, r.codigo AS rol_codigo
                  FROM dimension_tech.puestos p
                  JOIN dimension_tech.areas a ON a.id = p.area_id AND a.activa = true
                  JOIN dimension_tech.puesto_roles pr ON pr.puesto_id = p.id AND pr.activo = true
                  JOIN dimension_tech.roles r ON r.id = pr.rol_id AND r.activo = true
                 WHERE p.activo = true
                 ORDER BY a.nombre, p.nombre
                """, (rs, row) -> new PositionItem(
                    rs.getObject("id", UUID.class), rs.getObject("area_id", UUID.class),
                    rs.getString("area_nombre"), rs.getString("nombre"),
                    rs.getObject("rol_id", UUID.class), rs.getString("rol_nombre"), rs.getString("rol_codigo")));
    }

    @PatchMapping("/positions/{positionId}/permission-profile")
    @Transactional
    public PositionItem mapPositionPermissionProfile(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID positionId,
            @Valid @RequestBody MapPositionRoleRequest request) {
        AuthService.SessionUser actor = administrator(authorization);
        Integer positionActive = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.puestos p
                  JOIN dimension_tech.areas a ON a.id = p.area_id AND a.activa = true
                 WHERE p.id = ? AND p.activo = true
                """, Integer.class, positionId);
        Integer roleActive = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.roles
                 WHERE id = ? AND activo = true
                   AND upper(codigo) NOT IN (
                     'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                     'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
                   )
                """, Integer.class, request.roleId());
        if (positionActive == null || positionActive == 0 || roleActive == null || roleActive == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El puesto o el perfil de permisos no está habilitado");
        }
        List<UUID> currentRoleIds = jdbc.query("""
                SELECT rol_id FROM dimension_tech.puesto_roles
                 WHERE puesto_id = ? AND activo = true FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), positionId);
        if (currentRoleIds.size() == 1 && currentRoleIds.get(0).equals(request.roleId())) {
            return position(positionId);
        }
        jdbc.update("""
                UPDATE dimension_tech.puesto_roles SET activo = false
                 WHERE puesto_id = ? AND activo = true
                """, positionId);
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles(id, puesto_id, rol_id, activo, asignado_por, asignado_en)
                VALUES (?, ?, ?, true, ?, now())
                """, UUID.randomUUID(), positionId, request.roleId(), actor.userId());
        List<PositionEmployee> assignedEmployees = jdbc.query("""
                SELECT u.id AS usuario_id, al.sucursal_id
                  FROM dimension_tech.asignaciones_laborales al
                  JOIN dimension_tech.usuarios u ON u.empleado_id = al.empleado_id
                 WHERE al.puesto_id = ? AND al.vigente_hasta IS NULL
                 FOR UPDATE OF u, al
                """, (rs, row) -> new PositionEmployee(
                    rs.getObject("usuario_id", UUID.class), rs.getObject("sucursal_id", UUID.class)),
                positionId);
        Instant now = Instant.now();
        for (PositionEmployee employee : assignedEmployees) {
            jdbc.update("""
                    UPDATE dimension_tech.usuario_roles SET revocado_en = ?
                     WHERE usuario_id = ? AND es_puesto = true AND revocado_en IS NULL
                    """, java.sql.Timestamp.from(now), employee.userId());
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles
                        (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto, puesto_id)
                    VALUES (?, ?, ?, ?, ?, ?, true, ?)
                    """, UUID.randomUUID(), employee.userId(), request.roleId(), employee.branchId(),
                    actor.userId(), java.sql.Timestamp.from(now), positionId);
            jdbc.update("""
                    UPDATE dimension_tech.sesiones
                       SET revocada_en = ?, motivo_revocacion = 'CAMBIO_PERFIL_PUESTO'
                     WHERE usuario_id = ? AND revocada_en IS NULL
                    """, java.sql.Timestamp.from(now), employee.userId());
        }
        audit(actor.userId(), "PERFIL_PERMISOS_PUESTO_ACTUALIZADO", "ADMINISTRACION",
                "puestos", positionId, "EXITO", "rol " + request.roleId()
                        + "; empleados afectados: " + assignedEmployees.size());
        return position(positionId);
    }

    private PositionItem position(UUID positionId) {
        return jdbc.queryForObject("""
                SELECT p.id, p.area_id, a.nombre AS area_nombre, p.nombre,
                       pr.rol_id, r.nombre AS rol_nombre, r.codigo AS rol_codigo
                  FROM dimension_tech.puestos p
                  JOIN dimension_tech.areas a ON a.id = p.area_id
                  LEFT JOIN dimension_tech.puesto_roles pr ON pr.puesto_id = p.id AND pr.activo = true
                  LEFT JOIN dimension_tech.roles r ON r.id = pr.rol_id
                 WHERE p.id = ?
                """, (rs, row) -> new PositionItem(
                    rs.getObject("id", UUID.class), rs.getObject("area_id", UUID.class),
                    rs.getString("area_nombre"), rs.getString("nombre"),
                    rs.getObject("rol_id", UUID.class), rs.getString("rol_nombre"), rs.getString("rol_codigo")),
                positionId);
    }

    @PostMapping("/positions")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public PositionItem createPosition(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CreatePositionRequest request) {
        AuthService.SessionUser actor = administrator(authorization);
        Integer activeArea = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.areas WHERE id = ? AND activa = true
                """, Integer.class, request.areaId());
        Integer activeRole = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.roles WHERE id = ? AND activo = true
                  AND upper(codigo) NOT IN (
                    'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                    'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
                  )
                """, Integer.class, request.roleId());
        if (activeArea == null || activeArea == 0 || activeRole == null || activeRole == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El área o el perfil de permisos no existe o no está habilitado para puestos operativos");
        }
        UUID positionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.puestos(id, area_id, nombre, descripcion, activo)
                VALUES (?, ?, ?, ?, true)
                """, positionId, request.areaId(), request.name().trim(), blankToNull(request.description()));
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles(id, puesto_id, rol_id, activo, asignado_por, asignado_en)
                VALUES (?, ?, ?, true, ?, now())
                """, UUID.randomUUID(), positionId, request.roleId(), actor.userId());
        audit(actor.userId(), "PUESTO_CREADO_Y_VINCULADO", "puestos", positionId,
                request.name().trim() + " -> perfil " + request.roleId());
        return jdbc.queryForObject("""
                SELECT p.id, p.area_id, a.nombre AS area_nombre, p.nombre,
                       pr.rol_id, r.nombre AS rol_nombre, r.codigo AS rol_codigo
                  FROM dimension_tech.puestos p
                  JOIN dimension_tech.areas a ON a.id = p.area_id
                  JOIN dimension_tech.puesto_roles pr ON pr.puesto_id = p.id AND pr.activo = true
                  JOIN dimension_tech.roles r ON r.id = pr.rol_id
                 WHERE p.id = ?
                """, (rs, row) -> new PositionItem(
                    rs.getObject("id", UUID.class), rs.getObject("area_id", UUID.class),
                    rs.getString("area_nombre"), rs.getString("nombre"),
                    rs.getObject("rol_id", UUID.class), rs.getString("rol_nombre"), rs.getString("rol_codigo")),
                positionId);
    }

    @GetMapping("/areas")
    public List<AreaItem> areas(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        administrator(authorization);
        return jdbc.query("""
                SELECT id, nombre FROM dimension_tech.areas
                 WHERE activa = true ORDER BY nombre
                """, (rs, row) -> new AreaItem(
                    rs.getObject("id", UUID.class), rs.getString("nombre")));
    }

    @PostMapping("/positions")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public PositionItem createPosition(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody CreatePositionRequest request) {
        AuthService.SessionUser actor = administrator(authorization);
        Integer areaExists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.areas WHERE id = ? AND activa = true
                """, Integer.class, request.areaId());
        if (areaExists == null || areaExists == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El área no existe o está inactiva");
        }
        Integer roleExists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.roles
                 WHERE id = ? AND activo = true
                   AND upper(codigo) NOT IN (
                     'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                     'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
                   )
                """, Integer.class, request.roleId());
        if (roleExists == null || roleExists == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El perfil de permisos no existe, está inactivo o es administrativo");
        }
        String name = request.name().trim();
        Integer duplicate = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.puestos
                 WHERE area_id = ? AND upper(nombre) = upper(?)
                """, Integer.class, request.areaId(), name);
        if (duplicate != null && duplicate > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe ese puesto en el área");
        }
        UUID positionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.puestos(id, area_id, nombre, descripcion, activo)
                VALUES (?, ?, ?, ?, true)
                """, positionId, request.areaId(), name, blankToNull(request.description()));
        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles
                    (id, puesto_id, rol_id, activo, asignado_por, asignado_en)
                VALUES (?, ?, ?, true, ?, now())
                """, UUID.randomUUID(), positionId, request.roleId(), actor.userId());
        audit(actor.userId(), "PUESTO_CREADO", "puestos", positionId, name);
        return jdbc.queryForObject("""
                SELECT p.id, p.id::text AS codigo, p.nombre, a.nombre AS area_nombre,
                       r.codigo AS role_code, r.nombre AS role_name
                  FROM dimension_tech.puestos p
                  JOIN dimension_tech.areas a ON a.id = p.area_id
                  JOIN dimension_tech.puesto_roles pr ON pr.puesto_id = p.id AND pr.activo = true
                  JOIN dimension_tech.roles r ON r.id = pr.rol_id
                 WHERE p.id = ?
                """, (rs, row) -> new PositionItem(
                    rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("nombre"),
                    rs.getString("area_nombre"), rs.getString("role_code"), rs.getString("role_name")),
                positionId);
    }

    @PatchMapping("/positions/{positionId}/deactivate")
    @Transactional
    public PositionStatus deactivatePosition(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID positionId) {
        AuthService.SessionUser actor = administrator(authorization);
        List<UUID> locked = jdbc.query("""
                SELECT id FROM dimension_tech.puestos WHERE id = ? FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), positionId);
        if (locked.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Puesto inexistente");
        Integer assigned = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.asignaciones_laborales
                 WHERE puesto_id = ? AND vigente_hasta IS NULL
                """, Integer.class, positionId);
        if (assigned != null && assigned > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede desactivar un puesto con empleados asignados. Reasigná primero esos empleados.");
        }
        jdbc.update("UPDATE dimension_tech.puestos SET activo = false WHERE id = ?", positionId);
        jdbc.update("UPDATE dimension_tech.puesto_roles SET activo = false WHERE puesto_id = ? AND activo = true", positionId);
        audit(actor.userId(), "PUESTO_DESACTIVADO", "puestos", positionId, "Sin empleados asignados");
        return new PositionStatus(positionId, false);
    }

    @GetMapping("/roles")
    public List<RoleItem> roles(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        administrator(authorization);
        return jdbc.query("""
                SELECT id, codigo, nombre
                  FROM dimension_tech.roles
                 WHERE activo = true
                   AND upper(codigo) NOT IN (
                     'ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                     'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO'
                   )
                 ORDER BY nivel, nombre
                """, (rs, row) -> new RoleItem(
                    rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("nombre")));
    }

    @GetMapping("/devices")
    public List<DeviceItem> devices(
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        administrator(authorization);
        return jdbc.query("""
                SELECT d.id, d.nombre, d.plataforma, d.confianza, last_user.user_id,
                       COALESCE(last_user.empleado_nombre, 'Sin usuario reciente') AS empleado_nombre,
                       d.sucursal_id, b.nombre AS sucursal_nombre, d.puesto_codigo,
                       d.ultimo_acceso_en, d.revocado_en
                  FROM dimension_tech.dispositivos_terminales d
                  LEFT JOIN dimension_tech.sucursales b ON b.id = d.sucursal_id
                  LEFT JOIN LATERAL (
                    SELECT u.id AS user_id, p.nombres || ' ' || p.apellidos AS empleado_nombre
                      FROM dimension_tech.dispositivos_acceso da
                      JOIN dimension_tech.usuarios u ON u.id = da.usuario_id
                      LEFT JOIN dimension_tech.empleados e ON e.id = u.empleado_id
                      LEFT JOIN dimension_tech.personas p ON p.id = e.persona_id
                     WHERE da.terminal_id = d.id AND da.revocado_en IS NULL
                     ORDER BY da.ultimo_acceso_en DESC NULLS LAST
                     LIMIT 1
                  ) last_user ON true
                 ORDER BY d.revocado_en NULLS FIRST, d.nombre
                """, (rs, row) -> new DeviceItem(
                    rs.getObject("id", UUID.class), rs.getString("nombre"), rs.getString("plataforma"),
                    rs.getString("confianza"), rs.getObject("user_id", UUID.class),
                    rs.getString("empleado_nombre"), rs.getObject("sucursal_id", UUID.class),
                    rs.getString("sucursal_nombre"), rs.getString("puesto_codigo"),
                    rs.getTimestamp("ultimo_acceso_en") == null ? null
                        : rs.getTimestamp("ultimo_acceso_en").toInstant(),
                    rs.getTimestamp("revocado_en") != null));
    }

    @PostMapping("/device-pairings")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public DevicePairingCreated createDevicePairing(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody DevicePairingRequest request) {
        AuthService.SessionUser actor = administrator(authorization);
        String workstation = request.workstationCode().trim().toUpperCase(Locale.ROOT);
        if (!List.of("RECEPCION", "TALLER_TECNICO", "INVENTARIO_COMPRAS",
                "CAJA_VENTAS", "TESORERIA").contains(workstation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Puesto físico no válido");
        }
        Integer active = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.sucursales
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                """, Integer.class, request.branchId());
        if (active == null || active == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La sucursal debe estar habilitada");
        }
        int minutes = request.expiresMinutes() == null ? 30 : request.expiresMinutes();
        if (minutes < 5 || minutes > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La vigencia debe ser de 5 a 120 minutos");
        }
        String code = tokens.generate().substring(0, 12).toUpperCase(Locale.ROOT);
        Instant expiresAt = Instant.now().plusSeconds(minutes * 60L);
        jdbc.update("""
                INSERT INTO dimension_tech.dispositivo_vinculaciones
                    (id, codigo_hash, sucursal_id, puesto_codigo, creado_por, creado_en, vence_en)
                VALUES (?, ?, ?, ?, ?, now(), ?)
                """, UUID.randomUUID(), tokens.digest(code), request.branchId(),
                workstation, actor.userId(), java.sql.Timestamp.from(expiresAt));
        audit(actor.userId(), "CODIGO_VINCULACION_DISPOSITIVO_CREADO",
                "dispositivo_vinculaciones", null, request.branchId() + " / " + workstation);
        return new DevicePairingCreated(code, request.branchId(), workstation, expiresAt);
    }

    @PatchMapping("/devices/{deviceId}/assignment")
    @Transactional
    public DeviceAssignment assignDevice(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID deviceId,
            @Valid @RequestBody DeviceAssignmentRequest request) {
        AuthService.SessionUser actor = administrator(authorization);
        String workstation = request.workstationCode().trim().toUpperCase(Locale.ROOT);
        if (!List.of("RECEPCION", "TALLER_TECNICO", "INVENTARIO_COMPRAS",
                "CAJA_VENTAS", "TESORERIA").contains(workstation)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Puesto físico no válido");
        }
        Integer activeBranch = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.sucursales
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                """, Integer.class, request.branchId());
        if (activeBranch == null || activeBranch == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La sucursal debe estar habilitada");
        }
        List<UUID> terminals = jdbc.query("""
                SELECT id FROM dimension_tech.dispositivos_terminales
                 WHERE id = ? AND revocado_en IS NULL FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), deviceId);
        if (terminals.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Dispositivo inexistente o revocado");
        }
        jdbc.update("""
                UPDATE dimension_tech.dispositivos_terminales
                   SET sucursal_id = ?, puesto_codigo = ?, asignado_por = ?, asignado_en = now()
                 WHERE id = ? AND revocado_en IS NULL
                """, request.branchId(), workstation, actor.userId(), deviceId);
        jdbc.update("""
                UPDATE dimension_tech.sesiones
                   SET revocada_en = now(), motivo_revocacion = 'REASIGNACION_DISPOSITIVO'
                 WHERE dispositivo_id = ? AND revocada_en IS NULL
                """, deviceId);
        audit(actor.userId(), "DISPOSITIVO_ASIGNADO", "dispositivos_acceso", deviceId,
                request.branchId() + " / " + workstation);
        return new DeviceAssignment(deviceId, request.branchId(), workstation);
    }

    private boolean roleMatches(String workstation, String roleCode) {
        if (roleCode == null) return false;
        String role = roleCode.toUpperCase(Locale.ROOT);
        return switch (workstation) {
            case "RECEPCION" -> List.of("RECEPCION").contains(role);
            case "TALLER_TECNICO" -> List.of("TALLER_TECNICO", "TECNICO", "TALLER").contains(role);
            case "INVENTARIO_COMPRAS" -> List.of("INVENTARIO_COMPRAS", "INVENTARIO", "COMPRAS").contains(role);
            case "CAJA_VENTAS" -> List.of("CAJA_VENTAS", "CAJA", "VENTAS").contains(role);
            case "TESORERIA" -> List.of("TESORERIA").contains(role);
            default -> false;
        };
    }

    private AuthService.SessionUser administrator(String authorization) {
        AuthService.SessionUser actor = auth.authenticate(bearer(authorization));
        auth.requireAdministrator(actor);
        return actor;
    }

    private void audit(UUID actor, String action, String entity, UUID entityId, String reason) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, motivo, ocurrido_en)
                VALUES (?, ?, ?, 'ADMINISTRACION', ?, ?, 'EXITO', ?, now())
                """, UUID.randomUUID(), actor, action, entity, entityId, reason);
    }

    private String bearer(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) return null;
        return authorization.substring(7).trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record Access(boolean allowed) {}
    public record OrganizationItem(UUID id, String name) {}
    public record BranchItem(UUID id, String code, String name, String address, String city,
                             String province, String status, int employeeCount, int deviceCount) {}
    public record CreateBranchRequest(@NotNull UUID organizationId, @NotBlank @Size(max = 24) String code,
                                      @NotBlank @Size(max = 100) String name, @Size(max = 180) String address,
                                      @Size(max = 100) String city, @Size(max = 100) String province) {}
    public record BranchCreated(UUID id, String code, String name, String status) {}
    public record BranchStatusRequest(@NotBlank String status) {}
    public record BranchStatus(UUID id, String status) {}
    public record BranchIndicator(UUID branchId, String branchName, int openOrders, int overdueOrders,
                                  int salesToday, int openCashSessions, int lowStockProducts) {}
    public record CreateEmployeeRequest(@NotBlank @Size(max = 120) String firstName,
                                        @NotBlank @Size(max = 120) String lastName,
                                        @NotBlank @Size(max = 32) String documentNumber,
                                        @NotBlank @Size(max = 24) String employeeCode,
                                        @Size(max = 254) String email, @Size(max = 32) String phone,
                                        LocalDate hireDate) {}
    public record EmployeeCreated(UUID employeeId, UUID personId, String employeeCode,
                                  String name, String status) {}
    public record EmployeeStatus(UUID employeeId, String status) {}
    public record EmployeeItem(UUID employeeId, UUID personId, UUID userId, String name, String email,
                               String employeeCode, String status, UUID branchId, String branchName,
                               UUID positionId, String positionName, String roleCode) {}
    public record PositionItem(UUID id, String code, String name, String areaName,
                               String roleCode, String roleName) {}
    public record AreaItem(UUID id, String name) {}
    public record CreatePositionRequest(@NotNull UUID areaId, @NotNull UUID roleId,
                                        @NotBlank @Size(max = 100) String name,
                                        @Size(max = 500) String description) {}
    public record PositionStatus(UUID id, boolean active) {}
    public record RoleItem(UUID id, String code, String name) {}
    public record DeviceItem(UUID id, String name, String platform, String confidence, UUID userId,
                             String employeeName, UUID branchId, String branchName, String workstationCode,
                             Instant lastSeenAt, boolean revoked) {}
    public record DeviceAssignmentRequest(@NotNull UUID branchId, @NotBlank String workstationCode) {}
    public record DevicePairingRequest(@NotNull UUID branchId, @NotBlank String workstationCode,
                                       Integer expiresMinutes) {}
    public record DevicePairingCreated(String code, UUID branchId, String workstationCode, Instant expiresAt) {}
    public record DeviceAssignment(UUID deviceId, UUID branchId, String workstationCode) {}

}
