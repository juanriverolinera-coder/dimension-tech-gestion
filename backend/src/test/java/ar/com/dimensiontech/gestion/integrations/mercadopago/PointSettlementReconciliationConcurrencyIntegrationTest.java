package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

/** Verifies concurrent identical imports serialize to one durable report. */
class PointSettlementReconciliationConcurrencyIntegrationTest {

    @Test
    void simultaneousImportsOfSameReportCreateOneReportAndOneDetail() throws Exception {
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
                        "mp-account-concurrency-ci", null));
        PointSettlementReconciliationService service =
                new PointSettlementReconciliationService(jdbc, auth, properties);

        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID personId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        transaction.executeWithoutResult(status -> {
            jdbc.update("""
                    INSERT INTO dimension_tech.personas
                        (id, nombres, apellidos, tipo_documento, numero_documento,
                         pais_documento, estado, creado_en, actualizado_en)
                    VALUES (?, 'Admin', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                    """, personId, tag, "MP-RACE-" + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuarios
                        (id, persona_id, email_login, hash_credencial, estado,
                         mfa_obligatorio, credencial_actualizada_en, creado_en)
                    VALUES (?, ?, ?, 'SYNTHETIC-CI-NOT-A-CREDENTIAL',
                            'activo', false, now(), now())
                    """, userId, personId, "mp-race-" + tag + "@example.invalid");
            jdbc.update("""
                    INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                    VALUES (?, 'ADMIN', 'Administrador sintético CI', 1, true)
                    """, roleId);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles
                        (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
                    VALUES (?, ?, ?, NULL, ?, now())
                    """, UUID.randomUUID(), userId, roleId, userId);
        });

        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), userId, "mp-race-" + tag + "@example.invalid", false);
        String csv = """
                RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT
                release;payment;ARS;5000.00;5000.00;0.00
                """;
        var command = new PointSettlementReconciliationService.ImportCommand(
                "race-report-" + tag, "race.csv", "ARS",
                Instant.parse("2026-11-01T00:00:00Z"),
                Instant.parse("2026-11-30T23:59:59Z"), csv);
        CyclicBarrier barrier = new CyclicBarrier(2);
        var executor = Executors.newFixedThreadPool(2);
        UUID reportId = null;
        try {
            var task = (java.util.concurrent.Callable<PointSettlementReconciliationService.ImportResult>) () -> {
                barrier.await(10, TimeUnit.SECONDS);
                return transaction.execute(status -> service.importCsv(actor, command));
            };
            var firstFuture = executor.submit(task);
            var secondFuture = executor.submit(task);
            var first = firstFuture.get(30, TimeUnit.SECONDS);
            var second = secondFuture.get(30, TimeUnit.SECONDS);

            assertEquals(first.reportId(), second.reportId());
            assertNotEquals(first.replayed(), second.replayed(),
                    "Exactly one concurrent request must create the report");
            reportId = first.reportId();
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_reportes_liquidacion
                     WHERE id = ?
                    """, Integer.class, reportId));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id = ?
                    """, Integer.class, reportId));
        } finally {
            executor.shutdownNow();
            UUID cleanupReportId = reportId;
            transaction.executeWithoutResult(status -> {
                if (cleanupReportId != null) {
                    jdbc.update("DELETE FROM dimension_tech.mercadopago_liquidacion_detalles WHERE reporte_id = ?",
                            cleanupReportId);
                    jdbc.update("DELETE FROM dimension_tech.mercadopago_reportes_liquidacion WHERE id = ?",
                            cleanupReportId);
                }
                jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE usuario_id = ?", userId);
                jdbc.update("DELETE FROM dimension_tech.roles WHERE id = ?", roleId);
                jdbc.update("DELETE FROM dimension_tech.usuarios WHERE id = ?", userId);
                jdbc.update("DELETE FROM dimension_tech.personas WHERE id = ?", personId);
            });
        }
    }
}
