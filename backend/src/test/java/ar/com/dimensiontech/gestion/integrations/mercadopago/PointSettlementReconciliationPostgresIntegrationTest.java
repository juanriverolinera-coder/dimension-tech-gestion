package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * PostgreSQL integration coverage for durable settlement-report imports.
 * Uses synthetic administrator data and rolls the complete scenario back.
 */
class PointSettlementReconciliationPostgresIntegrationTest {

    @Test
    void repeatedImportIsIdempotentAndConflictingContentIsRejected() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");

        DriverManagerDataSource dataSource = new DriverManagerDataSource(url,
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        TransactionTemplate transaction =
                new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        AuthService auth = new AuthService(jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        IntegrationProperties properties = new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(true, "sandbox", null, null, null,
                        "mp-account-ci", null));
        PointSettlementReconciliationService service =
                new PointSettlementReconciliationService(jdbc, auth, properties);

        transaction.executeWithoutResult(status -> {
            String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            UUID personId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID roleId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.personas
                        (id, nombres, apellidos, tipo_documento, numero_documento,
                         pais_documento, estado, creado_en, actualizado_en)
                    VALUES (?, 'Admin', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                    """, personId, tag, "MP-CI-" + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuarios
                        (id, persona_id, email_login, hash_credencial, estado,
                         mfa_obligatorio, credencial_actualizada_en, creado_en)
                    VALUES (?, ?, ?, 'SYNTHETIC-CI-NOT-A-CREDENTIAL',
                            'activo', false, now(), now())
                    """, userId, personId, "mp-settlement-" + tag + "@example.invalid");
            jdbc.update("""
                    INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                    VALUES (?, 'ADMIN', 'Administrador sintético CI', 1, true)
                    """, roleId);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles
                        (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
                    VALUES (?, ?, ?, NULL, ?, now())
                    """, UUID.randomUUID(), userId, roleId, userId);

            AuthService.SessionUser actor = new AuthService.SessionUser(
                    UUID.randomUUID(), userId, "mp-settlement-" + tag + "@example.invalid", false);
            String csv = """
                    RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT
                    release;payment;ARS;10000.00;10000.00;0.00
                    """;
            Instant start = Instant.parse("2026-11-01T00:00:00Z");
            Instant end = Instant.parse("2026-11-30T23:59:59Z");
            var command = new PointSettlementReconciliationService.ImportCommand(
                    "report-" + tag, "synthetic-settlement.csv", "ARS", start, end, csv);

            var first = service.importCsv(actor, command);
            var replay = service.importCsv(actor, command);

            assertFalse(first.replayed());
            assertTrue(replay.replayed());
            assertEquals(first.reportId(), replay.reportId());
            assertEquals(1, first.totalLines());
            assertEquals(0, first.matchedLines());
            assertEquals(1, first.observedLines());
            assertEquals("CON_DIFERENCIAS", first.state());

            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_reportes_liquidacion
                     WHERE id = ?
                    """, Integer.class, first.reportId()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id = ?
                    """, Integer.class, first.reportId()));

            var changedContent = new PointSettlementReconciliationService.ImportCommand(
                    command.reportReference(), command.fileName(), command.currency(),
                    start, end, csv.replace("10000.00", "9000.00"));
            assertThrows(ResponseStatusException.class,
                    () -> service.importCsv(actor, changedContent));

            var sameContentDifferentReference = new PointSettlementReconciliationService.ImportCommand(
                    command.reportReference() + "-other", command.fileName(), command.currency(),
                    start, end, csv);
            assertThrows(ResponseStatusException.class,
                    () -> service.importCsv(actor, sameContentDifferentReference));

            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_reportes_liquidacion
                     WHERE cuenta_proveedor_ref = 'mp-account-ci'
                    """, Integer.class));
            status.setRollbackOnly();
        });
    }
}
