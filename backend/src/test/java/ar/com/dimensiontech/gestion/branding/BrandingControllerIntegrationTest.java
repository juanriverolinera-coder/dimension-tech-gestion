package ar.com.dimensiontech.gestion.branding;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.configuration.ConfigurationAccess;
import ar.com.dimensiontech.gestion.admin.InternalAssetsController;
import java.nio.file.Path;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class BrandingControllerIntegrationTest {
    private static final String PATH = "/api/config/branding";
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+/l0sAAAAASUVORK5CYII=");
    @TempDir Path directory;

    @Test
    void storesBothVariantsAndProtectsWrites() {
        var dataSource = new DriverManagerDataSource(System.getenv("SCHEMA_TEST_DB_URL"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        var jdbc = new JdbcTemplate(dataSource);
        var auth = mock(AuthService.class);
        var http = MockMvcBuilders.standaloneSetup(new BrandingController(new BrandingService(jdbc, directory.toString()), new ConfigurationAccess(auth)),
                new InternalAssetsController(auth, jdbc)).build();

        new TransactionTemplate(new DataSourceTransactionManager(dataSource)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            UUID userId = UUID.randomUUID();
            var admin = new AuthService.SessionUser(UUID.randomUUID(), userId, "admin@example.invalid", false);
            var employee = new AuthService.SessionUser(UUID.randomUUID(), UUID.randomUUID(), "employee@example.invalid", false);
            when(auth.authenticate("admin")).thenReturn(admin);
            when(auth.authenticate("employee")).thenReturn(employee);
            doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Se requiere Administración")).when(auth).requireAdministrator(employee);
            doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Se requiere Administración"))
                    .when(auth).requirePermission(employee, ConfigurationAccess.MANAGE, null);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuarios
                        (id, persona_id, email_login, hash_credencial, estado, mfa_obligatorio, credencial_actualizada_en, creado_en)
                    VALUES (?, ?, ?, 'SINTETICO', 'activo', false, now(), now())
                    """, userId, addPerson(jdbc), "brand-" + userId + "@example.invalid");
            try {
                http.perform(get(PATH)).andExpect(status().isOk()).andExpect(jsonPath("$.commercialName").value("DIMENSIÓN TECH"));
                String details = """
                        {"commercialName":"Marca de prueba","slogan":"Eslogan de prueba","receiptFooter":"Pie comercial"}
                        """;
                http.perform(put(PATH).contentType("application/json").content(details).header("Authorization", "Bearer employee"))
                        .andExpect(status().isForbidden());
                http.perform(put(PATH).contentType("application/json").content(details).header("Authorization", "Bearer admin"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.receiptFooter").value("Pie comercial"));
                http.perform(multipart(HttpMethod.PUT, PATH + "/logos/dark")
                        .file(new MockMultipartFile("archivo", "logo.png", "image/png", PNG))
                        .header("Authorization", "Bearer employee")).andExpect(status().isForbidden());
                http.perform(multipart(HttpMethod.PUT, PATH + "/logos/dark")
                        .file(new MockMultipartFile("archivo", "logo.png", "image/png", PNG))
                        .header("Authorization", "Bearer admin"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.darkLogoUrl", startsWith(PATH + "/logos/dark?v=")));
                byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 1 1\"/>".getBytes(java.nio.charset.StandardCharsets.UTF_8);
                http.perform(multipart(HttpMethod.PUT, PATH + "/logos/light")
                        .file(new MockMultipartFile("archivo", "logo.svg", "image/svg+xml", svg))
                        .header("Authorization", "Bearer admin")).andExpect(status().isOk());
                http.perform(get(PATH + "/logos/light")).andExpect(status().isOk())
                        .andExpect(content().contentType("image/svg+xml")).andExpect(content().bytes(svg))
                        .andExpect(header().exists("Content-Security-Policy"));
                http.perform(get(PATH + "/logos/dark")).andExpect(status().isOk())
                        .andExpect(content().contentType("image/png")).andExpect(content().bytes(PNG));
                http.perform(get(PATH)).andExpect(jsonPath("$.commercialName").value("Marca de prueba"))
                        .andExpect(jsonPath("$.lightLogoUrl", startsWith(PATH + "/logos/light?v=")));
                UUID branch = addBranch(jdbc);
                String assets = "/api/v1/admin/internal-assets";
                String asset = """
                        {"branchId":"%s","code":"silla-01","name":"Silla","category":"MOBILIARIO"}
                        """.formatted(branch);
                http.perform(post(assets).header("Authorization", "Bearer employee").contentType("application/json").content(asset))
                        .andExpect(status().isForbidden());
                http.perform(post(assets).header("Authorization", "Bearer admin").contentType("application/json").content(asset))
                        .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value("SILLA-01"));
                http.perform(get(assets).param("branchId", branch.toString()).header("Authorization", "Bearer admin"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$[0].name").value("Silla"));
            } catch (Exception error) { throw new IllegalStateException(error); }
        });
    }

    private static UUID addBranch(JdbcTemplate jdbc) {
        UUID organization = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, 'Marca CI', 'empresa', 'AR', 'activa', now(), now())
                """, organization);
        UUID branch = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales
                    (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria, estado, creada_en, actualizada_en)
                VALUES (?, ?, ?, 'Marca CI', 'principal', 'AR', 'America/Argentina/Buenos_Aires', 'activa', now(), now())
                """, branch, organization, branch.toString().substring(0, 12));
        return branch;
    }

    private static UUID addPerson(JdbcTemplate jdbc) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.personas (id, nombres, apellidos, tipo_documento, numero_documento,
                    pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Marca', 'CI', 'OTRO', ?, 'AR', 'activo', now(), now())
                """, id, id.toString().substring(0, 12));
        return id;
    }
}
