package ar.com.dimensiontech.gestion.configuration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.admin.AdministrationController;
import ar.com.dimensiontech.gestion.admin.EmployeeRegistration;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class AndroidReleaseIntegrationTest {
    private static final String APP = "/api/v1/app";
    private static final String COMMERCE = "/api/v1/configuration/commerce";
    private static final String CERT = "a".repeat(64);
    private static final byte[] APK = {11, 12, 13};
    @TempDir Path directory;

    @Test
    void publishesAndStreamsOnlyForAuthorizedTerminalOrSession() throws Exception {
        var jdbc = jdbc();
        var tx = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        var auth = mock(AuthService.class);
        var verifier = mock(ApkVerifier.class);
        var actor = seedAdmin(jdbc, auth);
        var employee = new AuthService.SessionUser(UUID.randomUUID(), UUID.randomUUID(), "operativo@example.invalid", false);
        when(auth.authenticate("operativo")).thenReturn(employee);
        when(auth.authenticate(null)).thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Iniciá sesión."));
        doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "No tenés permiso para esta operación"))
                .when(auth).requirePermission(employee, ConfigurationAccess.MANAGE, null);
        when(auth.isTerminalRecognized("terminal-activa", "ANDROID")).thenReturn(true);
        when(verifier.verify(any(Path.class), eq(3), eq("0.3.0"))).thenReturn(CERT);
        when(verifier.verify(any(Path.class), eq(4), eq("0.4.0"))).thenReturn("b".repeat(64));

        MockMvc http = MockMvcBuilders.standaloneSetup(new AndroidReleaseController(
                new AndroidReleaseService(jdbc, tx, verifier, directory.toString(), CERT),
                new ConfigurationAccess(auth), auth)).build();

        try {
            http.perform(get(APP + "/version")).andExpect(status().isNoContent());
            http.perform(get(APP + "/download")).andExpect(status().isUnauthorized());
            http.perform(upload(3, "operativo")).andExpect(status().isForbidden());
            http.perform(upload(3, "admin")).andExpect(status().isCreated()).andExpect(jsonPath("$.mandatory").value(true));
            http.perform(get(APP + "/version")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.versionCode").value(3)).andExpect(jsonPath("$.notes").value("Versión de prueba"));
            http.perform(get(APP + "/download").header("X-Terminal-Token", "terminal-revocada"))
                    .andExpect(status().isForbidden());
            http.perform(get(APP + "/download").header("X-Terminal-Token", "terminal-activa").param("versionCode", "3"))
                    .andExpect(status().isOk()).andExpect(content().bytes(APK));
            http.perform(get(APP + "/download").header("Authorization", "Bearer operativo"))
                    .andExpect(status().isOk()).andExpect(content().bytes(APK));
            http.perform(get(APP + "/download").header("Authorization", "Bearer operativo").param("versionCode", "2"))
                    .andExpect(status().isConflict());
            http.perform(upload(3, "admin")).andExpect(status().isConflict());
            http.perform(upload(4, "admin")).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.message").value("El APK usa un certificado distinto al de distribución."));
            try (var files = Files.list(directory)) {
                assertEquals(1, files.count());
            }
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.auditoria_eventos WHERE accion = 'APK_PUBLICADO' AND actor_usuario_id = ?
                    """, Integer.class, actor.userId()));
        } finally {
            jdbc.update("DELETE FROM dimension_tech.android_releases WHERE created_by = ?", actor.userId());
        }
    }

    @Test
    void protectsSharedCompanyDataAndStoresBranchContact() {
        var jdbc = jdbc();
        var tx = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            var auth = mock(AuthService.class);
            var actor = seedAdmin(jdbc, auth);
            var employee = new AuthService.SessionUser(UUID.randomUUID(), UUID.randomUUID(), "operativo@example.invalid", false);
            when(auth.authenticate("operativo")).thenReturn(employee);
            doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Acceso denegado"))
                    .when(auth).requirePermission(employee, ConfigurationAccess.MANAGE, null);
            var controller = new CommerceController(new ConfigurationAccess(auth), jdbc);
            var adminController = new AdministrationController(jdbc, auth, mock(SessionTokenGenerator.class),
                    mock(EmployeeRegistration.class));
            var http = MockMvcBuilders.standaloneSetup(controller, adminController).build();
            UUID organization = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.organizaciones (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                    VALUES (?, 'C2', 'empresa', 'AR', 'activa', now(), now())
                    """, organization);
            assertDoesNotThrow(() -> {
                http.perform(get(COMMERCE).header("Authorization", "Bearer operativo"))
                        .andExpect(status().isForbidden());
                http.perform(put(COMMERCE).header("Authorization", "Bearer admin").contentType("application/json")
                                .content("""
                                        {"legalName":"Empresa","cuit":"00","commercialName":"Nombre de prueba"}
                                        """))
                        .andExpect(status().isBadRequest());
                http.perform(put(COMMERCE).header("Authorization", "Bearer admin").contentType("application/json")
                                .content("""
                                        {"legalName":"Empresa SA","cuit":"30-71234567-1","commercialName":"Comercio de prueba"}
                                        """))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.company.cuit").value("30712345671"));
                var created = http.perform(post("/api/v1/admin/branches").header("Authorization", "Bearer admin")
                                .contentType("application/json").content("""
                                        {"organizationId":"%s","code":"C2-NUEVA","name":"Sucursal de prueba",
                                         "address":"Calle 123","phone":"1112345600","hours":"Lunes a viernes"}
                                        """.formatted(organization)))
                        .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SUSPENDIDO"))
                        .andReturn().getResponse().getContentAsString();
                String branch = com.jayway.jsonpath.JsonPath.read(created, "$.id");
                assertEquals(1, jdbc.queryForObject("""
                        SELECT count(*) FROM dimension_tech.depositos
                         WHERE sucursal_id = ? AND activo AND tipo = 'PRINCIPAL'
                        """, Integer.class, UUID.fromString(branch)));
                String branchPath = "$.branches[?(@.id == '" + branch + "')]";
                http.perform(get(COMMERCE).header("Authorization", "Bearer admin"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.company.commercialName").value("Comercio de prueba"))
                        .andExpect(jsonPath(branchPath + ".hours").value(org.hamcrest.Matchers.contains("Lunes a viernes")));
                http.perform(put(COMMERCE + "/branches/" + branch).header("Authorization", "Bearer admin")
                                .contentType("application/json").content("""
                                        {"name":"Sede nueva","address":"Av. San Martín 450","phone":"1155550134",
                                         "hours":"Sábados de 9 a 13","city":"Caseros","province":"Buenos Aires"}
                                        """))
                        .andExpect(status().isOk()).andExpect(jsonPath(branchPath + ".name").value(org.hamcrest.Matchers.contains("Sede nueva")));
                http.perform(get(COMMERCE).header("Authorization", "Bearer admin"))
                        .andExpect(status().isOk()).andExpect(jsonPath(branchPath + ".hours").value(org.hamcrest.Matchers.contains("Sábados de 9 a 13")))
                        .andExpect(jsonPath(branchPath + ".phone").value(org.hamcrest.Matchers.contains("1155550134")));
            });
            assertEquals(2, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.auditoria_eventos
                    WHERE actor_usuario_id = ? AND accion IN ('COMERCIO_EDITADO', 'CONTACTO_SUCURSAL_EDITADO')
                    """, Integer.class, actor.userId()));
        });
    }

    private MockMultipartHttpServletRequestBuilder upload(int code, String token) {
        var builder = multipart(APP + "/releases").file(new MockMultipartFile("apk", "app.apk", "application/vnd.android.package-archive", APK));
        builder.header("Authorization", "Bearer " + token).param("versionCode", Integer.toString(code))
                .param("versionName", "0." + code + ".0").param("notes", "Versión de prueba").param("mandatory", "true");
        return builder;
    }

    private JdbcTemplate jdbc() {
        return new JdbcTemplate(new DriverManagerDataSource(System.getenv("SCHEMA_TEST_DB_URL"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres")));
    }

    private AuthService.SessionUser seedAdmin(JdbcTemplate jdbc, AuthService auth) {
        UUID person = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        String tag = user.toString().substring(0, 8);
        String email = "release-" + tag + "@example.invalid";
        jdbc.update("""
                INSERT INTO dimension_tech.personas (id, nombres, apellidos, tipo_documento, numero_documento, pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Admin', 'C2', 'OTRO', ?, 'AR', 'ACTIVO', now(), now())
                """, person, tag);
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios (id, persona_id, email_login, hash_credencial, estado, mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, 'PRUEBA', 'activo', false, now(), now())
                """, user, person, email);
        var actor = new AuthService.SessionUser(UUID.randomUUID(), user, email, false);
        when(auth.authenticate("admin")).thenReturn(actor);
        return actor;
    }
}
