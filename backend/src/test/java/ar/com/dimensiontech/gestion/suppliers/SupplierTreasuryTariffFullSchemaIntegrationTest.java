package ar.com.dimensiontech.gestion.suppliers;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.cash.CashService;
import ar.com.dimensiontech.gestion.budgets.TariffService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import ar.com.dimensiontech.gestion.treasury.BankReconciliationService;
import ar.com.dimensiontech.gestion.treasury.TreasuryService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Exercises supplier payables, treasury movements/transfers and tariff versioning
 * against the complete PostgreSQL schema. All fixtures are synthetic and rolled back.
 */
class SupplierTreasuryTariffFullSchemaIntegrationTest {

    @Test
    void concurrentSupplierPaymentConfirmationsCreateExactlyOneTreasuryMovement() throws Exception {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        String user = System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres");
        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        AuthService auth = new AuthService(jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        SupplierService suppliers = new SupplierService(jdbc, auth);
        TreasuryService treasury = new TreasuryService(jdbc, auth);

        ConcurrentPaymentFixture f = transaction.execute(status -> {
            Fixture base = seed(jdbc);
            AuthService.SessionUser actor = new AuthService.SessionUser(
                    UUID.randomUUID(), base.userId(), "supplier-race@example.invalid", false);
            TreasuryService.TreasuryAccount bank = treasury.createBankAccount(actor,
                    new TreasuryService.CreateBankAccount(base.branchId(), "CI-RACE-BANK-" + base.tag(),
                            "Banco sintético concurrencia", "ARS", null, null));
            jdbc.update("""
                    INSERT INTO dimension_tech.tesoreria_movimientos
                        (id, cuenta_tesoreria_id, tipo_movimiento, sentido, importe, moneda,
                         fecha_hora, creado_por, creado_en)
                    VALUES (?, ?, 'saldo_inicial_ci', 'ingreso', 500.00, 'ARS', now(), ?, now())
                    """, UUID.randomUUID(), bank.id(), base.userId());
            SupplierService.Supplier supplier = suppliers.create(actor,
                    new SupplierService.CreateSupplier(null, base.supplierOrganizationId(),
                            "CI-RACE-SUP-" + base.tag(), "CONTADO", 0, "ARS", "Proveedor sintético concurrencia"));
            LocalDate issueDate = LocalDate.now().minusDays(1);
            SupplierService.Invoice invoice = suppliers.createInvoice(actor, supplier.id(),
                    new SupplierService.CreateInvoice(null, null, "FACTURA_A", 1, "00000002",
                            issueDate, issueDate.plusDays(30), "ARS", new BigDecimal("82.64"),
                            new BigDecimal("17.36"), new BigDecimal("100.00"), null,
                            "supplier-race-invoice-" + base.tag()));
            suppliers.validateInvoice(actor, invoice.id());
            SupplierService.SupplierPayment payment = suppliers.requestPayment(actor, supplier.id(),
                    new SupplierService.CreatePayment(new BigDecimal("100.00"), "ARS", LocalDate.now(),
                            "Pago simultáneo sintético", "supplier-race-request-" + base.tag()));
            suppliers.approvePayment(actor, payment.id());
            return new ConcurrentPaymentFixture(base, supplier.id(), invoice.id(), bank.id(),
                    payment.id(), actor, "BANK-RACE-" + base.tag());
        });

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier barrier = new CyclicBarrier(2);
            var confirmationA = new SupplierService.ConfirmPayment(
                    f.bankId(), f.externalReference(), "supplier-race-confirm-A-" + f.base().tag());
            var confirmationB = new SupplierService.ConfirmPayment(
                    f.bankId(), f.externalReference(), "supplier-race-confirm-B-" + f.base().tag());
            Future<Boolean> first = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    transaction.execute(status -> suppliers.confirmPayment(f.actor(), f.paymentId(), confirmationA));
                    return true;
                } catch (ResponseStatusException ex) {
                    return false;
                }
            });
            Future<Boolean> second = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    transaction.execute(status -> suppliers.confirmPayment(f.actor(), f.paymentId(), confirmationB));
                    return true;
                } catch (ResponseStatusException ex) {
                    return false;
                }
            });

            boolean firstConfirmed = first.get(30, TimeUnit.SECONDS);
            boolean secondConfirmed = second.get(30, TimeUnit.SECONDS);
            assertNotEquals(firstConfirmed, secondConfirmed,
                    "Exactly one concurrent confirmation with a distinct idempotency key may succeed");
            assertEquals("CONFIRMADO", jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.proveedor_pagos WHERE id = ?
                    """, String.class, f.paymentId()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.operaciones_pago
                     WHERE referencia_interna = ? AND tipo_operacion = 'PAGO_PROVEEDOR'
                    """, Integer.class, "PP-" + f.paymentId()));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE cuenta_tesoreria_id = ? AND referencia_externa = ?
                       AND tipo_movimiento = 'pago_proveedor'
                    """, Integer.class, f.bankId(), f.externalReference()));
            assertAmount("400.00", bankBalance(jdbc, f.bankId()));
        } finally {
            executor.shutdownNow();
            transaction.executeWithoutResult(status -> {
                jdbc.update("DELETE FROM dimension_tech.auditoria_eventos WHERE actor_usuario_id = ?",
                        f.base().userId());
                jdbc.update("DELETE FROM dimension_tech.proveedor_pagos WHERE id = ?", f.paymentId());
                jdbc.update("DELETE FROM dimension_tech.tesoreria_movimientos WHERE cuenta_tesoreria_id = ?",
                        f.bankId());
                jdbc.update("DELETE FROM dimension_tech.operaciones_pago WHERE referencia_interna = ?",
                        "PP-" + f.paymentId());
                jdbc.update("DELETE FROM dimension_tech.documentos_cuenta_corriente WHERE proveedor_factura_id = ?",
                        f.invoiceId());
                jdbc.update("DELETE FROM dimension_tech.proveedor_facturas WHERE id = ?", f.invoiceId());
                jdbc.update("DELETE FROM dimension_tech.proveedores WHERE id = ?", f.supplierId());
                jdbc.update("DELETE FROM dimension_tech.tesoreria_cuentas WHERE id = ?", f.bankId());
                jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE usuario_id = ?", f.base().userId());
                jdbc.update("DELETE FROM dimension_tech.rol_permisos WHERE rol_id IN (SELECT id FROM dimension_tech.roles WHERE codigo = 'ADMIN_PRINCIPAL')");
                jdbc.update("DELETE FROM dimension_tech.usuarios WHERE id = ?", f.base().userId());
                jdbc.update("DELETE FROM dimension_tech.roles WHERE codigo = 'ADMIN_PRINCIPAL' AND NOT EXISTS (SELECT 1 FROM dimension_tech.usuario_roles ur WHERE ur.rol_id = roles.id)");
                jdbc.update("DELETE FROM dimension_tech.personas WHERE id = ?", f.base().personId());
                jdbc.update("DELETE FROM dimension_tech.tesoreria_cuentas WHERE sucursal_id = ?", f.base().branchId());
                jdbc.update("DELETE FROM dimension_tech.sucursales WHERE id = ?", f.base().branchId());
                jdbc.update("DELETE FROM dimension_tech.organizaciones WHERE id IN (?, ?)",
                        f.base().organizationId(), f.base().supplierOrganizationId());
            });
        }
    }

    @Test
    void supplierPayablesTreasuryAndTariffLifecycleRemainConsistent() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        String user = System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres");
        String password = System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres");

        DriverManagerDataSource dataSource = new DriverManagerDataSource(url, user, password);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        TransactionTemplate transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
        AuthService auth = new AuthService(jdbc, new CredentialEncoder(), new SessionTokenGenerator());
        SupplierService suppliers = new SupplierService(jdbc, auth);
        TreasuryService treasury = new TreasuryService(jdbc, auth);
        BankReconciliationService bankReconciliation = new BankReconciliationService(jdbc, auth);
        CashService cash = new CashService(jdbc, auth);
        TariffService tariffs = new TariffService(jdbc, auth);

        transaction.executeWithoutResult(status -> {
            Fixture f = seed(jdbc);
            AuthService.SessionUser actor = new AuthService.SessionUser(
                    UUID.randomUUID(), f.userId(), "supplier-ci@example.invalid", false);

            TreasuryService.TreasuryAccount bankA = treasury.createBankAccount(actor,
                    new TreasuryService.CreateBankAccount(f.branchId(), "CI-BANK-A-" + f.tag(),
                            "Banco sintético A", "ARS", null, null));
            TreasuryService.TreasuryAccount bankB = treasury.createBankAccount(actor,
                    new TreasuryService.CreateBankAccount(f.branchId(), "CI-BANK-B-" + f.tag(),
                            "Banco sintético B", "ARS", null, null));
            jdbc.update("""
                    INSERT INTO dimension_tech.tesoreria_movimientos
                        (id, cuenta_tesoreria_id, tipo_movimiento, sentido, importe, moneda,
                         fecha_hora, creado_por, creado_en)
                    VALUES (?, ?, 'saldo_inicial_ci', 'ingreso', 500.00, 'ARS', now(), ?, now())
                    """, UUID.randomUUID(), bankA.id(), f.userId());

            SupplierService.Supplier supplier = suppliers.create(actor,
                    new SupplierService.CreateSupplier(null, f.supplierOrganizationId(),
                            "CI-SUP-" + f.tag(), "CONTADO", 0, "ARS", "Proveedor sintético de integración"));
            LocalDate issueDate = LocalDate.now().minusDays(2);
            LocalDate dueDate = issueDate.plusDays(30);
            SupplierService.CreateInvoice invoiceCommand = new SupplierService.CreateInvoice(
                    null, null, "FACTURA_A", 1, "00000001", issueDate, dueDate, "ARS",
                    new BigDecimal("82.64"), new BigDecimal("17.36"), new BigDecimal("100.00"),
                    null, "supplier-invoice-" + f.tag());
            SupplierService.Invoice invoice = suppliers.createInvoice(actor, supplier.id(), invoiceCommand);
            assertEquals(invoice.id(), suppliers.createInvoice(actor, supplier.id(), invoiceCommand).id());
            assertThrows(ResponseStatusException.class, () -> suppliers.createInvoice(actor, supplier.id(),
                    new SupplierService.CreateInvoice(null, null, "FACTURA_A", 1, "00000001",
                            issueDate, dueDate, "ARS", new BigDecimal("83.64"),
                            new BigDecimal("16.36"), new BigDecimal("100.00"), null,
                            "supplier-invoice-" + f.tag())),
                    "Una clave de factura no puede reutilizarse con otro payload");
            assertEquals("PENDIENTE", invoice.validationState());

            suppliers.validateInvoice(actor, invoice.id());
            Integer documentNumberLength = jdbc.queryForObject("""
                    SELECT length(numero_documento) FROM dimension_tech.documentos_cuenta_corriente
                     WHERE proveedor_factura_id = ?
                    """, Integer.class, invoice.id());
            assertNotNull(documentNumberLength);
            assertTrue(documentNumberLength <= 32, "El documento interno debe respetar VARCHAR(32)");

            SupplierService.PayableBalance initialBalance = suppliers.account(actor, supplier.id()).get(0);
            assertAmount("100.00", initialBalance.balance());
            assertAmount("0.00", initialBalance.paid());

            SupplierService.CreatePayment paymentCommand = new SupplierService.CreatePayment(
                    new BigDecimal("100.00"), "ARS", LocalDate.now(), "Pago sintético",
                    "supplier-payment-request-" + f.tag());
            SupplierService.SupplierPayment payment = suppliers.requestPayment(actor, supplier.id(), paymentCommand);
            assertEquals(payment.id(), suppliers.requestPayment(actor, supplier.id(), paymentCommand).id());
            assertThrows(ResponseStatusException.class, () -> suppliers.requestPayment(actor, supplier.id(),
                    new SupplierService.CreatePayment(new BigDecimal("99.99"), "ARS", LocalDate.now(),
                            "Pago sintético", "supplier-payment-request-" + f.tag())),
                    "Una clave de solicitud de pago no puede reutilizarse con otro importe");
            suppliers.approvePayment(actor, payment.id());

            SupplierService.ConfirmPayment confirmation = new SupplierService.ConfirmPayment(
                    bankA.id(), "  BANK-REF-" + f.tag() + "  ", "supplier-payment-confirm-" + f.tag());
            SupplierService.SupplierPayment confirmed = suppliers.confirmPayment(actor, payment.id(), confirmation);
            assertEquals("CONFIRMADO", confirmed.state());
            assertEquals(confirmed.id(), suppliers.confirmPayment(actor, payment.id(),
                    new SupplierService.ConfirmPayment(bankA.id(), "BANK-REF-" + f.tag(),
                            "supplier-payment-confirm-" + f.tag())).id());
            assertThrows(ResponseStatusException.class, () -> suppliers.confirmPayment(actor, payment.id(),
                    new SupplierService.ConfirmPayment(bankA.id(), "OTHER-REF-" + f.tag(),
                            "supplier-payment-confirm-" + f.tag())));

            Integer paymentOperations = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.operaciones_pago WHERE clave_idempotencia = ?
                    """, Integer.class, "supplier-payment-confirm-" + f.tag());
            Integer supplierMovements = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE cuenta_tesoreria_id = ? AND tipo_movimiento = 'pago_proveedor'
                    """, Integer.class, bankA.id());
            assertEquals(1, paymentOperations);
            assertEquals(1, supplierMovements);
            String storedMovementReference = jdbc.queryForObject("""
                    SELECT referencia_externa FROM dimension_tech.tesoreria_movimientos
                     WHERE cuenta_tesoreria_id = ? AND tipo_movimiento = 'pago_proveedor'
                    """, String.class, bankA.id());
            assertEquals("BANK-REF-" + f.tag(), storedMovementReference);
            assertAmount("400.00", bankBalance(jdbc, bankA.id()));

            SupplierService.Allocation first = suppliers.applyPayment(actor, payment.id(), invoice.id(),
                    new SupplierService.ApplyPayment(new BigDecimal("60.00"), "supplier-apply-60-" + f.tag()));
            assertEquals(first.id(), suppliers.applyPayment(actor, payment.id(), invoice.id(),
                    new SupplierService.ApplyPayment(new BigDecimal("60.00"), "supplier-apply-60-" + f.tag())).id());
            assertThrows(ResponseStatusException.class, () -> suppliers.applyPayment(actor, payment.id(), invoice.id(),
                    new SupplierService.ApplyPayment(new BigDecimal("61.00"), "supplier-apply-60-" + f.tag())));
            SupplierService.Allocation second = suppliers.applyPayment(actor, payment.id(), invoice.id(),
                    new SupplierService.ApplyPayment(new BigDecimal("40.00"), "supplier-apply-40-" + f.tag()));

            SupplierService.PayableBalance fullyPaid = suppliers.account(actor, supplier.id()).get(0);
            assertAmount("100.00", fullyPaid.paid());
            assertAmount("0.00", fullyPaid.balance());

            String firstReversalKey = "supplier-reverse-60-" + f.tag();
            SupplierService.Allocation firstReversal = suppliers.reverseAllocation(actor, first.id(), firstReversalKey);
            assertEquals(firstReversal.id(), suppliers.reverseAllocation(actor, first.id(), firstReversalKey).id());
            assertThrows(ResponseStatusException.class,
                    () -> suppliers.reverseAllocation(actor, second.id(), firstReversalKey));
            SupplierService.PayableBalance afterFirstReversal = suppliers.account(actor, supplier.id()).get(0);
            assertAmount("40.00", afterFirstReversal.paid());
            assertAmount("60.00", afterFirstReversal.balance());

            suppliers.reverseAllocation(actor, second.id(), "supplier-reverse-40-" + f.tag());
            SupplierService.PayableBalance restored = suppliers.account(actor, supplier.id()).get(0);
            assertAmount("0.00", restored.paid());
            assertAmount("100.00", restored.balance());
            String payableState = jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.documentos_cuenta_corriente
                     WHERE proveedor_factura_id = ?
                    """, String.class, invoice.id());
            assertEquals("PENDIENTE", payableState);

            TreasuryService.BankTransfer transferCommand = new TreasuryService.BankTransfer(
                    bankA.id(), bankB.id(), new BigDecimal("125.00"), "ARS",
                    "Traslado sintético", "bank-transfer-" + f.tag());
            TreasuryService.TreasuryTransfer transfer = treasury.transferBetweenBanks(actor, transferCommand);
            assertEquals(transfer.id(), treasury.transferBetweenBanks(actor, transferCommand).id());
            assertThrows(ResponseStatusException.class, () -> treasury.transferBetweenBanks(actor,
                    new TreasuryService.BankTransfer(bankA.id(), bankB.id(), new BigDecimal("126.00"),
                            "ARS", "Misma clave con otro importe", "bank-transfer-" + f.tag())));
            assertAmount("275.00", bankBalance(jdbc, bankA.id()));
            assertAmount("125.00", bankBalance(jdbc, bankB.id()));

            TreasuryService.TreasuryTransfer reversed = treasury.reverseBankTransfer(actor, transfer.id(),
                    "bank-transfer-reversal-" + f.tag());
            assertEquals(reversed.id(), treasury.reverseBankTransfer(actor, transfer.id(),
                    "bank-transfer-reversal-" + f.tag()).id());

            LocalDate statementDate = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));
            BankReconciliationService.CreateCommand statement = new BankReconciliationService.CreateCommand(
                    bankA.id(), statementDate, statementDate, "ARS",
                    new BigDecimal("500.00"), new BigDecimal("400.00"),
                    "CI-STATEMENT-" + f.tag(), "bank-reconciliation-" + f.tag(),
                    "Extracto bancario sintético",
                    List.of(
                            new BankReconciliationService.StatementLine("BANK-REF-" + f.tag(),
                                    statementDate, "Pago a proveedor", new BigDecimal("100.00"), "egreso"),
                            new BankReconciliationService.StatementLine("EXTRACTO-REF-DISTINTA-" + f.tag(),
                                    statementDate, "Transferencia saliente", new BigDecimal("125.00"), "egreso"),
                            new BankReconciliationService.StatementLine("REVERSA:" + transfer.id(),
                                    statementDate, "Reversión recibida", new BigDecimal("125.00"), "ingreso")));
            BankReconciliationService.Reconciliation reconciliation =
                    bankReconciliation.create(actor, statement);
            assertEquals(2, reconciliation.matchedCount());
            assertEquals(1, reconciliation.unmatchedCount());
            assertAmount("400.00", reconciliation.bookBalance());
            assertThrows(ResponseStatusException.class,
                    () -> bankReconciliation.close(actor, reconciliation.id()),
                    "No se debe cerrar mientras haya un renglón sin conciliar");
            BankReconciliationService.StatementDetailView pendingLine = reconciliation.lines().stream()
                    .filter(line -> "SIN_MOVIMIENTO".equals(line.state())).findFirst().orElseThrow();
            List<BankReconciliationService.MovementCandidate> candidates =
                    bankReconciliation.candidates(actor, reconciliation.id(), pendingLine.id());
            assertEquals(1, candidates.size(), "Debe ofrecer solo el movimiento exacto y aún no conciliado");
            BankReconciliationService.MovementCandidate candidate = candidates.get(0);
            assertEquals(new BigDecimal("125.00"), candidate.amount());
            assertEquals("egreso", candidate.direction());
            assertEquals(statementDate, candidate.date());
            BankReconciliationService.Reconciliation matchedReconciliation =
                    bankReconciliation.matchLine(actor, reconciliation.id(), pendingLine.id(), candidate.id());
            assertEquals(3, matchedReconciliation.matchedCount());
            assertEquals(0, matchedReconciliation.unmatchedCount());
            BankReconciliationService.Reconciliation closedReconciliation =
                    bankReconciliation.close(actor, reconciliation.id());
            assertEquals("CONCILIADA", closedReconciliation.state());
            assertAmount("0.00", closedReconciliation.difference());
            assertEquals(closedReconciliation.id(),
                    bankReconciliation.create(actor, statement).id());

            UUID boxId = UUID.randomUUID();
            UUID posId = UUID.randomUUID();
            UUID cashMethodId;
            jdbc.update("""
                    INSERT INTO dimension_tech.cajas
                        (id, sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
                    VALUES (?, ?, ?, 'Caja CI', 'ARS', 'ACTIVA', true, now())
                    """, boxId, f.branchId(), "CASH-" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.puestos_pos
                        (id, sucursal_id, caja_id, codigo, nombre, activo)
                    VALUES (?, ?, ?, ?, 'Puesto CI', true)
                    """, posId, f.branchId(), boxId, "POS-" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.medios_pago
                        (id, codigo, nombre, requiere_confirmacion, afecta_caja_fisica, activo)
                    VALUES (?, 'EFECTIVO', 'Efectivo', false, true, true)
                    ON CONFLICT (codigo) DO NOTHING
                    """, UUID.randomUUID());
            cashMethodId = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.medios_pago WHERE codigo = 'EFECTIVO' AND activo = true
                    """, UUID.class);

            CashService.CashSession opened = cash.openSession(actor,
                    new CashService.OpenSession(boxId, posId, new BigDecimal("100.00")));
            CashService.CashMovement manualIn = cash.createManualMovement(actor, opened.id(),
                    new CashService.ManualMovement(new BigDecimal("50.00"), "entrada",
                            "Ingreso de caja CI", "cash-in-" + f.tag()));
            assertEquals(manualIn.id(), cash.createManualMovement(actor, opened.id(),
                    new CashService.ManualMovement(new BigDecimal("50.00"), "entrada",
                            "Ingreso de caja CI", "cash-in-" + f.tag())).id());
            assertThrows(ResponseStatusException.class, () -> cash.createManualMovement(actor, opened.id(),
                    new CashService.ManualMovement(new BigDecimal("49.00"), "entrada",
                            "Misma clave con importe distinto", "cash-in-" + f.tag())));
            cash.createManualMovement(actor, opened.id(),
                    new CashService.ManualMovement(new BigDecimal("20.00"), "salida",
                            "Retiro de caja CI", "cash-out-" + f.tag()));
            CashService.CashSession closed = cash.closeSession(actor, opened.id(),
                    new CashService.CloseSession(new BigDecimal("130.00"), null));
            assertEquals("CERRADA", closed.state());
            assertAmount("130.00", closed.theoreticalCash());
            assertThrows(ResponseStatusException.class, () -> cash.createManualMovement(actor, opened.id(),
                    new CashService.ManualMovement(new BigDecimal("1.00"), "entrada",
                            "No debe ingresar luego del cierre", "cash-after-close-" + f.tag())));

            // Force deferred cyclic transfer/movement foreign keys to be checked before rollback.
            jdbc.execute("SET CONSTRAINTS ALL IMMEDIATE");
            assertAmount("400.00", bankBalance(jdbc, bankA.id()));
            assertAmount("0.00", bankBalance(jdbc, bankB.id()));

            tariffs.initializeCatalog(actor);
            UUID localTariffId = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.tarifas WHERE codigo = 'TALLER_LOCAL'
                    """, UUID.class);
            Instant firstStart = Instant.now().minusSeconds(10).truncatedTo(ChronoUnit.MICROS);
            TariffService.TariffVersionView firstVersion = tariffs.createVersion(actor, localTariffId,
                    new TariffService.CreateTariffVersion("ARS", "IMPORTE_DIRECTO", firstStart,
                            "Tarifa inicial de integración",
                            List.of(new TariffService.TariffDetailInput("CAMBIO_MODULO",
                                    "Cambio de módulo", null, null, null, new BigDecimal("25000.00")))));
            Instant futureStart = Instant.now().plusSeconds(3600).truncatedTo(ChronoUnit.MICROS);
            TariffService.TariffVersionView futureVersion = tariffs.createVersion(actor, localTariffId,
                    new TariffService.CreateTariffVersion("ARS", "IMPORTE_DIRECTO", futureStart,
                            "Actualización futura de integración",
                            List.of(new TariffService.TariffDetailInput("CAMBIO_MODULO",
                                    "Cambio de módulo", null, null, null, new BigDecimal("28000.00")))));
            assertEquals(firstVersion.id(), tariffs.resolveCurrentVersion(localTariffId));
            List<TariffService.TariffVersionView> versions = tariffs.listVersions(actor, localTariffId);
            TariffService.TariffVersionView persistedFirst = versions.stream()
                    .filter(version -> version.id().equals(firstVersion.id())).findFirst().orElseThrow();
            assertEquals(futureStart, persistedFirst.effectiveUntil());
            assertAmount("25000.00", persistedFirst.details().get(0).amount());
            assertAmount("28000.00", futureVersion.details().get(0).amount());
            assertEquals(2, versions.size());
            assertThrows(ResponseStatusException.class, () -> tariffs.createVersion(actor, localTariffId,
                    new TariffService.CreateTariffVersion("ARS", "IMPORTE_DIRECTO",
                            futureStart.minusSeconds(1), "Versión fuera de orden",
                            List.of(new TariffService.TariffDetailInput("CAMBIO_MODULO",
                                    "Cambio de módulo", null, null, null, new BigDecimal("29000.00"))))));

            status.setRollbackOnly();
        });
    }

    private record ConcurrentPaymentFixture(Fixture base, UUID supplierId, UUID invoiceId,
                                             UUID bankId, UUID paymentId,
                                             AuthService.SessionUser actor, String externalReference) {}

    private void assertAmount(String expected, BigDecimal actual) {
        assertNotNull(actual);
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }

    private BigDecimal bankBalance(JdbcTemplate jdbc, UUID accountId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN sentido = 'ingreso' THEN importe ELSE -importe END), 0)
                  FROM dimension_tech.tesoreria_movimientos
                 WHERE cuenta_tesoreria_id = ?
                """, BigDecimal.class, accountId);
    }

    private Fixture seed(JdbcTemplate jdbc) {
        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID organization = UUID.randomUUID();
        UUID supplierOrganization = UUID.randomUUID();
        UUID branch = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        UUID user = UUID.randomUUID();
        UUID role = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones
                    (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                """, organization, "Organización CI " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones
                    (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                """, supplierOrganization, "Proveedor CI " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales
                    (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                     estado, creada_en, actualizada_en)
                VALUES (?, ?, ?, ?, 'principal', 'AR', 'America/Argentina/Buenos_Aires',
                        'activa', now(), now())
                """, branch, organization, "CI-" + tag, "Sucursal CI " + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.personas
                    (id, nombres, apellidos, tipo_documento, numero_documento,
                     pais_documento, estado, creado_en, actualizado_en)
                VALUES (?, 'Usuario', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                """, person, tag, "U-" + tag);
        jdbc.update("""
                INSERT INTO dimension_tech.usuarios
                    (id, persona_id, email_login, hash_credencial, estado,
                     mfa_obligatorio, credencial_actualizada_en, creado_en)
                VALUES (?, ?, ?, 'HASH-SINTETICO-NO-ES-UNA-CREDENCIAL',
                        'activo', false, now(), now())
                """, user, person, "supplier-" + tag + "@example.invalid");
        jdbc.update("""
                INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                VALUES (?, 'ADMIN_PRINCIPAL', 'Administrador sintético CI', 1, true)
                """, role);
        jdbc.update("""
                INSERT INTO dimension_tech.usuario_roles
                    (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
                VALUES (?, ?, ?, NULL, ?, now())
                """, UUID.randomUUID(), user, role, user);

        for (String code : new String[] {"compras.ver", "compras.crear", "compras.aprobar", "caja.abrir", "caja.movimiento", "caja.cerrar"}) {
            jdbc.update("""
                    INSERT INTO dimension_tech.permisos (id, codigo, modulo, accion, recurso)
                    VALUES (?, ?, 'COMPRAS', 'GESTIONAR', 'PROVEEDORES')
                    ON CONFLICT (codigo) DO NOTHING
                    """, UUID.randomUUID(), code);
            UUID permissionId = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.permisos WHERE codigo = ?
                    """, UUID.class, code);
            jdbc.update("""
                    INSERT INTO dimension_tech.rol_permisos
                        (id, rol_id, permiso_id, alcance, creado_en)
                    VALUES (?, ?, ?, 'GLOBAL', now())
                    """, UUID.randomUUID(), role, permissionId);
        }

        return new Fixture(tag, user, branch, supplierOrganization, organization, person);
    }

    private record Fixture(String tag, UUID userId, UUID branchId, UUID supplierOrganizationId,
                           UUID organizationId, UUID personId) {}
}
