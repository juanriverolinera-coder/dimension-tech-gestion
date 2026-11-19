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

/** Verifies concurrent imports serialize and post one set of settlement expenses. */
class PointSettlementReconciliationConcurrencyIntegrationTest {

    @Test
    void simultaneousImportsOfSameSettlementCreateOneReportAndOneSetOfExpenses() throws Exception {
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
        String accountReference = "mp-account-concurrency-ci";
        IntegrationProperties properties = new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(true, "sandbox", null, null, null,
                        accountReference, null));
        PointSettlementReconciliationService service =
                new PointSettlementReconciliationService(jdbc, auth, properties);

        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID organizationId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        UUID personId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        UUID treasuryAccountId = UUID.randomUUID();
        UUID operationId = UUID.randomUUID();
        String reportReference = "race-report-" + tag;
        String externalReference = "race-payment-" + tag;

        transaction.executeWithoutResult(status -> {
            jdbc.update("""
                    INSERT INTO dimension_tech.organizaciones
                        (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                    VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                    """, organizationId, "Organización sintética concurrente " + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.sucursales
                        (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                         estado, creada_en, actualizada_en)
                    VALUES (?, ?, ?, ?, 'principal', 'AR', 'America/Argentina/Buenos_Aires',
                            'activa', now(), now())
                    """, branchId, organizationId, "RACE-" + tag, "Sucursal concurrente " + tag);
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
            jdbc.update("""
                    INSERT INTO dimension_tech.tesoreria_cuentas
                        (id, sucursal_id, codigo, nombre, tipo, proveedor, moneda, activa)
                    VALUES (?, ?, ?, 'Cuenta MP concurrente sintética', 'billetera',
                            'MERCADO_PAGO', 'ARS', true)
                    """, treasuryAccountId, branchId, "MP-RACE-" + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.operaciones_pago
                        (id, tipo_operacion, estado, cuenta_tesoreria_id, proveedor,
                         ambiente, cuenta_proveedor_ref, referencia_interna, importe,
                         moneda, iniciado_en, creado_por, creado_en, actualizado_en)
                    VALUES (?, 'COBRO', 'CONFIRMADA', ?, 'MERCADO_PAGO',
                            'prueba', ?, ?, 5000.00, 'ARS', now(), ?, now(), now())
                    """, operationId, treasuryAccountId, accountReference, externalReference, userId);
        });

        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), userId, "mp-race-" + tag + "@example.invalid", false);
        String csv = "DATE;SOURCE_ID;ORDER_MP;EXTERNAL_REFERENCE;RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;MP_FEE_AMOUNT;FINANCING_FEE_AMOUNT;SHIPPING_FEE_AMOUNT;TAXES_AMOUNT;TAX_AMOUNT_TELCO;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT;TAX_DETAIL"
                + System.lineSeparator()
                + "2026-11-17T14:30:00Z;pay-race-" + tag + ";;" + externalReference
                + ";release;payment;ARS;5000.00;-250.00;-25.00;-25.00;-50.00;0.00;4650.00;0.00;retenciones"
                + System.lineSeparator();
        var command = new PointSettlementReconciliationService.ImportCommand(
                reportReference, "race-settlement.csv", "ARS",
                Instant.parse("2026-11-01T00:00:00Z"),
                Instant.parse("2026-11-30T23:59:59Z"), csv);
        CyclicBarrier barrier = new CyclicBarrier(2);
        var executor = Executors.newFixedThreadPool(2);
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
            assertEquals("CONCILIADA", first.state());
            assertEquals("CONCILIADA", second.state());
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_reportes_liquidacion
                     WHERE cuenta_proveedor_ref = ? AND referencia_reporte = ?
                    """, Integer.class, accountReference, reportReference));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id = ?
                    """, Integer.class, first.reportId()));

            assertEquals(3, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ?
                    """, Integer.class, operationId));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ? AND tipo_movimiento = 'comision_proveedor'
                       AND importe = 275.00 AND sentido = 'egreso'
                    """, Integer.class, operationId));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ? AND tipo_movimiento = 'retencion_impuesto'
                       AND importe = 50.00 AND sentido = 'egreso'
                    """, Integer.class, operationId));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ? AND tipo_movimiento = 'costo_envio'
                       AND importe = 25.00 AND sentido = 'egreso'
                    """, Integer.class, operationId));
        } finally {
            executor.shutdownNow();
            transaction.executeWithoutResult(status -> {
                jdbc.update("""
                        DELETE FROM dimension_tech.mercadopago_liquidacion_detalles
                         WHERE reporte_id IN (
                             SELECT id FROM dimension_tech.mercadopago_reportes_liquidacion
                              WHERE cuenta_proveedor_ref = ? AND referencia_reporte = ?
                         )
                        """, accountReference, reportReference);
                jdbc.update("""
                        DELETE FROM dimension_tech.mercadopago_reportes_liquidacion
                         WHERE cuenta_proveedor_ref = ? AND referencia_reporte = ?
                        """, accountReference, reportReference);
                jdbc.update("DELETE FROM dimension_tech.tesoreria_movimientos WHERE operacion_pago_id = ?",
                        operationId);
                jdbc.update("DELETE FROM dimension_tech.operaciones_pago WHERE id = ?", operationId);
                jdbc.update("DELETE FROM dimension_tech.tesoreria_cuentas WHERE id = ?", treasuryAccountId);
                jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE usuario_id = ?", userId);
                jdbc.update("DELETE FROM dimension_tech.roles WHERE id = ?", roleId);
                jdbc.update("DELETE FROM dimension_tech.usuarios WHERE id = ?", userId);
                jdbc.update("DELETE FROM dimension_tech.personas WHERE id = ?", personId);
                jdbc.update("DELETE FROM dimension_tech.sucursales WHERE id = ?", branchId);
                jdbc.update("DELETE FROM dimension_tech.organizaciones WHERE id = ?", organizationId);
            });
        }
    }
}
