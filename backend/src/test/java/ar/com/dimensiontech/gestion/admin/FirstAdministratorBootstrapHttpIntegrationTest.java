package ar.com.dimensiontech.gestion.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ar.com.dimensiontech.gestion.auth.AuthController;
import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Exercises the real HTTP routes for first installation, login and administrator context
 * against the fully migrated PostgreSQL schema used by backend CI.
 */
class FirstAdministratorBootstrapHttpIntegrationTest {

    @Test
    void firstInstallationCanBeCompletedAndAdministratorCanLogInOverHttp() throws Exception {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");

        DriverManagerDataSource source = new DriverManagerDataSource(url,
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        JdbcTemplate jdbc = new JdbcTemplate(source);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        CredentialEncoder credentials = new CredentialEncoder();
        String token = "ci-http-bootstrap-token-with-more-than-32-characters";
        FirstAdministratorBootstrapController bootstrap =
                new FirstAdministratorBootstrapController(jdbc, credentials, token);
        AuthService auth = new AuthService(jdbc, credentials, new SessionTokenGenerator());
        MockMvc http = MockMvcBuilders.standaloneSetup(bootstrap, new AuthController(auth)).build();
        ObjectMapper json = new ObjectMapper();

        tx.executeWithoutResult(transaction -> {
            try {
                String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
                String email = "http-admin-" + suffix + "@example.invalid";
                String password = "ClaveSegura2026";
                FirstAdministratorBootstrapController.BootstrapRequest request =
                        new FirstAdministratorBootstrapController.BootstrapRequest(
                                "Admin", "HTTP", email, password,
                                "Razón social de prueba " + suffix, "Dimensión Tech",
                                "HTTP-" + suffix.toUpperCase(), "Dimensión Tech - Caseros",
                                null, "Caseros", "Buenos Aires");

                MvcResult setup = http.perform(post("/api/v1/bootstrap/first-administrator")
                                .header("X-Installation-Bootstrap-Token", token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(request)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.email").value(email))
                        .andReturn();

                JsonNode setupBody = json.readTree(setup.getResponse().getContentAsByteArray());
                String administratorId = setupBody.get("administratorId").asText();
                assertNotNull(administratorId);
                assertEquals(1, jdbc.queryForObject("""
                        SELECT count(*) FROM dimension_tech.installation_bootstrap
                         WHERE administrator_user_id = ?::uuid
                        """, Integer.class, administratorId));

                jdbc.update("""
                        INSERT INTO dimension_tech.permisos (codigo, modulo, accion, recurso, descripcion)
                        VALUES ('configuracion.prueba_integracion', 'configuracion', 'editar', 'prueba', 'Prueba de permiso')
                        """);

                MvcResult login = http.perform(post("/api/v1/auth/login")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(new AuthController.LoginRequest(
                                        email, password, null, null, null, null))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.accessToken").isNotEmpty())
                        .andExpect(jsonPath("$.mustChangeCredential").value(false))
                        .andExpect(jsonPath("$.workContext.isAdministrator").value(true))
                        .andExpect(jsonPath("$.permissions", org.hamcrest.Matchers.hasItems("configuracion.administrar", "configuracion.prueba_integracion")))
                        .andReturn();

                String accessToken = json.readTree(login.getResponse().getContentAsByteArray())
                        .get("accessToken").asText();
                assertNotNull(accessToken);
                http.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + accessToken))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.permissions", org.hamcrest.Matchers.hasItems("configuracion.administrar", "configuracion.prueba_integracion")));
                http.perform(get("/api/v1/auth/me/context")
                                .header("Authorization", "Bearer " + accessToken))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.isAdministrator").value(true))
                        .andExpect(jsonPath("$.roleCode").value("ADMINISTRACION"));

                http.perform(post("/api/v1/bootstrap/first-administrator")
                                .header("X-Installation-Bootstrap-Token", token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json.writeValueAsBytes(request)))
                        .andExpect(status().isConflict());

                assertTrue(jdbc.queryForObject("""
                        SELECT count(*) = 1 FROM dimension_tech.usuarios
                         WHERE id = ?::uuid AND lower(email_login) = lower(?)
                        """, Boolean.class, administratorId, email));
                transaction.setRollbackOnly();
            } catch (Exception exception) {
                throw new IllegalStateException("Falló el recorrido HTTP de instalación y primer ingreso", exception);
            }
        });
    }
}
