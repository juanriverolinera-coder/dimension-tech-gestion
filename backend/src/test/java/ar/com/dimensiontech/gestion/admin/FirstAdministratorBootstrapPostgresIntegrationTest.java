package ar.com.dimensiontech.gestion.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** Exercises first-admin creation and its permanent one-time guard on the full migrated PostgreSQL schema. */
class FirstAdministratorBootstrapPostgresIntegrationTest {

    @Test
    void createsInitialOrganizationBranchAndAdministratorOnlyOnce() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        DriverManagerDataSource source = new DriverManagerDataSource(url,
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        JdbcTemplate jdbc = new JdbcTemplate(source);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        String token = "ci-bootstrap-token-with-more-than-32-characters";
        FirstAdministratorBootstrapController controller =
                new FirstAdministratorBootstrapController(jdbc, new CredentialEncoder(), token);

        tx.executeWithoutResult(status -> {
            String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
            String email = "first-admin-" + tag.toLowerCase() + "@example.invalid";
            FirstAdministratorBootstrapController.BootstrapRequest request =
                    new FirstAdministratorBootstrapController.BootstrapRequest(
                            "Admin", "Inicial", email, "ClaveSegura2026",
                            "Razón social sintética " + tag, "Dimensión Tech",
                            "BOOT-" + tag, "Dimensión Tech - Caseros", null,
                            "Caseros", "Buenos Aires");

            FirstAdministratorBootstrapController.BootstrapResult created =
                    controller.createFirstAdministrator(token, request);

            assertEquals(email, created.email());
            assertNotNull(created.administratorId());
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.usuarios
                     WHERE id = ? AND lower(email_login) = lower(?) AND empleado_id IS NULL
                    """, Integer.class, created.administratorId(), email));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.usuario_roles ur
                    JOIN dimension_tech.roles r ON r.id = ur.rol_id
                     WHERE ur.usuario_id = ? AND r.codigo = 'ADMIN_PRINCIPAL'
                       AND ur.revocado_en IS NULL AND ur.es_puesto = false
                    """, Integer.class, created.administratorId()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.sucursales
                     WHERE id = ? AND organizacion_id = ? AND estado = 'ACTIVO'
                    """, Integer.class, created.branchId(), created.organizationId()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.installation_bootstrap
                     WHERE id = 1 AND administrator_user_id = ? AND organization_id = ?
                    """, Integer.class, created.administratorId(), created.organizationId()));
            assertEquals(5, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.puesto_roles pr
                    JOIN dimension_tech.puestos p ON p.id = pr.puesto_id
                     WHERE pr.activo = true AND pr.asignado_por = ?
                    """, Integer.class, created.administratorId()));

            FirstAdministratorBootstrapController.BootstrapRequest repeated =
                    new FirstAdministratorBootstrapController.BootstrapRequest(
                            "Otro", "Administrador", "second-" + tag.toLowerCase() + "@example.invalid",
                            "OtraClaveSegura2026", "Otra razón social", "Otra empresa",
                            "OTRA-" + tag, "Otra sucursal", null, "Caseros", "Buenos Aires");
            ResponseStatusException error = assertThrows(ResponseStatusException.class,
                    () -> controller.createFirstAdministrator(token, repeated));
            assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
            assertEquals(1, jdbc.queryForObject(
                    "SELECT count(*) FROM dimension_tech.installation_bootstrap", Integer.class));
            status.setRollbackOnly();
        });
    }
}
