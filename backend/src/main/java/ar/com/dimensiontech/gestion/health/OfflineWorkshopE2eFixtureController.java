package ar.com.dimensiontech.gestion.health;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

/**
 * Disposable fixture API used only by the Android + PostgreSQL CI workflow.
 * It is not registered unless the explicit offline-e2e Spring profile is active.
 */
@RestController
@Profile("offline-e2e")
@RequestMapping("/__test/offline-workshop")
public class OfflineWorkshopE2eFixtureController {
    private final JdbcTemplate jdbc;
    private final CredentialEncoder credentials;
    private final AuthService auth;
    private final SessionTokenGenerator tokens;
    private final ConcurrentHashMap<UUID, Fixture> fixtures = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, AuthFixture> authFixtures = new ConcurrentHashMap<>();

    public OfflineWorkshopE2eFixtureController(
            JdbcTemplate jdbc, CredentialEncoder credentials, AuthService auth, SessionTokenGenerator tokens) {
        this.jdbc = jdbc;
        this.credentials = credentials;
        this.auth = auth;
        this.tokens = tokens;
    }

    @PostMapping("/fixture")
    public FixtureResponse createFixture() {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        UUID organization = UUID.randomUUID();
        UUID branchA = UUID.randomUUID();
        UUID branchB = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        UUID employee = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID role = UUID.randomUUID();
        UUID customerPerson = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID deviceType = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        UUID model = UUID.randomUUID();
        UUID equipment = UUID.randomUUID();
        UUID orderState = UUID.randomUUID();
        UUID orderA = UUID.randomUUID();
        UUID orderB = UUID.randomUUID();
        UUID interventionA = UUID.randomUUID();
        UUID interventionB = UUID.randomUUID();
        String email = "offline-e2e-" + tag + "@example.invalid";
        String password = "Offline-E2E-" + tag + "-Password!";

        jdbc.update("""
            INSERT INTO dimension_tech.organizaciones
                (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
            VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
            """, organization, "Organización E2E " + tag);
        insertBranch(branchA, organization, "W-E2A-" + tag, "Sucursal A " + tag);
        insertBranch(branchB, organization, "W-E2B-" + tag, "Sucursal B " + tag);

        jdbc.update("""
            INSERT INTO dimension_tech.personas
                (id, nombres, apellidos, tipo_documento, numero_documento,
                 pais_documento, estado, creado_en, actualizado_en)
            VALUES (?, 'Técnico', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
            """, person, tag, "E2E-TECH-" + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.empleados
                (id, persona_id, legajo, fecha_ingreso, estado_laboral, creado_en)
            VALUES (?, ?, ?, current_date, 'ACTIVO', now())
            """, employee, person, "E2E-" + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.usuarios
                (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                 mfa_obligatorio, debe_cambiar_credencial, intentos_fallidos,
                 credencial_actualizada_en, creado_en)
            VALUES (?, ?, ?, ?, ?, 'ACTIVO', false, false, 0, now(), now())
            """, user, person, employee, email, credentials.encode(password));
        jdbc.update("""
            INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
            VALUES (?, ?, 'Rol E2E de taller', 1, true)
            """, role, "E2E_WORKSHOP_" + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.usuario_roles
                (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
            VALUES (?, ?, ?, NULL, ?, now())
            """, UUID.randomUUID(), user, role, user);

        for (String code : List.of("ordenes.ver", "intervenciones.ver", "calidad.ver")) {
            jdbc.update("""
                INSERT INTO dimension_tech.permisos (id, codigo, modulo, accion, recurso)
                VALUES (?, ?, 'TALLER', 'VER', 'ORDEN')
                ON CONFLICT (codigo) DO NOTHING
                """, UUID.randomUUID(), code);
            UUID permissionId = jdbc.queryForObject(
                    "SELECT id FROM dimension_tech.permisos WHERE codigo = ?",
                    UUID.class, code);
            jdbc.update("""
                INSERT INTO dimension_tech.rol_permisos
                    (id, rol_id, permiso_id, alcance, creado_en)
                VALUES (?, ?, ?, 'GLOBAL', now())
                ON CONFLICT DO NOTHING
                """, UUID.randomUUID(), role, permissionId);
        }

        jdbc.update("""
            INSERT INTO dimension_tech.personas
                (id, nombres, apellidos, tipo_documento, numero_documento,
                 pais_documento, estado, creado_en, actualizado_en)
            VALUES (?, 'Cliente', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
            """, customerPerson, tag, "E2E-C-" + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.clientes
                (id, persona_id, codigo_cliente, origen_alta, categoria,
                 limite_credito, moneda_credito, plazo_credito_dias,
                 requiere_aprobacion_credito, estado, creado_en, actualizado_en)
            VALUES (?, ?, ?, 'manual', 'particular', 0, 'ARS', 0, false,
                    'activo', now(), now())
            """, customer, customerPerson, "E2E-CLI-" + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.tipos_equipo (id, codigo, nombre, requiere_imei, estado)
            VALUES (?, ?, 'Teléfono E2E', false, 'activo')
            """, deviceType, "E2E-CEL-" + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.marcas (id, nombre, estado, creado_en)
            VALUES (?, ?, 'activa', now())
            """, brand, "Marca E2E " + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.modelos (id, marca_id, nombre, estado, creado_en)
            VALUES (?, ?, ?, 'activo', now())
            """, model, brand, "Modelo E2E " + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.equipos
                (id, tipo_equipo_id, marca_id, modelo_id, creado_en, actualizado_en)
            VALUES (?, ?, ?, ?, now(), now())
            """, equipment, deviceType, brand, model);
        jdbc.update("""
            INSERT INTO dimension_tech.estados_orden
                (id, codigo, nombre, orden_visual, es_final, activo)
            VALUES (?, ?, 'Recibida E2E', 1, false, true)
            """, orderState, "E2E-RECIBIDA-" + tag);

        insertOrder(orderA, "A-ORDER-" + tag, branchA, customer, equipment, orderState, user, 1);
        insertOrder(orderB, "B-CACHE-" + tag, branchB, customer, equipment, orderState, user, 1);
        insertIntervention(interventionA, orderA, user, "A-INTERVENTION-" + tag);
        insertIntervention(interventionB, orderB, user, "B-INTERVENTION-CACHED-" + tag);

        AuthService.LoginResult login = auth.login(email, password);
        UUID fixtureId = UUID.randomUUID();
        fixtures.put(fixtureId, new Fixture(orderB, interventionB, "B-UPD-" + tag,
                "B-INTERVENTION-UPDATED-" + tag));
        return new FixtureResponse(fixtureId, login.accessToken(), email,
                branchA, branchB, orderA, orderB,
                "E2E-A-" + tag, "E2E-B-CACHED-" + tag,
                "A-INTERVENTION-" + tag, "B-INTERVENTION-CACHED-" + tag,
                "E2E-B-UPDATED-" + tag, "B-INTERVENTION-UPDATED-" + tag);
    }


    @PostMapping("/auth-fixture")
    public AuthFixtureResponse createAuthFixture() {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        UUID organization = UUID.randomUUID();
        UUID branchA = UUID.randomUUID();
        UUID branchB = UUID.randomUUID();
        UUID adminPerson = UUID.randomUUID();
        UUID adminUser = UUID.randomUUID();
        UUID employeePerson = UUID.randomUUID();
        UUID employee = UUID.randomUUID();
        UUID employeeUser = UUID.randomUUID();
        UUID adminRole = UUID.randomUUID();
        UUID employeeRole = UUID.randomUUID();
        UUID area = UUID.randomUUID();
        UUID position = UUID.randomUUID();
        String adminEmail = "offline-admin-" + tag + "@example.invalid";
        String employeeEmail = "offline-employee-" + tag + "@example.invalid";
        String adminPassword = "Admin-E2E-" + tag + "-Password!";
        String employeePassword = "Employee-E2E-" + tag + "-Password!";
        String pairingCode = ("PAIR-" + tag).toUpperCase(java.util.Locale.ROOT);
        String fingerprint = "android-e2e-" + tag;

        jdbc.update("""
            INSERT INTO dimension_tech.organizaciones
                (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
            VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
            """, organization, "Organización auth E2E " + tag);
        insertBranch(branchA, organization, "AUTH-A-" + tag, "Sucursal auth A " + tag);
        insertBranch(branchB, organization, "AUTH-B-" + tag, "Sucursal auth B " + tag);

        jdbc.update("""
            INSERT INTO dimension_tech.personas
                (id, nombres, apellidos, tipo_documento, numero_documento,
                 pais_documento, estado, creado_en, actualizado_en)
            VALUES (?, 'Admin', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
            """, adminPerson, tag, "AUTH-ADMIN-" + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.usuarios
                (id, persona_id, email_login, hash_credencial, estado,
                 mfa_obligatorio, debe_cambiar_credencial, intentos_fallidos,
                 credencial_actualizada_en, creado_en)
            VALUES (?, ?, ?, ?, 'ACTIVO', false, false, 0, now(), now())
            """, adminUser, adminPerson, adminEmail, credentials.encode(adminPassword));

        jdbc.update("""
            INSERT INTO dimension_tech.personas
                (id, nombres, apellidos, tipo_documento, numero_documento,
                 pais_documento, estado, creado_en, actualizado_en)
            VALUES (?, 'Empleado', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
            """, employeePerson, tag, "AUTH-EMP-" + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.empleados
                (id, persona_id, legajo, fecha_ingreso, estado_laboral, creado_en)
            VALUES (?, ?, ?, current_date, 'ACTIVO', now())
            """, employee, employeePerson, "AUTH-" + tag);
        jdbc.update("""
            INSERT INTO dimension_tech.usuarios
                (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                 mfa_obligatorio, debe_cambiar_credencial, intentos_fallidos,
                 credencial_actualizada_en, creado_en)
            VALUES (?, ?, ?, ?, ?, 'ACTIVO', false, false, 0, now(), now())
            """, employeeUser, employeePerson, employee, employeeEmail, credentials.encode(employeePassword));

        jdbc.update("""
            INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
            VALUES (?, 'ADMIN', 'Administración E2E', 10, true)
            """, adminRole);
        jdbc.update("""
            INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
            VALUES (?, 'TECNICO', 'Técnico E2E', 1, true)
            """, employeeRole);
        jdbc.update("""
            INSERT INTO dimension_tech.usuario_roles
                (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
            VALUES (?, ?, ?, NULL, ?, now())
            """, UUID.randomUUID(), adminUser, adminRole, adminUser);

        jdbc.update("INSERT INTO dimension_tech.areas (id, nombre, activa) VALUES (?, 'Taller E2E', true)", area);
        jdbc.update("""
            INSERT INTO dimension_tech.puestos (id, area_id, nombre, descripcion, activo)
            VALUES (?, ?, 'Taller técnico E2E', 'Puesto para prueba de autenticación', true)
            """, position, area);
        jdbc.update("""
            INSERT INTO dimension_tech.usuario_sucursal_asignaciones
                (id, usuario_id, sucursal_id, asignado_por, asignado_en)
            VALUES (?, ?, ?, ?, now())
            """, UUID.randomUUID(), employeeUser, branchA, adminUser);
        jdbc.update("""
            INSERT INTO dimension_tech.asignaciones_laborales
                (id, empleado_id, sucursal_id, area_id, puesto_id, vigente_desde)
            VALUES (?, ?, ?, ?, ?, current_date)
            """, UUID.randomUUID(), employee, branchA, area, position);
        jdbc.update("""
            INSERT INTO dimension_tech.usuario_roles
                (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en, es_puesto, puesto_id)
            VALUES (?, ?, ?, ?, ?, now(), true, ?)
            """, UUID.randomUUID(), employeeUser, employeeRole, branchA, adminUser, position);
        jdbc.update("""
            INSERT INTO dimension_tech.puesto_roles
                (id, puesto_id, rol_id, activo, asignado_por, asignado_en)
            VALUES (?, ?, ?, true, ?, now())
            """, UUID.randomUUID(), position, employeeRole, adminUser);

        byte[] pairingHash = tokens.digest(pairingCode);
        jdbc.update("""
            INSERT INTO dimension_tech.dispositivo_vinculaciones
                (id, codigo_hash, sucursal_id, puesto_codigo, creado_por, creado_en, vence_en)
            VALUES (?, ?, ?, 'TALLER_TECNICO', ?, now(), now() + interval '30 minutes')
            """, UUID.randomUUID(), pairingHash, branchA, adminUser);

        AuthService.LoginResult adminLogin = auth.login(adminEmail, adminPassword);
        AuthService.LoginResult employeeLogin = auth.login(employeeEmail, employeePassword,
                fingerprint, "Android E2E " + tag, "ANDROID", pairingCode);
        UUID fixtureId = UUID.randomUUID();
        authFixtures.put(fixtureId, new AuthFixture(employeeUser, branchB));
        return new AuthFixtureResponse(fixtureId, employeeLogin.accessToken(), adminLogin.accessToken(),
                employeeEmail, branchA, branchB, position, "Taller técnico E2E");
    }

    @PostMapping("/auth-fixture/{fixtureId}/transfer")
    public void transferAuthFixture(@PathVariable UUID fixtureId,
                                    @RequestHeader("Authorization") String authorization) {
        AuthFixture fixture = authFixtures.get(fixtureId);
        if (fixture == null) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.NOT_FOUND, "Fixture de autenticación inexistente");
        String token = authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7) : "";
        AuthService.SessionUser administrator = auth.authenticate(token);
        auth.transferEmployeeBranch(administrator, fixture.employeeUser(), fixture.branchB(),
                "Prueba E2E Android: transferencia administrativa");
    }

    @PostMapping("/fixture/{fixtureId}/refresh")
    public void refreshFixture(@PathVariable UUID fixtureId) {
        Fixture fixture = fixtures.get(fixtureId);
        if (fixture == null) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.NOT_FOUND, "Fixture E2E inexistente");
        jdbc.update("UPDATE dimension_tech.ordenes SET numero_orden = ? WHERE id = ?",
                fixture.updatedOrderNumber(), fixture.orderB());
        jdbc.update("UPDATE dimension_tech.orden_intervenciones SET descripcion = ? WHERE id = ?",
                fixture.updatedInterventionDescription(), fixture.interventionB());
    }

    private void insertBranch(UUID id, UUID organization, String code, String name) {
        jdbc.update("""
            INSERT INTO dimension_tech.sucursales
                (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                 estado, creada_en, actualizada_en)
            VALUES (?, ?, ?, ?, 'sucursal', 'AR', 'America/Argentina/Buenos_Aires',
                    'activa', now(), now())
            """, id, organization, code, name);
    }

    private void insertOrder(UUID id, String number, UUID branch, UUID customer,
                             UUID equipment, UUID status, UUID actor, long sequence) {
        jdbc.update("""
            INSERT INTO dimension_tech.ordenes
                (id, numero_orden, secuencia_anual, anio, sucursal_id,
                 cliente_id, equipo_id, estado_orden_id, prioridad, canal_ingreso,
                 fecha_recepcion, creado_por, creado_en, actualizado_en)
            VALUES (?, ?, ?, 2099, ?, ?, ?, ?, 'normal', 'mostrador',
                    now(), ?, now(), now())
            """, id, number, sequence, branch, customer, equipment, status, actor);
    }

    private void insertIntervention(UUID id, UUID order, UUID actor, String description) {
        jdbc.update("""
            INSERT INTO dimension_tech.orden_intervenciones
                (id, orden_id, tipo_intervencion, descripcion, estado, prioridad,
                 creado_por, creado_en)
            VALUES (?, ?, 'REPARACION', ?, 'PENDIENTE', 'NORMAL', ?, now())
            """, id, order, description, actor);
    }


    private record AuthFixture(UUID employeeUser, UUID branchB) {}
    public record AuthFixtureResponse(UUID fixtureId, String employeeAccessToken, String administratorAccessToken,
            String employeeEmail, UUID branchA, UUID branchB, UUID positionId, String positionName) {}

    private record Fixture(UUID orderB, UUID interventionB,
                           String updatedOrderNumber, String updatedInterventionDescription) {}
    public record FixtureResponse(UUID fixtureId, String accessToken, String accountScope,
            UUID branchA, UUID branchB, UUID orderA, UUID orderB,
            String orderANumber, String orderBNumber,
            String interventionADescription, String interventionBDescription,
            String updatedOrderBNumber, String updatedInterventionBDescription) {}
}
