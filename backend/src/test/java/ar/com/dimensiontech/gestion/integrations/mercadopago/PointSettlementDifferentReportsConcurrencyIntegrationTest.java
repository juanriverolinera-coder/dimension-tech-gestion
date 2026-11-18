package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.time.Instant;
import java.util.List;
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

/** Different reports for one payment must share the same idempotent treasury expenses. */
class PointSettlementDifferentReportsConcurrencyIntegrationTest {

    @Test
    void simultaneousDifferentReportsForSamePaymentDoNotDuplicateTreasuryExpenses() throws Exception {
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
        String accountReference = "mp-account-cross-report-ci";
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
        String reportA = "cross-report-a-" + tag;
        String reportB = "cross-report-b-" + tag;
        String externalReference = "cross-payment-" + tag;

        transaction.executeWithoutResult(status -> {
            jdbc.update("""
                    INSERT INTO dimension_tech.organizaciones
                        (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                    VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                    """, organizationId, "Organización sintética cross-report " + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.sucursales
                        (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                         estado, creada_en, actualizada_en)
                    VALUES (?, ?, ?, ?, 'principal', 'AR', 'America/Argentina/Buenos_Aires',
                            'activa', now(), now())
                    """, branchId, organizationId, "XREPORT-" + tag, "Sucursal cross-report " + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.personas
                        (id, nombres, apellidos, tipo_documento, numero_documento,
                         pais_documento, estado, creado_en, actualizado_en)
                    VALUES (?, 'Admin', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                    """, personId, tag, "MP-XREPORT-" + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuarios
                        (id, persona_id, email_login, hash_credencial, estado,
                         mfa_obligatorio, credencial_actualizada_en, creado_en)
                    VALUES (?, ?, ?, 'SYNTHETIC-CI-NOT-A-CREDENTIAL',
                            'activo', false, now(), now())
                    """, userId, personId, "mp-xreport-" + tag + "@example.invalid");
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
                    VALUES (?, ?, ?, 'Cuenta MP cross-report sintética', 'billetera',
                            'MERCADO_PAGO', 'ARS', true)
                    """, treasuryAccountId, branchId, "MP-XREPORT-" + tag);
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
                UUID.randomUUID(), userId, "mp-xreport-" + tag + "@example.invalid", false);
        String header = "DATE;SOURCE_ID;ORDER_MP;EXTERNAL_REFERENCE;RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;MP_FEE_AMOUNT;FINANCING_FEE_AMOUNT;SHIPPING_FEE_AMOUNT;TAXES_AMOUNT;TAX_AMOUNT_TELCO;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT;TAX_DETAIL";
        String rowA = "2026-11-17T14:30:00Z;source-a-" + tag + ";;" + externalReference
                + ";release;payment;ARS;5000.00;-250.00;-25.00;-25.00;-50.00;0.00;4650.00;0.00;retenciones-a";
        String rowB = "2026-11-17T14:30:00Z;source-b-" + tag + ";;" + externalReference
                + ";release;payment;ARS;5000.00;-250.00;-25.00;-25.00;-50.00;0.00;4650.00;0.00;retenciones-b";
        Instant periodStart = Instant.parse("2026-11-01T00:00:00Z");
        Instant periodEnd = Instant.parse("2026-11-30T23:59:59Z");
        var commandA = new PointSettlementReconciliationService.ImportCommand(
                reportA, "settlement-a.csv", "ARS", periodStart, periodEnd,
                header + System.lineSeparator() + rowA + System.lineSeparator());
        var commandB = new PointSettlementReconciliationService.ImportCommand(
                reportB, "settlement-b.csv", "ARS", periodStart, periodEnd,
                header + System.lineSeparator() + rowB + System.lineSeparator());

        CyclicBarrier barrier = new CyclicBarrier(2);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var futureA = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return transaction.execute(status -> service.importCsv(actor, commandA));
            });
            var futureB = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return transaction.execute(status -> service.importCsv(actor, commandB));
            });
            var resultA = futureA.get(30, TimeUnit.SECONDS);
            var resultB = futureB.get(30, TimeUnit.SECONDS);

            assertNotEquals(resultA.reportId(), resultB.reportId(),
                    "Different report references must persist two independent reports");
            assertFalse(resultA.replayed());
            assertFalse(resultB.replayed());
            assertEquals("CONCILIADA", resultA.state());
            assertEquals("CONCILIADA", resultB.state());
            assertEquals(2, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_reportes_liquidacion
                     WHERE cuenta_proveedor_ref = ? AND referencia_reporte IN (?, ?)
                    """, Integer.class, accountReference, reportA, reportB));
            assertEquals(2, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id IN (?, ?)
                    """, Integer.class, resultA.reportId(), resultB.reportId()));

            List<UUID> linkedFeeIds = jdbc.query("""
                    SELECT movimiento_comision_id FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id IN (?, ?) ORDER BY reporte_id
                    """, (rs, n) -> rs.getObject(1, UUID.class), resultA.reportId(), resultB.reportId());
            List<UUID> linkedTaxIds = jdbc.query("""
                    SELECT movimiento_impuesto_id FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id IN (?, ?) ORDER BY reporte_id
                    """, (rs, n) -> rs.getObject(1, UUID.class), resultA.reportId(), resultB.reportId());
            List<UUID> linkedShippingIds = jdbc.query("""
                    SELECT movimiento_envio_id FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id IN (?, ?) ORDER BY reporte_id
                    """, (rs, n) -> rs.getObject(1, UUID.class), resultA.reportId(), resultB.reportId());
            assertEquals(2, linkedFeeIds.size());
            assertEquals(linkedFeeIds.get(0), linkedFeeIds.get(1),
                    "Both reports must reference the same commission expense");
            assertEquals(linkedTaxIds.get(0), linkedTaxIds.get(1),
                    "Both reports must reference the same tax expense");
            assertEquals(linkedShippingIds.get(0), linkedShippingIds.get(1),
                    "Both reports must reference the same shipping expense");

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
                              WHERE cuenta_proveedor_ref = ? AND referencia_reporte IN (?, ?)
                         )
                        """, accountReference, reportA, reportB);
                jdbc.update("""
                        DELETE FROM dimension_tech.mercadopago_reportes_liquidacion
                         WHERE cuenta_proveedor_ref = ? AND referencia_reporte IN (?, ?)
                        """, accountReference, reportA, reportB);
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
