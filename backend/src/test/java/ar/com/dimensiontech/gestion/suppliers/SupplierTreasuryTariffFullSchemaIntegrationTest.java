package ar.com.dimensiontech.gestion.suppliers;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.inventory.InventoryService;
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
        SupplierService suppliers = new SupplierService(jdbc, auth, new InventoryService(jdbc, auth));
        TreasuryService treasury = new TreasuryService(jdbc, auth);
        BankReconciliationService bankReconciliation = new BankReconciliationService(jdbc, auth);
        CashService cash = new CashService(jdbc, auth, org.mockito.Mockito.mock(
                ar.com.dimensiontech.gestion.integrations.mercadopago.PointPosService.class));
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
            var comercial = suppliers.createCommercial(actor, new SupplierService.CommercialSupplier(
                    "Distribuidora comercial", "30-12345678-9", "1143211234", "ventas@example.invalid",
                    "Av. San Martín 42", null));
            assertTrue(comercial.code().startsWith("PROV-"));
            assertEquals("Distribuidora comercial", comercial.name());
            assertEquals("30123456789", jdbc.queryForObject(
                    "SELECT cuit FROM dimension_tech.organizaciones WHERE id = ?", String.class, comercial.organizationId()));
            assertEquals("ventas@example.invalid", jdbc.queryForObject(
                    "SELECT email FROM dimension_tech.proveedor_contactos WHERE proveedor_id = ? AND es_principal",
                    String.class, comercial.id()));
            assertThrows(ResponseStatusException.class, () -> suppliers.createCommercial(actor,
                    new SupplierService.CommercialSupplier("Proveedor inválido", "123", null, null, null, null)));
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

            // A confirmed supplier payment is a real bank-ledger movement and
            // must be available to match against a statement line. The statement
            // reference is intentionally different to exercise manual matching.
            LocalDate bankStatementDate = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));
            BankReconciliationService.Reconciliation reconciliation = bankReconciliation.create(actor,
                    new BankReconciliationService.CreateCommand(bankA.id(), bankStatementDate,
                            bankStatementDate, "ARS", new BigDecimal("500.00"), new BigDecimal("400.00"),
                            "EXTRACTO-CI-" + f.tag(), "bank-reconciliation-" + f.tag(),
                            "Conciliación sintética de pago a proveedor",
                            List.of(new BankReconciliationService.StatementLine(
                                    "STATEMENT-REF-" + f.tag(), bankStatementDate,
                                    "Pago a proveedor", new BigDecimal("100.00"), "egreso"))));
            assertEquals("BORRADOR", reconciliation.state());
            assertEquals(0, reconciliation.matchedCount());
            BankReconciliationService.MovementCandidate candidate =
                    bankReconciliation.candidates(actor, reconciliation.id(),
                            reconciliation.lines().get(0).id()).stream()
                            .filter(m -> "pago_proveedor".equals(m.type()))
                            .findFirst().orElseThrow();
            assertEquals("BANK-REF-" + f.tag(), candidate.reference());
            bankReconciliation.matchLine(actor, reconciliation.id(),
                    reconciliation.lines().get(0).id(), candidate.id());
            BankReconciliationService.Reconciliation closedReconciliation =
                    bankReconciliation.close(actor, reconciliation.id());
            assertEquals("CONCILIADA", closedReconciliation.state());
            assertEquals(1, closedReconciliation.matchedCount());
            assertEquals(0, closedReconciliation.unmatchedCount());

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
            // Reversing an allocation restores the payable balance; it must not
            // create a treasury refund or alter the already-confirmed bank debit.
            assertAmount("400.00", bankBalance(jdbc, bankA.id()));
            Integer movementsAfterFirstReversal = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE cuenta_tesoreria_id = ? AND tipo_movimiento = 'pago_proveedor'
                    """, Integer.class, bankA.id());
            assertEquals(1, movementsAfterFirstReversal);

            suppliers.reverseAllocation(actor, second.id(), "supplier-reverse-40-" + f.tag());
            SupplierService.PayableBalance restored = suppliers.account(actor, supplier.id()).get(0);
            assertAmount("400.00", bankBalance(jdbc, bankA.id()));
            Integer movementsAfterAllReversals = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE cuenta_tesoreria_id = ? AND tipo_movimiento = 'pago_proveedor'
                    """, Integer.class, bankA.id());
            assertEquals(1, movementsAfterAllReversals);
            assertAmount("0.00", restored.paid());
            assertAmount("100.00", restored.balance());
            String payableState = jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.documentos_cuenta_corriente
                     WHERE proveedor_factura_id = ?
                    """, String.class, invoice.id());
            assertEquals("PENDIENTE", payableState);

            // Minimal synthetic, supplier-confirmed return header: the credit-note
            // lifecycle under test depends on a confirmed return, not on inventory movement.
            UUID supplierReturnId = UUID.randomUUID();
            UUID purchaseOrderId = UUID.randomUUID();
            UUID receiptId = UUID.randomUUID();
            UUID supplierDepositId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.depositos
                        (id, sucursal_id, codigo, nombre, tipo, permite_venta, activo)
                    VALUES (?, ?, ?, 'Depósito CI proveedor', 'general', false, true)
                    """, supplierDepositId, f.branchId(), "RET-" + f.tag());
            jdbc.update("""
                    INSERT INTO dimension_tech.ordenes_compra
                        (id, numero_orden_compra, proveedor_id, sucursal_id, estado, moneda,
                         subtotal, impuestos, envio, total, fecha_emision, aprobada_por, aprobada_en)
                    VALUES (?, ?, ?, ?, 'APROBADA', 'ARS', 100.00, 0.00, 0.00, 100.00, now(), ?, now())
                    """, purchaseOrderId, "OC-CI-" + f.tag(), supplier.id(), f.branchId(), f.userId());
            jdbc.update("""
                    INSERT INTO dimension_tech.compras_recepciones
                        (id, orden_compra_id, numero_recepcion, deposito_id, recibido_por,
                         estado, recibida_en, confirmada_en)
                    VALUES (?, ?, ?, ?, ?, 'CONFIRMADA', now(), now())
                    """, receiptId, purchaseOrderId, "REC-CI-" + f.tag(), supplierDepositId, f.userId());
            jdbc.update("""
                    INSERT INTO dimension_tech.proveedor_devoluciones
                        (id, proveedor_id, orden_compra_id, recepcion_id, numero_devolucion,
                         estado, motivo, remito_salida, idempotencia, payload_hash,
                         creado_por, creado_en, enviado_por, enviado_en,
                         confirmado_por, confirmado_en)
                    VALUES (?, ?, ?, ?, ?, 'CONFIRMADA', 'Devolución sintética para prueba contable',
                            ?, ?, ?, ?, now(), ?, now(), ?, now())
                    """, supplierReturnId, supplier.id(), purchaseOrderId, receiptId,
                    "DEV-CI-" + f.tag(), "REM-CI-" + f.tag(),
                    "supplier-return-" + f.tag(), "a".repeat(64),
                    f.userId(), f.userId(), f.userId());

            Integer treasuryMovementsBeforeCredit = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE cuenta_tesoreria_id = ?
                    """, Integer.class, bankA.id());
            assertEquals(2, treasuryMovementsBeforeCredit);
            SupplierService.CreateSupplierCreditNote creditNoteCommand =
                    new SupplierService.CreateSupplierCreditNote(invoice.id(), LocalDate.now(),
                            1, "00000025", "ARS", new BigDecimal("25.00"), null,
                            "supplier-credit-note-" + f.tag());
            SupplierService.SupplierCreditNote pendingCredit =
                    suppliers.createSupplierCreditNote(actor, supplier.id(), supplierReturnId, creditNoteCommand);
            assertEquals("PENDIENTE", pendingCredit.state());
            SupplierService.PayableBalance beforeCreditValidation =
                    suppliers.account(actor, supplier.id()).get(0);
            assertAmount("0.00", beforeCreditValidation.credited());
            assertAmount("100.00", beforeCreditValidation.balance());

            SupplierService.SupplierCreditNote validatedCredit =
                    suppliers.validateSupplierCreditNote(actor, pendingCredit.id());
            assertEquals("VALIDADA", validatedCredit.state());
            assertNotNull(validatedCredit.accountDocumentId());
            SupplierService.PayableBalance afterCreditValidation =
                    suppliers.account(actor, supplier.id()).get(0);
            assertAmount("25.00", afterCreditValidation.credited());
            assertAmount("75.00", afterCreditValidation.balance());
            String debtStateAfterCredit = jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.documentos_cuenta_corriente
                     WHERE proveedor_factura_id = ? AND tipo = 'deuda_proveedor'
                    """, String.class, invoice.id());
            assertEquals("PARCIAL", debtStateAfterCredit);
            UUID creditDocumentRelatedId = jdbc.queryForObject("""
                    SELECT documento_relacionado_id
                      FROM dimension_tech.documentos_cuenta_corriente WHERE id = ?
                    """, UUID.class, validatedCredit.accountDocumentId());
            assertEquals(jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.documentos_cuenta_corriente
                     WHERE proveedor_factura_id = ? AND tipo = 'deuda_proveedor'
                    """, UUID.class, invoice.id()), creditDocumentRelatedId);
            assertEquals("credito_proveedor", jdbc.queryForObject("""
                    SELECT tipo FROM dimension_tech.documentos_cuenta_corriente WHERE id = ?
                    """, String.class, validatedCredit.accountDocumentId()));
            assertAmount("25.00", jdbc.queryForObject("""
                    SELECT importe_original FROM dimension_tech.documentos_cuenta_corriente WHERE id = ?
                    """, BigDecimal.class, validatedCredit.accountDocumentId()));

            String creditReversalKey = "supplier-credit-reverse-" + f.tag();
            SupplierService.SupplierCreditNote reversedCredit =
                    suppliers.reverseSupplierCreditNote(actor, pendingCredit.id(), creditReversalKey);
            assertEquals("REVERSADA", reversedCredit.state());
            assertEquals(validatedCredit.accountDocumentId(), reversedCredit.accountDocumentId());
            assertNotNull(reversedCredit.reversalDocumentId());
            assertEquals(reversedCredit.id(), suppliers.reverseSupplierCreditNote(
                    actor, pendingCredit.id(), creditReversalKey).id());
            SupplierService.PayableBalance afterCreditReversal =
                    suppliers.account(actor, supplier.id()).get(0);
            assertAmount("0.00", afterCreditReversal.credited());
            assertAmount("100.00", afterCreditReversal.balance());
            String debtStateAfterCreditReversal = jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.documentos_cuenta_corriente
                     WHERE proveedor_factura_id = ? AND tipo = 'deuda_proveedor'
                    """, String.class, invoice.id());
            assertEquals("PENDIENTE", debtStateAfterCreditReversal);
            UUID debitDocumentRelatedId = jdbc.queryForObject("""
                    SELECT documento_relacionado_id
                      FROM dimension_tech.documentos_cuenta_corriente WHERE id = ?
                    """, UUID.class, reversedCredit.reversalDocumentId());
            assertEquals(validatedCredit.accountDocumentId(), debitDocumentRelatedId);
            assertEquals("debito_proveedor", jdbc.queryForObject("""
                    SELECT tipo FROM dimension_tech.documentos_cuenta_corriente WHERE id = ?
                    """, String.class, reversedCredit.reversalDocumentId()));
            assertAmount("25.00", jdbc.queryForObject("""
                    SELECT importe_original FROM dimension_tech.documentos_cuenta_corriente WHERE id = ?
                    """, BigDecimal.class, reversedCredit.reversalDocumentId()));
            Integer treasuryMovementsAfterCreditLifecycle = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE cuenta_tesoreria_id = ?
                    """, Integer.class, bankA.id());
            assertEquals(treasuryMovementsBeforeCredit, treasuryMovementsAfterCreditLifecycle);
            assertAmount("400.00", bankBalance(jdbc, bankA.id()));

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
                    new BigDecimal("400.00"), new BigDecimal("400.00"),
                    "CI-STATEMENT-" + f.tag(), "bank-reconciliation-transfer-" + f.tag(),
                    "Extracto bancario sintético de transferencia y reversión",
                    List.of(
                            new BankReconciliationService.StatementLine("Traslado sintético",
                                    statementDate, "Transferencia saliente", new BigDecimal("125.00"), "egreso"),
                            new BankReconciliationService.StatementLine("REVERSA:" + transfer.id(),
                                    statementDate, "Reversión recibida", new BigDecimal("125.00"), "ingreso")));
            BankReconciliationService.Reconciliation transferReconciliation =
                    bankReconciliation.create(actor, statement);
            assertEquals(2, transferReconciliation.matchedCount());
            assertEquals(0, transferReconciliation.unmatchedCount());
            assertAmount("400.00", transferReconciliation.bookBalance());
            BankReconciliationService.Reconciliation closedTransferReconciliation =
                    bankReconciliation.close(actor, transferReconciliation.id());
            assertEquals("CONCILIADA", closedTransferReconciliation.state());
            assertAmount("0.00", closedTransferReconciliation.difference());
            assertEquals(closedTransferReconciliation.id(),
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
        UUID role = jdbc.queryForObject("""
                SELECT id FROM dimension_tech.roles WHERE codigo = 'ADMIN_PRINCIPAL' AND activo = true
                """, UUID.class);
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
                    ON CONFLICT (rol_id, permiso_id, alcance) DO NOTHING
                    """, UUID.randomUUID(), role, permissionId);
        }

        return new Fixture(tag, user, branch, supplierOrganization);
    }

    private record Fixture(String tag, UUID userId, UUID branchId, UUID supplierOrganizationId) {}
}
