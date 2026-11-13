package ar.com.dimensiontech.gestion.auth;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

@SpringBootTest
class AuthServiceIntegrationTest {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AuthService auth;
    @Autowired private CredentialEncoder encoder;
    @Autowired private ar.com.dimensiontech.gestion.customers.CustomerService customers;
    @Autowired private ar.com.dimensiontech.gestion.equipment.EquipmentService equipment;

    private UUID adminUser;
    private UUID adminPerson;
    private UUID adminEmployee;
    private UUID adminRole;
    private AuthService.SessionUser adminSession;

    @BeforeEach
    void createMinimalAuthSchemaAndAdmin() {
        jdbc.execute("DROP SCHEMA IF EXISTS dimension_tech CASCADE");
        jdbc.execute("CREATE SCHEMA dimension_tech");
        jdbc.execute("""
                CREATE TABLE dimension_tech.personas (
                    id UUID PRIMARY KEY,
                    nombres VARCHAR(120),
                    apellidos VARCHAR(120),
                    tipo_documento VARCHAR(16),
                    numero_documento VARCHAR(32),
                    pais_documento CHAR(2),
                    email_principal VARCHAR(254),
                    telefono_principal VARCHAR(32),
                    estado VARCHAR(16),
                    creado_en TIMESTAMPTZ,
                    actualizado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.tipos_equipo (
                    id UUID PRIMARY KEY, codigo VARCHAR(24), nombre VARCHAR(80),
                    requiere_imei BOOLEAN, estado VARCHAR(16)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.marcas (
                    id UUID PRIMARY KEY, nombre VARCHAR(100), estado VARCHAR(16), creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.modelos (
                    id UUID PRIMARY KEY, marca_id UUID, nombre VARCHAR(120),
                    codigo_fabricante VARCHAR(80), variante VARCHAR(80), estado VARCHAR(16), creado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.equipos (
                    id UUID PRIMARY KEY, tipo_equipo_id UUID, marca_id UUID, modelo_id UUID,
                    fabricante_modelo_texto VARCHAR(160), color VARCHAR(48), capacidad VARCHAR(32),
                    numero_serie VARCHAR(100), observaciones_tecnicas TEXT,
                    creado_en TIMESTAMPTZ, actualizado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.clientes (
                    id UUID PRIMARY KEY,
                    persona_id UUID,
                    organizacion_id UUID,
                    codigo_cliente VARCHAR(24),
                    origen_alta VARCHAR(24),
                    categoria VARCHAR(24),
                    limite_credito NUMERIC(18,2),
                    moneda_credito CHAR(3),
                    plazo_credito_dias SMALLINT,
                    requiere_aprobacion_credito BOOLEAN,
                    estado VARCHAR(16),
                    motivo_estado TEXT,
                    creado_en TIMESTAMPTZ,
                    actualizado_en TIMESTAMPTZ,
                    creado_por UUID
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.empleados (
                    id UUID PRIMARY KEY,
                    persona_id UUID NOT NULL,
                    fecha_egreso DATE
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.roles (
                    id UUID PRIMARY KEY,
                    codigo VARCHAR(40) NOT NULL,
                    activo BOOLEAN NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.permisos (
                    id UUID PRIMARY KEY,
                    codigo VARCHAR(100) NOT NULL,
                    modulo VARCHAR(40) NOT NULL,
                    accion VARCHAR(40) NOT NULL,
                    recurso VARCHAR(60) NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.rol_permisos (
                    id UUID PRIMARY KEY,
                    rol_id UUID NOT NULL,
                    permiso_id UUID NOT NULL,
                    alcance VARCHAR(20) NOT NULL,
                    creado_en TIMESTAMPTZ NOT NULL
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.usuario_permisos (
                    id UUID PRIMARY KEY,
                    usuario_id UUID NOT NULL,
                    permiso_id UUID NOT NULL,
                    efecto VARCHAR(8) NOT NULL,
                    sucursal_id UUID,
                    asignado_por UUID NOT NULL,
                    asignado_en TIMESTAMPTZ NOT NULL,
                    vence_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.usuarios (
                    id UUID PRIMARY KEY,
                    persona_id UUID NOT NULL,
                    empleado_id UUID,
                    email_login VARCHAR(254) NOT NULL UNIQUE,
                    hash_credencial TEXT NOT NULL,
                    estado VARCHAR(16) NOT NULL,
                    mfa_obligatorio BOOLEAN NOT NULL,
                    ultimo_acceso_en TIMESTAMPTZ,
                    credencial_actualizada_en TIMESTAMPTZ NOT NULL,
                    creado_en TIMESTAMPTZ NOT NULL,
                    debe_cambiar_credencial BOOLEAN NOT NULL DEFAULT false,
                    credencial_temporal_hasta TIMESTAMPTZ,
                    intentos_fallidos SMALLINT NOT NULL DEFAULT 0,
                    bloqueado_hasta TIMESTAMPTZ,
                    ultimo_intento_fallido_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.usuario_roles (
                    id UUID PRIMARY KEY,
                    usuario_id UUID NOT NULL,
                    rol_id UUID NOT NULL,
                    sucursal_id UUID,
                    asignado_por UUID NOT NULL,
                    asignado_en TIMESTAMPTZ NOT NULL,
                    revocado_en TIMESTAMPTZ
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.sesiones (
                    id UUID PRIMARY KEY,
                    usuario_id UUID NOT NULL,
                    token_hash BYTEA NOT NULL,
                    dispositivo_id UUID,
                    creada_en TIMESTAMPTZ NOT NULL,
                    expira_en TIMESTAMPTZ NOT NULL,
                    revocada_en TIMESTAMPTZ,
                    ip_hash BYTEA,
                    motivo_revocacion VARCHAR(32)
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.intentos_acceso (
                    id UUID PRIMARY KEY,
                    identificador_login_hash BYTEA NOT NULL,
                    usuario_id UUID,
                    resultado VARCHAR(16) NOT NULL,
                    ocurrido_en TIMESTAMPTZ NOT NULL,
                    origen_hash BYTEA
                )
                """);
        jdbc.execute("""
                CREATE TABLE dimension_tech.auditoria_eventos (
                    id UUID PRIMARY KEY,
                    actor_usuario_id UUID,
                    accion VARCHAR(64) NOT NULL,
                    modulo VARCHAR(40) NOT NULL,
                    entidad VARCHAR(80) NOT NULL,
                    entidad_id UUID,
                    resultado VARCHAR(16) NOT NULL,
                    motivo TEXT,
                    datos_antes JSONB,
                    datos_despues JSONB,
                    dispositivo_id UUID,
                    correlacion_id UUID,
                    ocurrido_en TIMESTAMPTZ NOT NULL
                )
                """);

        adminPerson = UUID.randomUUID();
        adminEmployee = UUID.randomUUID();
        adminUser = UUID.randomUUID();
        adminRole = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", adminPerson);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id) VALUES (?, ?)", adminEmployee, adminPerson);
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, activo) VALUES (?, 'ADMIN', true)", adminRole);
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios
                    (id, persona_id, empleado_id, email_login, hash_credencial, estado,
                     mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, 'admin@dimension.test', ?, 'ACTIVO', false, now(), now())
                """, adminUser, adminPerson, adminEmployee, encoder.encode("AdminInicial-2026"));
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, ?, now())
                """, UUID.randomUUID(), adminUser, adminRole, adminUser);
        AuthService.LoginResult login = auth.login("admin@dimension.test", "AdminInicial-2026");
        adminSession = auth.authenticate(login.accessToken());
    }

    @Test
    void provisionsChangesResetsAndDeactivatesEmployeeAccount() {
        UUID person = UUID.randomUUID();
        UUID employee = UUID.randomUUID();
        UUID employeeRole = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id) VALUES (?, ?)", employee, person);
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, activo) VALUES (?, 'TECNICO', true)", employeeRole);

        AuthService.CreatedUser created = auth.createEmployeeUser(adminSession,
                new AuthService.CreateUserCommand(person, employee, "tecnico@dimension.test", employeeRole, null));
        assertNotNull(created.temporaryCredential());
        assertTrue(created.temporaryCredentialExpiresAt().isAfter(java.time.Instant.now()));

        AuthService.LoginResult provisional = auth.login("tecnico@dimension.test", created.temporaryCredential());
        assertTrue(provisional.mustChangeCredential());
        AuthService.SessionUser technicianSession = auth.authenticate(provisional.accessToken());
        assertThrows(ResponseStatusException.class, () -> auth.effectivePermissions(technicianSession, null));
        auth.changeOwnPassword(technicianSession, created.temporaryCredential(), "ClaveTecnicoNueva-2026");
        assertFalse(auth.authenticate(provisional.accessToken()).mustChangeCredential());

        AuthService.ResetCredential reset = auth.resetEmployeeCredential(adminSession, created.userId());
        assertNotNull(reset.temporaryCredential());
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(provisional.accessToken()));
        AuthService.LoginResult afterReset = auth.login("tecnico@dimension.test", reset.temporaryCredential());
        assertTrue(afterReset.mustChangeCredential());

        auth.deactivateEmployeeUser(adminSession, created.userId());
        assertThrows(ResponseStatusException.class, () -> auth.authenticate(afterReset.accessToken()));
        assertThrows(ResponseStatusException.class,
                () -> auth.login("tecnico@dimension.test", reset.temporaryCredential()));
        Integer retainedUser = jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.usuarios WHERE id = ?", Integer.class, created.userId());
        assertEquals(1, retainedUser);
    }

    @Test
    void failedLoginsPersistAndTemporarilyLockAccount() {
        for (int i = 0; i < 5; i++) {
            assertThrows(ResponseStatusException.class,
                    () -> auth.login("admin@dimension.test", "ClaveIncorrecta-2026"));
        }
        Integer attempts = jdbc.queryForObject(
                "SELECT intentos_fallidos FROM dimension_tech.usuarios WHERE id = ?", Integer.class, adminUser);
        assertEquals(5, attempts);
        assertThrows(ResponseStatusException.class,
                () -> auth.login("admin@dimension.test", "AdminInicial-2026"));
    }

    @Test
    void equipmentCatalogAndRegistrationValidateBrandModelRelationship() {
        UUID type = UUID.randomUUID();
        UUID brand = UUID.randomUUID();
        UUID model = UUID.randomUUID();
        UUID permission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.tipos_equipo VALUES (?, 'CELULAR', 'Celular', true, 'ACTIVO')", type);
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Samsung', 'ACTIVO', now())", brand);
        jdbc.update("INSERT INTO dimension_tech.modelos VALUES (?, ?, 'Galaxy A55', 'SM-A556', '5G', 'ACTIVO', now())", model, brand);
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'equipos.ver', 'EQUIPOS', 'VER', 'EQUIPO')",
                permission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, permission);
        UUID createPermission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'equipos.crear', 'EQUIPOS', 'CREAR', 'EQUIPO')",
                createPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, createPermission);

        var catalog = equipment.catalog(adminSession);
        assertEquals(1, catalog.types().size());
        assertEquals(1, catalog.brands().size());
        var created = equipment.create(adminSession,
                new ar.com.dimensiontech.gestion.equipment.EquipmentService.CreateEquipment(
                        type, brand, model, null, "Negro", "256 GB", "SERIE-123", "Equipo de prueba"));
        assertEquals("Samsung", created.brandName());
        assertEquals("Galaxy A55", created.modelName());
        UUID otherBrand = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.marcas VALUES (?, 'Apple', 'ACTIVO', now())", otherBrand);
        assertThrows(ResponseStatusException.class, () -> equipment.create(adminSession,
                new ar.com.dimensiontech.gestion.equipment.EquipmentService.CreateEquipment(
                        type, otherBrand, model, null, null, null, null, null)));
    }

    @Test
    void customerCreationAndSearchRequireRolePermissions() {
        UUID createPermission = UUID.randomUUID();
        UUID viewPermission = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'clientes.crear', 'CLIENTES', 'CREAR', 'CLIENTE')",
                createPermission);
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'clientes.ver', 'CLIENTES', 'VER', 'CLIENTE')",
                viewPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, createPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, viewPermission);

        var created = customers.create(adminSession, new ar.com.dimensiontech.gestion.customers.CustomerService.CreateCustomer(
                "Ana", "Pérez", "DNI", "30111222", "AR", "ana@example.test", "1122334455"));
        assertEquals("ACTIVO", created.status());
        assertTrue(created.code().startsWith("CLI-"));
        assertEquals(1, customers.list(adminSession, "Pérez", 20).size());
        assertEquals(created.id(), customers.get(adminSession, created.id()).id());
        assertThrows(ResponseStatusException.class, () -> customers.create(adminSession,
                new ar.com.dimensiontech.gestion.customers.CustomerService.CreateCustomer(
                        "Ana", "Duplicada", "DNI", "30111222", "AR", null, null)));
    }

    @Test
    void accountsRequiringMfaFailClosedUntilSecondFactorExists() {
        jdbc.update("UPDATE dimension_tech.usuarios SET mfa_obligatorio = true WHERE id = ?", adminUser);
        assertThrows(ResponseStatusException.class,
                () -> auth.login("admin@dimension.test", "AdminInicial-2026"));
        Integer attempts = jdbc.queryForObject(
                "SELECT count(*) FROM dimension_tech.intentos_acceso WHERE resultado = 'MFA_REQUERIDO'",
                Integer.class);
        assertEquals(1, attempts);
    }

    @Test
    void rolePermissionsAndExplicitDenialsAreEvaluatedByBranch() {
        UUID globalPermission = UUID.randomUUID();
        UUID branchPermission = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'ordenes.ver', 'ORDENES', 'VER', 'ORDEN')", globalPermission);
        jdbc.update("INSERT INTO dimension_tech.permisos(id, codigo, modulo, accion, recurso) VALUES (?, 'inventario.ver', 'INVENTARIO', 'VER', 'INVENTARIO')", branchPermission);
        jdbc.update("INSERT INTO dimension_tech.rol_permisos(id, rol_id, permiso_id, alcance, creado_en) VALUES (?, ?, ?, 'GLOBAL', now())",
                UUID.randomUUID(), adminRole, globalPermission);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_permisos
                    (id, usuario_id, permiso_id, efecto, asignado_por, asignado_en)
                VALUES (?, ?, ?, 'DENEGAR', ?, now())
                """, UUID.randomUUID(), adminUser, globalPermission, adminUser);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_permisos
                    (id, usuario_id, permiso_id, efecto, sucursal_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, 'PERMITIR', ?, ?, now())
                """, UUID.randomUUID(), adminUser, branchPermission, branch, adminUser);

        assertFalse(auth.effectivePermissions(adminSession, null).contains("ordenes.ver"));
        assertFalse(auth.effectivePermissions(adminSession, null).contains("inventario.ver"));
        assertTrue(auth.effectivePermissions(adminSession, branch).contains("inventario.ver"));
    }

    @Test
    void nonAdminCannotCreateAccounts() {
        UUID person = UUID.randomUUID();
        UUID employee = UUID.randomUUID();
        UUID role = UUID.randomUUID();
        jdbc.update("INSERT INTO dimension_tech.personas(id) VALUES (?)", person);
        jdbc.update("INSERT INTO dimension_tech.empleados(id, persona_id) VALUES (?, ?)", employee, person);
        jdbc.update("INSERT INTO dimension_tech.roles(id, codigo, activo) VALUES (?, 'OPERADOR', true)", role);
        AuthService.LoginResult userLogin = auth.login("admin@dimension.test", "AdminInicial-2026");
        AuthService.SessionUser nonAdmin = auth.authenticate(userLogin.accessToken());
        jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE usuario_id = ?", adminUser);
        assertThrows(ResponseStatusException.class, () -> auth.createEmployeeUser(nonAdmin,
                new AuthService.CreateUserCommand(person, employee, "otro@dimension.test", role, null)));
    }
}
