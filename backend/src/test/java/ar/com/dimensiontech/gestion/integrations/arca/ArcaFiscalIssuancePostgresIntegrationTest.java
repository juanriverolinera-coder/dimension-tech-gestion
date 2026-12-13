package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import ar.com.dimensiontech.gestion.integrations.arca.ArcaGateway.AuthorizeVoucher;
import ar.com.dimensiontech.gestion.integrations.arca.ArcaGateway.AuthorizationResult;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/** PostgreSQL integration coverage for ARCA note/tax persistence, reservation races and timeout recovery. */
class ArcaFiscalIssuancePostgresIntegrationTest {

    @Test
    void searchesCommercialReferencesAndRequiresAdministration() {
        Fixture f = fixture();
        try {
            UUID document = UUID.randomUUID();
            f.insertFiscalDocument(document, 1, 42, "AUTORIZADO");
            String cae = "12345678901234";
            f.jdbc.update("UPDATE dimension_tech.comprobantes_fiscales SET cae = ? WHERE id = ?", cae, document);
            var auth = mock(ar.com.dimensiontech.gestion.auth.AuthService.class);
            var actor = mock(ar.com.dimensiontech.gestion.auth.AuthService.SessionUser.class);
            when(auth.authenticate("admin")).thenReturn(actor);
            var controller = new ArcaFiscalController(auth, f.jdbc, null, null);
            assertTrue(controller.search("Bearer admin", "00003-00000042").stream().anyMatch(row -> row.id().equals(document)));
            assertTrue(controller.search("Bearer admin", cae).stream().anyMatch(row -> row.id().equals(document)));
            assertTrue(controller.search("Bearer admin", document.toString()).isEmpty());
            doThrow(new ResponseStatusException(org.springframework.http.HttpStatus.FORBIDDEN))
                    .when(auth).requireAdministrator(null);
            assertThrows(ResponseStatusException.class, () -> controller.search(null, cae));
        } finally {
            f.close();
        }
    }

    @Test
    void persistsCreditNoteRelationAndFullOtherTaxBreakdown() {
        Fixture f = fixture();
        try {
            UUID originalId = UUID.randomUUID();
            f.insertFiscalDocument(originalId, 1, 28, "AUTORIZADO");
            ArcaGateway gateway = mock(ArcaGateway.class);
            ArcaFiscalCatalogService catalogs = mock(ArcaFiscalCatalogService.class);
            when(gateway.lastAuthorizedVoucher(3, 3))
                    .thenReturn(new ArcaGateway.LastAuthorizedVoucher(3, 3, 0));
            when(gateway.authorize(any())).thenAnswer(invocation -> {
                AuthorizeVoucher request = invocation.getArgument(0);
                return approved(request.voucherNumber());
            });
            ArcaFiscalIssuanceService service = f.service(gateway, catalogs);
            String key = "credit-note-" + UUID.randomUUID().toString().replace("-", "");
            AuthorizeVoucher voucher = new AuthorizeVoucher(key, 1, 3, 3, 0,
                    LocalDate.now(), "PES", BigDecimal.ONE, "A", "1", "80", "20111111112",
                    new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                    new BigDecimal("21.00"), new BigDecimal("7.80"), new BigDecimal("128.80"),
                    java.util.List.of(new ArcaGateway.VoucherLine("repuesto", BigDecimal.ONE,
                            new BigDecimal("100.00"), new BigDecimal("100.00"),
                            new BigDecimal("21.00"), 5)),
                    java.util.List.of(new ArcaGateway.AssociatedVoucher(originalId, 1, 3, 28)),
                    java.util.List.of(new ArcaGateway.FiscalTax(2, "Ingresos Brutos",
                            new BigDecimal("100.00"), new BigDecimal("7.80"),
                            new BigDecimal("7.80"))));

            var result = service.issue(new ArcaFiscalIssuanceService.EmissionCommand(
                    f.configurationId, f.fiscalPointId, 3, key, voucher));

            assertEquals("AUTORIZADO", result.status());
            assertEquals(1, f.jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.comprobantes_fiscales_relaciones
                     WHERE comprobante_nuevo_id = ? AND comprobante_original_id = ?
                    """, Integer.class, result.fiscalDocumentId(), originalId));
            String request = f.jdbc.queryForObject("""
                    SELECT request_saneado::text FROM dimension_tech.solicitudes_fiscales
                     WHERE comprobante_fiscal_id = ?
                    """, String.class, result.fiscalDocumentId());
            assertTrue(request.contains("\"impTrib\": 7.80") || request.contains("\"impTrib\":7.80"));
            assertTrue(request.contains("\"tributos\""));
            assertTrue(request.contains("\"Ingresos Brutos\""));
            assertTrue(request.contains("\"comprobantesAsociados\""));
            assertTrue(request.contains(originalId.toString()));
        } finally {
            f.close();
        }
    }

    @Test
    void concurrentIssuancesCannotReserveTheSameNextNumber() throws Exception {
        Fixture f = fixture();
        CountDownLatch providerEntered = new CountDownLatch(1);
        CountDownLatch releaseProvider = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            ArcaGateway gateway = mock(ArcaGateway.class);
            ArcaFiscalCatalogService catalogs = mock(ArcaFiscalCatalogService.class);
            when(gateway.lastAuthorizedVoucher(3, 6))
                    .thenReturn(new ArcaGateway.LastAuthorizedVoucher(3, 6, 0));
            when(gateway.authorize(any())).thenAnswer(invocation -> {
                AuthorizeVoucher request = invocation.getArgument(0);
                providerEntered.countDown();
                if (!releaseProvider.await(15, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("test provider latch timed out");
                }
                return approved(request.voucherNumber());
            });
            ArcaFiscalIssuanceService service = f.service(gateway, catalogs);
            var first = executor.submit(() -> service.issue(f.command(6, "race-first-" + UUID.randomUUID())));
            assertTrue(providerEntered.await(10, TimeUnit.SECONDS), "first request should reach provider after reservation");

            var second = executor.submit(() -> {
                try {
                    service.issue(f.command(6, "race-second-" + UUID.randomUUID()));
                    return false;
                } catch (ResponseStatusException expected) {
                    return true;
                }
            });
            assertTrue(second.get(15, TimeUnit.SECONDS), "second concurrent request must be rejected while first is in flight");
            releaseProvider.countDown();
            assertEquals("AUTORIZADO", first.get(20, TimeUnit.SECONDS).status());
            assertEquals(1, f.jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.comprobantes_fiscales
                     WHERE configuracion_fiscal_id = ? AND tipo_comprobante = '6'
                    """, Integer.class, f.configurationId));
            assertEquals(1, f.jdbc.queryForObject("""
                    SELECT ultimo_numero_reservado FROM dimension_tech.secuencias_fiscales
                     WHERE configuracion_fiscal_id = ? AND punto_venta_fiscal_id = ?
                       AND tipo_comprobante = '6'
                    """, Integer.class, f.configurationId, f.fiscalPointId));
            verify(gateway, times(1)).authorize(any());
        } finally {
            releaseProvider.countDown();
            executor.shutdownNow();
            f.close();
        }
    }

    @Test
    void recoversRemoteSuccessAfterTimeoutWithoutResendingAuthorization() {
        Fixture f = fixture();
        try {
            ArcaGateway gateway = mock(ArcaGateway.class);
            ArcaFiscalCatalogService catalogs = mock(ArcaFiscalCatalogService.class);
            when(gateway.lastAuthorizedVoucher(3, 11))
                    .thenReturn(new ArcaGateway.LastAuthorizedVoucher(3, 11, 0));
            when(gateway.authorize(any())).thenThrow(new IllegalStateException("simulated network timeout"));
            when(gateway.consult(3, 11, 1)).thenReturn(approved(1));
            ArcaFiscalIssuanceService service = f.service(gateway, catalogs);
            var initial = service.issue(f.command(11, "timeout-recovery-" + UUID.randomUUID()));

            assertEquals("INCIERTA", initial.status());
            var recovered = service.recover(initial.fiscalDocumentId());

            assertEquals("AUTORIZADO", recovered.status());
            assertEquals("00000000000001", recovered.cae());
            assertEquals(1, f.jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.comprobantes_fiscales
                     WHERE configuracion_fiscal_id = ? AND tipo_comprobante = '11'
                    """, Integer.class, f.configurationId));
            verify(gateway, times(1)).authorize(any());
            verify(gateway, times(1)).consult(3, 11, 1);
        } finally {
            f.close();
        }
    }

    @Test
    void simultaneousRecoveriesUseOnePersistentClaimAndAcceptLateSuccess() throws Exception {
        Fixture f = fixture();
        CountDownLatch consultEntered = new CountDownLatch(1);
        CountDownLatch releaseConsult = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(2);
        try {
            ArcaGateway gateway = mock(ArcaGateway.class);
            ArcaFiscalCatalogService catalogs = mock(ArcaFiscalCatalogService.class);
            when(gateway.lastAuthorizedVoucher(3, 11))
                    .thenReturn(new ArcaGateway.LastAuthorizedVoucher(3, 11, 0));
            when(gateway.authorize(any())).thenThrow(new IllegalStateException("timeout"));
            when(gateway.consult(3, 11, 1)).thenAnswer(invocation -> {
                consultEntered.countDown();
                if (!releaseConsult.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("late response timeout");
                return approved(1);
            });
            ArcaFiscalIssuanceService service = f.service(gateway, catalogs);
            var pending = service.issue(f.command(11, "recover-race-" + UUID.randomUUID()));
            assertEquals("INCIERTA", pending.status());

            var first = executor.submit(() -> service.recover(pending.fiscalDocumentId()));
            assertTrue(consultEntered.await(5, TimeUnit.SECONDS));
            var second = executor.submit(() -> service.recover(pending.fiscalDocumentId()));
            assertEquals("INCIERTA", second.get(5, TimeUnit.SECONDS).status());
            verify(gateway, times(1)).consult(3, 11, 1);

            releaseConsult.countDown();
            assertEquals("AUTORIZADO", first.get(10, TimeUnit.SECONDS).status());
            assertEquals(1, f.jdbc.queryForObject("""
                    SELECT intentos FROM dimension_tech.arca_recuperaciones
                     WHERE comprobante_fiscal_id = ?
                    """, Integer.class, pending.fiscalDocumentId()));
        } finally {
            releaseConsult.countDown();
            executor.shutdownNow();
            f.close();
        }
    }

    @Test
    void prolongedConsultTimeoutIsRecordedAndCanBeRetriedWithoutResending() {
        Fixture f = fixture();
        try {
            ArcaGateway gateway = mock(ArcaGateway.class);
            ArcaFiscalCatalogService catalogs = mock(ArcaFiscalCatalogService.class);
            when(gateway.lastAuthorizedVoucher(3, 11))
                    .thenReturn(new ArcaGateway.LastAuthorizedVoucher(3, 11, 0));
            when(gateway.authorize(any())).thenThrow(new IllegalStateException("authorization timeout"));
            when(gateway.consult(3, 11, 1)).thenThrow(new IllegalStateException("consult timeout"));
            ArcaFiscalIssuanceService service = f.service(gateway, catalogs);
            var pending = service.issue(f.command(11, "long-timeout-" + UUID.randomUUID()));

            assertEquals("INCIERTA", service.recover(pending.fiscalDocumentId()).status());
            assertEquals(1, f.jdbc.queryForObject("""
                    SELECT intentos FROM dimension_tech.arca_recuperaciones
                     WHERE comprobante_fiscal_id = ?
                    """, Integer.class, pending.fiscalDocumentId()));
            f.jdbc.update("""
                    UPDATE dimension_tech.arca_recuperaciones
                       SET proximo_intento_en = now()
                     WHERE comprobante_fiscal_id = ?
                    """, pending.fiscalDocumentId());
            doReturn(approved(1)).when(gateway).consult(3, 11, 1);

            assertEquals("AUTORIZADO", service.recover(pending.fiscalDocumentId()).status());
            verify(gateway, times(1)).authorize(any());
            verify(gateway, times(2)).consult(3, 11, 1);
        } finally {
            f.close();
        }
    }

    @Test
    void realProviderRejectionIsNotConfusedWithVoucherNotFound() {
        Fixture f = fixture();
        try {
            ArcaGateway gateway = mock(ArcaGateway.class);
            ArcaFiscalCatalogService catalogs = mock(ArcaFiscalCatalogService.class);
            when(gateway.lastAuthorizedVoucher(3, 11))
                    .thenReturn(new ArcaGateway.LastAuthorizedVoucher(3, 11, 0));
            when(gateway.authorize(any())).thenAnswer(invocation -> {
                AuthorizeVoucher request = invocation.getArgument(0);
                return new AuthorizationResult("R", request.voucherNumber(), null, null,
                        "10016", "Rechazo fiscal de prueba");
            });
            ArcaFiscalIssuanceService service = f.service(gateway, catalogs);
            var result = service.issue(f.command(11, "real-rejection-" + UUID.randomUUID()));
            assertEquals("RECHAZADO", result.status());
            assertEquals("RECHAZADA", f.jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.arca_recuperaciones
                     WHERE comprobante_fiscal_id = ?
                    """, String.class, result.fiscalDocumentId()));
            verify(gateway, never()).consult(anyInt(), anyInt(), anyLong());
        } finally {
            f.close();
        }
    }

    @Test
    void repeatedIdempotencyKeyReturnsSameAuthorizationWithoutSecondProviderCall() {
        Fixture f = fixture();
        try {
            ArcaGateway gateway = mock(ArcaGateway.class);
            ArcaFiscalCatalogService catalogs = mock(ArcaFiscalCatalogService.class);
            when(gateway.lastAuthorizedVoucher(3, 11))
                    .thenReturn(new ArcaGateway.LastAuthorizedVoucher(3, 11, 0));
            when(gateway.authorize(any())).thenAnswer(invocation -> {
                AuthorizeVoucher request = invocation.getArgument(0);
                return approved(request.voucherNumber());
            });
            ArcaFiscalIssuanceService service = f.service(gateway, catalogs);
            String key = "repeat-key-" + UUID.randomUUID();
            var first = service.issue(f.command(11, key));
            var repeated = service.issue(f.command(11, key));
            assertEquals(first.fiscalDocumentId(), repeated.fiscalDocumentId());
            assertEquals(first.voucherNumber(), repeated.voucherNumber());
            assertEquals("AUTORIZADO", repeated.status());
            verify(gateway, times(1)).authorize(any());
        } finally {
            f.close();
        }
    }

    @Test
    void mismatchedReturnedNumberCannotBeStoredAsAuthorized() {
        Fixture f = fixture();
        try {
            ArcaGateway gateway = mock(ArcaGateway.class);
            ArcaFiscalCatalogService catalogs = mock(ArcaFiscalCatalogService.class);
            when(gateway.lastAuthorizedVoucher(3, 11))
                    .thenReturn(new ArcaGateway.LastAuthorizedVoucher(3, 11, 0));
            when(gateway.authorize(any())).thenReturn(approved(99));
            ArcaFiscalIssuanceService service = f.service(gateway, catalogs);
            var result = service.issue(f.command(11, "wrong-number-" + UUID.randomUUID()));
            assertEquals("INCIERTA", result.status());
            assertNull(result.cae());
        } finally {
            f.close();
        }
    }

    private static AuthorizationResult approved(long number) {
        return new AuthorizationResult("A", number,
                String.format("%014d", number), LocalDate.now().plusDays(10), null, null);
    }

    private Fixture fixture() {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(),
                "SCHEMA_TEST_DB_URL is configured by backend CI");
        DriverManagerDataSource ds = new DriverManagerDataSource(url,
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        Fixture f = new Fixture(jdbc, tx);
        f.open();
        return f;
    }

    private static final class Fixture {
        private final JdbcTemplate jdbc;
        private final TransactionTemplate tx;
        private final String tag = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        private final UUID organizationId = UUID.randomUUID();
        private final UUID personId = UUID.randomUUID();
        private final UUID userId = UUID.randomUUID();
        private final UUID configurationId = UUID.randomUUID();
        private final UUID fiscalPointId = UUID.randomUUID();

        private Fixture(JdbcTemplate jdbc, TransactionTemplate tx) {
            this.jdbc = jdbc;
            this.tx = tx;
        }

        private void open() {
            tx.executeWithoutResult(status -> {
                Integer existingInstallation = jdbc.queryForObject(
                        "SELECT count(*) FROM dimension_tech.arca_instalacion_configuracion WHERE id = 1",
                        Integer.class);
                Assumptions.assumeTrue(existingInstallation != null && existingInstallation == 0,
                        "ARCA integration fixture requires an isolated installation configuration row");
                jdbc.update("""
                        INSERT INTO dimension_tech.organizaciones
                            (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                        VALUES (?, ?, 'empresa', 'AR', 'activa', now(), now())
                        """, organizationId, "ARCA PG " + tag);
                jdbc.update("""
                        INSERT INTO dimension_tech.personas
                            (id, nombres, apellidos, tipo_documento, numero_documento,
                             pais_documento, estado, creado_en, actualizado_en)
                        VALUES (?, 'Fixture', ?, 'OTRO', ?, 'AR', 'activo', now(), now())
                        """, personId, tag, "ARCA-" + tag);
                jdbc.update("""
                        INSERT INTO dimension_tech.usuarios
                            (id, persona_id, email_login, hash_credencial, estado,
                             mfa_obligatorio, credencial_actualizada_en, creado_en)
                        VALUES (?, ?, ?, 'SYNTHETIC-TEST-ONLY', 'activo', false, now(), now())
                        """, userId, personId, "arca-pg-" + tag + "@example.invalid");
                jdbc.update("""
                        INSERT INTO dimension_tech.configuracion_fiscal
                            (id, organizacion_id, cuit_emisor, regimen, ambiente, moneda_base,
                             vigente_desde, estado, configurada_por, creada_en)
                        VALUES (?, ?, '20111111112', 'GENERAL', 'HOMOLOGACION', 'ARS',
                                current_date - 1, 'ACTIVA', ?, now())
                        """, configurationId, organizationId, userId);
                jdbc.update("""
                        INSERT INTO dimension_tech.puntos_venta_fiscales
                            (id, configuracion_fiscal_id, numero_punto_venta, modalidad,
                             ambiente, vigente_desde, activo)
                        VALUES (?, ?, 3, 'CAE', 'HOMOLOGACION', current_date - 1, true)
                        """, fiscalPointId, configurationId);
                String secretSuffix = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "");
                jdbc.update("""
                        INSERT INTO dimension_tech.arca_instalacion_configuracion
                            (id, cuit_emisor, punto_venta, ambiente,
                             certificado_secret_ref, clave_privada_secret_ref,
                             certificado_valido_hasta, certificado_cuit,
                             certificado_verificado, clave_verificada, wsaa_verificado,
                             wsfev1_verificado, estado, emision_habilitada)
                        VALUES (1, '20111111112', 3, 'HOMOLOGACION',
                                ?, ?, now() + interval '30 days', '20111111112',
                                true, true, true, true, 'VERIFICADA', true)
                        """, "jceks://sha256/" + secretSuffix.substring(0, 64),
                        "jceks://sha256/" + UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", ""));
            });
        }

        private void insertFiscalDocument(UUID id, int type, long number, String state) {
            jdbc.update("""
                    INSERT INTO dimension_tech.comprobantes_fiscales
                        (id, configuracion_fiscal_id, punto_venta_fiscal_id, tipo_comprobante,
                         numero_comprobante, fecha_emision, moneda, tipo_cambio, neto, exento,
                         no_gravado, impuestos, total, estado, creado_en, autorizado_en)
                    VALUES (?, ?, ?, ?, ?, current_date, 'PES', 1, 100, 0, 0, 21, 121,
                            ?, now(), CASE WHEN ? = 'AUTORIZADO' THEN now() ELSE NULL END)
                    """, id, configurationId, fiscalPointId, Integer.toString(type), number, state, state);
        }

        private ArcaFiscalIssuanceService service(ArcaGateway gateway, ArcaFiscalCatalogService catalogs) {
            return new ArcaFiscalIssuanceService(jdbc, gateway, catalogs,
                    new DataSourceTransactionManager(jdbc.getDataSource()));
        }

        private ArcaFiscalIssuanceService.EmissionCommand command(int voucherType, String key) {
            AuthorizeVoucher voucher = new AuthorizeVoucher(key, 1, 3, voucherType, 0,
                    LocalDate.now(), "PES", BigDecimal.ONE, voucherType == 6 ? "B" : "C", "5", "99", "0",
                    BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                    BigDecimal.ZERO, BigDecimal.ZERO, java.util.List.of());
            return new ArcaFiscalIssuanceService.EmissionCommand(
                    configurationId, fiscalPointId, 3, key, voucher);
        }

        private void close() {
            tx.executeWithoutResult(status -> {
                jdbc.update("DELETE FROM dimension_tech.comprobantes_fiscales_relaciones WHERE comprobante_nuevo_id IN (SELECT id FROM dimension_tech.comprobantes_fiscales WHERE configuracion_fiscal_id = ?) OR comprobante_original_id IN (SELECT id FROM dimension_tech.comprobantes_fiscales WHERE configuracion_fiscal_id = ?)", configurationId, configurationId);
                jdbc.update("DELETE FROM dimension_tech.arca_recuperaciones WHERE comprobante_fiscal_id IN (SELECT id FROM dimension_tech.comprobantes_fiscales WHERE configuracion_fiscal_id = ?)", configurationId);
                jdbc.update("DELETE FROM dimension_tech.solicitudes_fiscales WHERE comprobante_fiscal_id IN (SELECT id FROM dimension_tech.comprobantes_fiscales WHERE configuracion_fiscal_id = ?)", configurationId);
                jdbc.update("DELETE FROM dimension_tech.comprobantes_fiscales WHERE configuracion_fiscal_id = ?", configurationId);
                jdbc.update("DELETE FROM dimension_tech.secuencias_fiscales WHERE configuracion_fiscal_id = ?", configurationId);
                jdbc.update("DELETE FROM dimension_tech.puntos_venta_fiscales WHERE id = ?", fiscalPointId);
                jdbc.update("DELETE FROM dimension_tech.configuracion_fiscal WHERE id = ?", configurationId);
                jdbc.update("DELETE FROM dimension_tech.arca_instalacion_configuracion WHERE id = 1");
                jdbc.update("DELETE FROM dimension_tech.usuarios WHERE id = ?", userId);
                jdbc.update("DELETE FROM dimension_tech.personas WHERE id = ?", personId);
                jdbc.update("DELETE FROM dimension_tech.organizaciones WHERE id = ?", organizationId);
            });
        }
    }
}
