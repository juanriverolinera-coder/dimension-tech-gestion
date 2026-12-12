package ar.com.dimensiontech.gestion.admin;

import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * One-time, installation-only bootstrap. It is disabled unless a strong secret
 * is supplied through DIMENSION_TECH_BOOTSTRAP_TOKEN and refuses to run after
 * the first administrator exists.
 */
@RestController
@RequestMapping("/api/v1/bootstrap")
public class FirstAdministratorBootstrapController {
    private static final String ADMIN_ROLE = "ADMIN_PRINCIPAL";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final CredentialEncoder credentials;
    private final String bootstrapToken;

    public FirstAdministratorBootstrapController(
            JdbcTemplate jdbc,
            CredentialEncoder credentials,
            @Value("${dimension-tech.bootstrap.token:}") String bootstrapToken) {
        this.jdbc = jdbc;
        this.credentials = credentials;
        this.bootstrapToken = bootstrapToken == null ? "" : bootstrapToken;
    }

    @PostMapping("/first-administrator")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public BootstrapResult createFirstAdministrator(
            @RequestHeader(value = "X-Installation-Bootstrap-Token", required = false) String suppliedToken,
            @Valid @RequestBody BootstrapRequest request) {
        verifyInstallationToken(suppliedToken);
        validatePassword(request.password());

        jdbc.execute("SELECT pg_advisory_xact_lock(hashtext('dimension-tech:first-administrator'))");

        Integer completed = jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.installation_bootstrap", Integer.class);
        if (completed != null && completed > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La puesta en marcha inicial ya fue completada y no puede repetirse");
        }

        Integer existing = jdbc.queryForObject("""
                SELECT count(*)
                  FROM dimension_tech.usuario_roles ur
                  JOIN dimension_tech.roles r ON r.id = ur.rol_id
                 WHERE ur.revocado_en IS NULL AND r.activo = true
                   AND upper(r.codigo) IN (
                     'ADMIN','ADMIN_PRINCIPAL','ADMIN_SECUNDARIO',
                     'ADMINISTRADOR_PRINCIPAL','ADMINISTRADOR_SECUNDARIO'
                   )
                """, Integer.class);
        if (existing != null && existing > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La instalación ya tiene un administrador; la puesta en marcha inicial está cerrada");
        }

        UUID organizationId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        UUID personId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        Instant now = Instant.now();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String firstName = request.firstName().trim();
        String lastName = request.lastName().trim();
        String legalName = request.organizationLegalName().trim();
        String tradeName = blankToNull(request.organizationName());
        String branchName = request.branchName().trim();
        String branchCode = request.branchCode().trim().toUpperCase(Locale.ROOT);

        Integer duplicate = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.usuarios WHERE lower(email_login) = lower(?)
                """, Integer.class, email);
        if (duplicate != null && duplicate > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El correo ya está registrado");
        }

        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones
                    (id, razon_social, nombre_fantasia, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, ?, ?, 'EMPRESA', 'AR', 'ACTIVA', ?, ?)
                """, organizationId, legalName, tradeName == null ? "Dimensión Tech" : tradeName, timestamp(now), timestamp(now));

        jdbc.update("""
                INSERT INTO dimension_tech.sucursales
                    (id, organizacion_id, codigo, nombre, tipo, direccion_linea, localidad,
                     provincia, pais, zona_horaria, estado, creada_en, actualizada_en)
                VALUES (?, ?, ?, ?, 'LOCAL', ?, ?, ?, 'AR',
                        'America/Argentina/Buenos_Aires', 'ACTIVO', ?, ?)
                """, branchId, organizationId, branchCode, branchName,
                blankToNull(request.branchAddress()), blankToNull(request.locality()),
                blankToNull(request.province()), timestamp(now), timestamp(now));

        jdbc.query("SELECT dimension_tech.asegurar_deposito_operativo(?)", rs -> null, branchId);
        jdbc.query("SELECT dimension_tech.asegurar_caja_pos_principales(?)", rs -> null, branchId);
        jdbc.query("SELECT dimension_tech.asegurar_tesoreria_operativa(?)", rs -> null, branchId);

        String systemDocument = "BOOTSTRAP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento,
                     email_principal, estado, creado_en, actualizado_en)
                VALUES (?, ?, ?, 'OTRO', ?, 'AR', ?, 'ACTIVO', ?, ?)
                """, personId, firstName, lastName, systemDocument, email, timestamp(now), timestamp(now));

        jdbc.update("""
                INSERT INTO dimension_tech.usuarios
                    (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                     mfa_obligatorio, credencial_actualizada_en, creado_en,
                     debe_cambiar_credencial, credencial_temporal_hasta,
                     intentos_fallidos, bloqueado_hasta, ultimo_intento_fallido_en)
                VALUES (?, ?, NULL, ?, ?, 'ACTIVO', false, ?, ?, false, NULL, 0, NULL, NULL)
                """, userId, personId, email, credentials.encode(request.password()), timestamp(now), timestamp(now));

        UUID adminRoleId = jdbc.query("""
                SELECT id FROM dimension_tech.roles
                 WHERE codigo = ? AND activo = true
                """, (rs, row) -> rs.getObject(1, UUID.class), ADMIN_ROLE)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR,
                        "No está instalado el catálogo inicial de administración"));

        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto, puesto_id)
                VALUES (?, ?, ?, NULL, ?, ?, false, NULL)
                """, UUID.randomUUID(), userId, adminRoleId, userId, timestamp(now));

        jdbc.update("""
                INSERT INTO dimension_tech.puesto_roles
                    (id, puesto_id, rol_id, activo, asignado_por, asignado_en)
                SELECT gen_random_uuid(), p.id, r.id, true, ?, ?
                  FROM dimension_tech.puestos p
                  JOIN dimension_tech.areas a ON a.id = p.area_id
                  JOIN dimension_tech.roles r ON r.activo = true
                 WHERE (a.nombre = 'Recepción' AND r.codigo = 'RECEPCION')
                    OR (a.nombre = 'Taller técnico' AND r.codigo = 'TALLER_TECNICO')
                    OR (a.nombre = 'Inventario y compras' AND r.codigo = 'INVENTARIO_COMPRAS')
                    OR (a.nombre = 'Caja y ventas' AND r.codigo = 'CAJA_VENTAS')
                    OR (a.nombre = 'Tesorería' AND r.codigo = 'TESORERIA')
                ON CONFLICT (puesto_id) WHERE activo = true DO NOTHING
                """, userId, timestamp(now));

        jdbc.update("""
                INSERT INTO dimension_tech.installation_bootstrap
                    (id, completed_at, administrator_user_id, organization_id)
                VALUES (1, ?, ?, ?)
                """, timestamp(now), userId, organizationId);

        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, motivo, ocurrido_en)
                VALUES (?, ?, 'PRIMER_ADMINISTRADOR_CREADO', 'INSTALACION', 'organizaciones', ?, 'EXITO',
                        'Puesta en marcha inicial de un solo uso', ?)
                """, UUID.randomUUID(), userId, organizationId, timestamp(now));

        return new BootstrapResult(userId, email, organizationId, branchId,
                "Administrador principal creado. Ingresá con el correo y la contraseña elegidos.");
    }

    private void verifyInstallationToken(String supplied) {
        if (bootstrapToken.length() < 32) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Puesta en marcha inicial no habilitada");
        }
        if (supplied == null || !MessageDigest.isEqual(
                bootstrapToken.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Clave de instalación inválida");
        }
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 12 || password.length() > 128
                || password.chars().noneMatch(Character::isUpperCase)
                || password.chars().noneMatch(Character::isLowerCase)
                || password.chars().noneMatch(Character::isDigit)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La contraseña debe tener entre 12 y 128 caracteres, con mayúscula, minúscula y número");
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private java.sql.Timestamp timestamp(Instant value) {
        return java.sql.Timestamp.from(value);
    }

    public record BootstrapRequest(
            @NotBlank @Size(max = 120) String firstName,
            @NotBlank @Size(max = 120) String lastName,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 128) String password,
            @NotBlank @Size(max = 180) String organizationLegalName,
            @Size(max = 180) String organizationName,
            @NotBlank @Size(max = 24) String branchCode,
            @NotBlank @Size(max = 100) String branchName,
            @Size(max = 180) String branchAddress,
            @Size(max = 100) String locality,
            @Size(max = 100) String province) {}

    public record BootstrapResult(UUID administratorId, String email, UUID organizationId,
                                  UUID branchId, String message) {}
}
