package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

/** Verifies matched fees, taxes and shipping are posted once to the treasury ledger. */
class PointSettlementExpensePostgresIntegrationTest {

    @Test
    void matchedSettlementPostsFeesTaxesAndShippingOnceAndFlagsDuplicatePaymentLine() {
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
                        "mp-expense-ci", null));
        PointSettlementReconciliationService service =
                new PointSettlementReconciliationService(jdbc, auth, properties);

        transaction.executeWithoutResult(status -> {
            String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            UUID organizationId = UUID.randomUUID();
            UUID branchId = UUID.randomUUID();
            UUID personId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();
            UUID roleId = UUID.randomUUID();
            UUID treasuryAccountId = UUID.randomUUID();
            UUID operationId = UUID.randomUUID();

            jdbc.update("""
                    INSERT INTO dimension_tech.organizaciones
                        (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                    VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                    """, organizationId, "Organización sintética MP " + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.sucursales
                        (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                         estado, creada_en, actualizada_en)
                    VALUES (?, ?, ?, ?, 'principal', 'AR', 'America/Argentina/Buenos_Aires',
                            'activa', now(), now())
                    """, branchId, organizationId, "MP-" + tag, "Sucursal MP " + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.personas
                        (id, nombres, apellidos, tipo_documento, numero_documento,
                         pais_documento, estado, creado_en, actualizado_en)
                    VALUES (?, 'Admin', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                    """, personId, tag, "MP-EXP-" + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuarios
                        (id, persona_id, email_login, hash_credencial, estado,
                         mfa_obligatorio, credencial_actualizada_en, creado_en)
                    VALUES (?, ?, ?, 'SYNTHETIC-CI-NOT-A-CREDENTIAL',
                            'activo', false, now(), now())
                    """, userId, personId, "mp-expense-" + tag + "@example.invalid");
            jdbc.update("""
                    INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                    VALUES (?, 'ADMIN_PRINCIPAL', 'Administrador sintético CI', 1, true)
                    """, roleId);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles
                        (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
                    VALUES (?, ?, ?, NULL, ?, now())
                    """, UUID.randomUUID(), userId, roleId, userId);
            jdbc.update("""
                    INSERT INTO dimension_tech.tesoreria_cuentas
                        (id, sucursal_id, codigo, nombre, tipo, proveedor, moneda, activa)
                    VALUES (?, ?, ?, 'Cuenta Mercado Pago sintética', 'proveedor',
                            'mercado_pago', 'ARS', true)
                    """, treasuryAccountId, branchId, "MP-CI-" + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.operaciones_pago
                        (id, tipo_operacion, estado, cuenta_tesoreria_id, proveedor,
                         ambiente, cuenta_proveedor_ref, referencia_interna, importe,
                         moneda, iniciado_en, creado_por, creado_en, actualizado_en)
                    VALUES (?, 'COBRO', 'CONFIRMADA', ?, 'MERCADO_PAGO',
                            'prueba', 'mp-expense-ci', ?, 10000.00,
                            'ARS', now(), ?, now(), now())
                    """, operationId, treasuryAccountId, "external-" + tag, userId);

            AuthService.SessionUser actor = new AuthService.SessionUser(
                    UUID.randomUUID(), userId, "mp-expense-" + tag + "@example.invalid", false);
            String csv = "DATE;SOURCE_ID;ORDER_MP;EXTERNAL_REFERENCE;RECORD_TYPE;DESCRIPTION;CURRENCY;GROSS_AMOUNT;MP_FEE_AMOUNT;FINANCING_FEE_AMOUNT;SHIPPING_FEE_AMOUNT;TAXES_AMOUNT;TAX_AMOUNT_TELCO;NET_CREDIT_AMOUNT;NET_DEBIT_AMOUNT;TAX_DETAIL" + System.lineSeparator() + ""
                    + "2026-11-17T14:30:00Z;pay-" + tag + ";;external-" + tag
                    + ";release;payment;ARS;10000.00;-450.00;-50.00;-100.00;-200.00;-10.00;9190.00;0.00;retenciones" + System.lineSeparator() + ""
                    + "2026-11-17T14:30:00Z;pay-duplicate-" + tag + ";;external-" + tag
                    + ";release;payment;ARS;10000.00;-450.00;-50.00;-100.00;-200.00;-10.00;9190.00;0.00;retenciones" + System.lineSeparator() + "";
            Instant start = Instant.parse("2026-11-01T00:00:00Z");
            Instant end = Instant.parse("2026-11-30T23:59:59Z");
            var command = new PointSettlementReconciliationService.ImportCommand(
                    "expense-report-" + tag, "synthetic-expenses.csv", "ARS", start, end, csv);

            var imported = service.importCsv(actor, command);
            assertEquals("CON_DIFERENCIAS", imported.state());
            assertEquals(2, imported.totalLines());
            assertEquals(1, imported.matchedLines());
            assertEquals(1, imported.observedLines());

            assertEquals(3, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ?
                    """, Integer.class, operationId));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ? AND tipo_movimiento = 'comision_proveedor'
                       AND sentido = 'egreso' AND importe = 500.00 AND moneda = 'ARS'
                    """, Integer.class, operationId));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ? AND tipo_movimiento = 'retencion_impuesto'
                       AND sentido = 'egreso' AND importe = 210.00 AND moneda = 'ARS'
                    """, Integer.class, operationId));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ? AND tipo_movimiento = 'costo_envio'
                       AND sentido = 'egreso' AND importe = 100.00 AND moneda = 'ARS'
                    """, Integer.class, operationId));

            assertEquals(2, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id = ?
                    """, Integer.class, imported.reportId()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id = ? AND operacion_pago_id = ?
                       AND estado_conciliacion = 'CONCILIADO'
                    """, Integer.class, imported.reportId(), operationId));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.mercadopago_liquidacion_detalles
                     WHERE reporte_id = ? AND estado_conciliacion = 'DIFERENCIA'
                    """, Integer.class, imported.reportId()));

            String netMismatchCsv = csv.replace("9190.00", "9189.00");
            var netMismatch = service.importCsv(actor,
                    new PointSettlementReconciliationService.ImportCommand(
                            "expense-net-mismatch-" + tag, "net-mismatch.csv", "ARS",
                            start, end, netMismatchCsv));
            assertEquals("CON_DIFERENCIAS", netMismatch.state());
            assertEquals(0, netMismatch.matchedLines());
            assertEquals(2, netMismatch.observedLines());

            String grossMismatchCsv = csv.replace("10000.00", "9999.00")
                    .replace("9190.00", "9189.00");
            var grossMismatch = service.importCsv(actor,
                    new PointSettlementReconciliationService.ImportCommand(
                            "expense-gross-mismatch-" + tag, "gross-mismatch.csv", "ARS",
                            start, end, grossMismatchCsv));
            assertEquals("CON_DIFERENCIAS", grossMismatch.state());
            assertEquals(0, grossMismatch.matchedLines());
            assertEquals(2, grossMismatch.observedLines());
            assertEquals(3, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ?
                    """, Integer.class, operationId),
                    "Los reportes con diferencias no deben agregar egresos");

            String currencyMismatchCsv = csv.replace("retenciones", "retenciones-currency");
            var currencyMismatch = service.importCsv(actor,
                    new PointSettlementReconciliationService.ImportCommand(
                            "expense-currency-mismatch-" + tag, "currency-mismatch.csv", "USD",
                            start, end, currencyMismatchCsv));
            assertEquals(0, currencyMismatch.matchedLines());
            assertEquals(2, currencyMismatch.observedLines());

            jdbc.update("UPDATE dimension_tech.operaciones_pago SET estado = 'PENDIENTE_CONFIRMACION' WHERE id = ?",
                    operationId);
            String pendingCsv = csv.replace("retenciones", "retenciones-pending");
            var pendingPayment = service.importCsv(actor,
                    new PointSettlementReconciliationService.ImportCommand(
                            "expense-pending-payment-" + tag, "pending-payment.csv", "ARS",
                            start, end, pendingCsv));
            assertEquals(0, pendingPayment.matchedLines());
            assertEquals(2, pendingPayment.observedLines());
            jdbc.update("UPDATE dimension_tech.operaciones_pago SET estado = 'CONFIRMADA' WHERE id = ?",
                    operationId);

            var otherAccountProperties = new IntegrationProperties(null,
                    new IntegrationProperties.MercadoPago(true, "sandbox", null, null, null,
                            "mp-other-ci", null));
            var otherAccountService = new PointSettlementReconciliationService(
                    jdbc, auth, otherAccountProperties);
            String otherAccountCsv = csv.replace("retenciones", "retenciones-other-account");
            var otherAccount = otherAccountService.importCsv(actor,
                    new PointSettlementReconciliationService.ImportCommand(
                            "expense-other-account-" + tag, "other-account.csv", "ARS",
                            start, end, otherAccountCsv));
            assertEquals(0, otherAccount.matchedLines());
            assertEquals(2, otherAccount.observedLines());

            String outsidePeriodCsv = csv.replace("2026-11-17", "2026-10-17")
                    .replace("retenciones", "retenciones-outside-period");
            var outsidePeriod = service.importCsv(actor,
                    new PointSettlementReconciliationService.ImportCommand(
                            "expense-outside-period-" + tag, "outside-period.csv", "ARS",
                            start, end, outsidePeriodCsv));
            assertEquals(0, outsidePeriod.matchedLines());
            assertEquals(2, outsidePeriod.observedLines());
            assertEquals(3, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ?
                    """, Integer.class, operationId),
                    "Cuenta, moneda, estado y fecha incorrectos no deben producir egresos");

            var replay = service.importCsv(actor, command);
            assertTrue(replay.replayed());
            assertEquals(imported.reportId(), replay.reportId());
            assertEquals(3, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE operacion_pago_id = ?
                    """, Integer.class, operationId));
            status.setRollbackOnly();
        });
    }
}
