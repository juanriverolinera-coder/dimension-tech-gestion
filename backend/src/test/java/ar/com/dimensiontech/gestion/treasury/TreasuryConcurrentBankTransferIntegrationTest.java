package ar.com.dimensiontech.gestion.treasury;

import static org.junit.jupiter.api.Assertions.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.treasury.BankReconciliationService;
import ar.com.dimensiontech.gestion.security.CredentialEncoder;
import ar.com.dimensiontech.gestion.security.SessionTokenGenerator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.web.server.ResponseStatusException;

/**
 * PostgreSQL race regression: two independent transfers may not spend the same
 * source balance twice. All data is synthetic and explicitly removed afterwards.
 */
class TreasuryConcurrentBankTransferIntegrationTest {

    @Test
    void concurrentTransfersCannotOverdrawOneBankAccount() throws Exception {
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
        TreasuryService treasury = new TreasuryService(jdbc, auth);
        BankReconciliationService reconciliationService = new BankReconciliationService(jdbc, auth);

        String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        UUID organizationId = UUID.randomUUID();
        UUID branchId = UUID.randomUUID();
        UUID personId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID roleId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID destinationAId = UUID.randomUUID();
        UUID destinationBId = UUID.randomUUID();
        UUID[] reconciliationId = new UUID[1];

        transaction.executeWithoutResult(status -> {
            jdbc.update("""
                    INSERT INTO dimension_tech.organizaciones
                        (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                    VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                    """, organizationId, "Organización tesorería CI " + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.sucursales
                        (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria,
                         estado, creada_en, actualizada_en)
                    VALUES (?, ?, ?, ?, 'principal', 'AR', 'America/Argentina/Buenos_Aires',
                            'activa', now(), now())
                    """, branchId, organizationId, "TR-" + tag, "Sucursal tesorería CI " + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.personas
                        (id, nombres, apellidos, tipo_documento, numero_documento,
                         pais_documento, estado, creado_en, actualizado_en)
                    VALUES (?, 'Admin', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                    """, personId, tag, "TR-CI-" + tag);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuarios
                        (id, persona_id, email_login, hash_credencial, estado,
                         mfa_obligatorio, credencial_actualizada_en, creado_en)
                    VALUES (?, ?, ?, 'SYNTHETIC-CI-NOT-A-CREDENTIAL',
                            'activo', false, now(), now())
                    """, userId, personId, "treasury-race-" + tag + "@example.invalid");
            jdbc.update("""
                    INSERT INTO dimension_tech.roles (id, codigo, nombre, nivel, activo)
                    VALUES (?, 'ADMIN', 'Administrador sintético CI', 1, true)
                    ON CONFLICT (codigo) DO NOTHING
                    """, roleId);
            UUID effectiveRoleId = jdbc.queryForObject(
                    "SELECT id FROM dimension_tech.roles WHERE codigo = 'ADMIN'", UUID.class);
            jdbc.update("""
                    INSERT INTO dimension_tech.usuario_roles
                        (id, usuario_id, rol_id, sucursal_id, asignado_por, asignado_en)
                    VALUES (?, ?, ?, NULL, ?, now())
                    """, UUID.randomUUID(), userId, effectiveRoleId, userId);

            for (var account : List.of(
                    new Object[] {sourceId, "SRC"},
                    new Object[] {destinationAId, "DST-A"},
                    new Object[] {destinationBId, "DST-B"})) {
                jdbc.update("""
                        INSERT INTO dimension_tech.tesoreria_cuentas
                            (id, sucursal_id, codigo, nombre, tipo, proveedor, moneda, activa)
                        VALUES (?, ?, ?, ?, 'banco', 'banco', 'ARS', true)
                        """, account[0], branchId, "TR-" + account[1] + "-" + tag,
                        "Cuenta bancaria sintética " + account[1]);
            }
            jdbc.update("""
                    INSERT INTO dimension_tech.tesoreria_movimientos
                        (id, cuenta_tesoreria_id, tipo_movimiento, sentido, importe, moneda,
                         fecha_hora, creado_por, creado_en)
                    VALUES (?, ?, 'saldo_inicial_ci', 'ingreso', 500.00, 'ARS', now(), ?, now())
                    """, UUID.randomUUID(), sourceId, userId);
        });

        AuthService.SessionUser actor = new AuthService.SessionUser(
                UUID.randomUUID(), userId, "treasury-race-" + tag + "@example.invalid", false);
        CyclicBarrier barrier = new CyclicBarrier(2);
        var executor = Executors.newFixedThreadPool(2);
        try {
            var firstCommand = new TreasuryService.BankTransfer(sourceId, destinationAId,
                    new BigDecimal("300.00"), "ARS", "Concurrent transfer A", "race-a-" + tag);
            var secondCommand = new TreasuryService.BankTransfer(sourceId, destinationBId,
                    new BigDecimal("300.00"), "ARS", "Concurrent transfer B", "race-b-" + tag);
            var taskA = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    return transaction.execute(status -> treasury.transferBetweenBanks(actor, firstCommand));
                } catch (ResponseStatusException ex) {
                    return null;
                }
            });
            var taskB = executor.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                try {
                    return transaction.execute(status -> treasury.transferBetweenBanks(actor, secondCommand));
                } catch (ResponseStatusException ex) {
                    return null;
                }
            });

            var resultA = taskA.get(30, TimeUnit.SECONDS);
            var resultB = taskB.get(30, TimeUnit.SECONDS);
            assertNotEquals(resultA == null, resultB == null,
                    "Exactly one concurrent transfer must succeed");
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.transferencias_tesoreria
                     WHERE cuenta_origen_id = ? AND estado = 'CONFIRMADA'
                    """, Integer.class, sourceId));
            assertEquals(2, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.tesoreria_movimientos
                     WHERE transferencia_id IN (
                         SELECT id FROM dimension_tech.transferencias_tesoreria
                          WHERE cuenta_origen_id = ?
                     )
                    """, Integer.class, sourceId));
            assertAmount("200.00", balance(jdbc, sourceId));
            assertAmount("300.00", balance(jdbc, destinationAId)
                    .add(balance(jdbc, destinationBId)));

            // A second race: two operators attempt to link the same bank statement line.
            LocalDate statementDate = LocalDate.now(ZoneId.of("America/Argentina/Buenos_Aires"));
            BankReconciliationService.Reconciliation statement = reconciliationService.create(actor,
                    new BankReconciliationService.CreateCommand(sourceId, statementDate, statementDate,
                            "ARS", new BigDecimal("0.00"), new BigDecimal("500.00"),
                            "RACE-STATEMENT-" + tag, "race-reconciliation-" + tag,
                            "Extracto sintético para prueba de doble emparejamiento",
                            List.of(new BankReconciliationService.StatementLine(
                                    "BANK-UNMATCHED-" + tag, statementDate,
                                    "Saldo inicial no vinculado por referencia",
                                    new BigDecimal("500.00"), "ingreso"))));
            reconciliationId[0] = statement.id();
            var pending = statement.lines().stream()
                    .filter(line -> line.movementId() == null).findFirst().orElseThrow();
            var candidates = reconciliationService.candidates(actor, statement.id(), pending.id());
            assertEquals(1, candidates.size(), "Debe existir un único candidato exacto");
            UUID candidateId = candidates.get(0).id();
            CyclicBarrier matchBarrier = new CyclicBarrier(2);
            var matchA = executor.submit(() -> {
                matchBarrier.await(10, TimeUnit.SECONDS);
                try {
                    transaction.execute(status -> reconciliationService.matchLine(
                            actor, statement.id(), pending.id(), candidateId));
                    return true;
                } catch (ResponseStatusException ex) {
                    return false;
                }
            });
            var matchB = executor.submit(() -> {
                matchBarrier.await(10, TimeUnit.SECONDS);
                try {
                    transaction.execute(status -> reconciliationService.matchLine(
                            actor, statement.id(), pending.id(), candidateId));
                    return true;
                } catch (ResponseStatusException ex) {
                    return false;
                }
            });
            boolean matchedA = matchA.get(30, TimeUnit.SECONDS);
            boolean matchedB = matchB.get(30, TimeUnit.SECONDS);
            assertNotEquals(matchedA, matchedB,
                    "Exactly one concurrent match may claim the statement line and movement");
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.conciliaciones_bancarias_detalles
                     WHERE conciliacion_id = ? AND movimiento_tesoreria_id = ?
                    """, Integer.class, statement.id(), candidateId));
        } finally {
            executor.shutdownNow();
            transaction.executeWithoutResult(status -> {
                if (reconciliationId[0] != null) {
                    jdbc.update("DELETE FROM dimension_tech.conciliaciones_bancarias_detalles WHERE conciliacion_id = ?",
                            reconciliationId[0]);
                    jdbc.update("DELETE FROM dimension_tech.conciliaciones_bancarias WHERE id = ?",
                            reconciliationId[0]);
                }
                // The transfer row points back to both ledger movements. Break the
                // deferred cycle before deleting either side of the relationship.
                jdbc.update("""
                        UPDATE dimension_tech.transferencias_tesoreria
                           SET movimiento_salida_id = NULL, movimiento_entrada_id = NULL
                         WHERE cuenta_origen_id IN (?, ?, ?) OR cuenta_destino_id IN (?, ?, ?)
                        """, sourceId, destinationAId, destinationBId,
                        sourceId, destinationAId, destinationBId);
                jdbc.update("""
                        DELETE FROM dimension_tech.tesoreria_movimientos
                         WHERE cuenta_tesoreria_id IN (?, ?, ?)
                        """, sourceId, destinationAId, destinationBId);
                jdbc.update("""
                        DELETE FROM dimension_tech.transferencias_tesoreria
                         WHERE cuenta_origen_id IN (?, ?, ?) OR cuenta_destino_id IN (?, ?, ?)
                        """, sourceId, destinationAId, destinationBId,
                        sourceId, destinationAId, destinationBId);
                jdbc.update("DELETE FROM dimension_tech.tesoreria_cuentas WHERE id IN (?, ?, ?)",
                        sourceId, destinationAId, destinationBId);
                jdbc.update("DELETE FROM dimension_tech.usuario_roles WHERE usuario_id = ?", userId);
                // Audit rows retain the actor FK; remove only this synthetic user's events.
                jdbc.update("DELETE FROM dimension_tech.auditoria_eventos WHERE actor_usuario_id = ?", userId);
                jdbc.update("DELETE FROM dimension_tech.usuarios WHERE id = ?", userId);
                jdbc.update("DELETE FROM dimension_tech.personas WHERE id = ?", personId);
                jdbc.update("DELETE FROM dimension_tech.sucursales WHERE id = ?", branchId);
                jdbc.update("DELETE FROM dimension_tech.organizaciones WHERE id = ?", organizationId);
            });
        }
    }

    private BigDecimal balance(JdbcTemplate jdbc, UUID accountId) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN sentido = 'ingreso' THEN importe ELSE -importe END), 0)
                  FROM dimension_tech.tesoreria_movimientos
                 WHERE cuenta_tesoreria_id = ?
                """, BigDecimal.class, accountId);
    }

    private void assertAmount(String expected, BigDecimal actual) {
        assertEquals(0, new BigDecimal(expected).compareTo(actual));
    }
}
