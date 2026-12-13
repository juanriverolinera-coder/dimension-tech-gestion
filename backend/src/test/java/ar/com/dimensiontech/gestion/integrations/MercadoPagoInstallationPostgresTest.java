package ar.com.dimensiontech.gestion.integrations;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.integrations.mercadopago.MercadoPagoInstallation;
import ar.com.dimensiontech.gestion.integrations.mercadopago.MercadoPagoInstallationController;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointTerminalAssignmentService;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointTerminalController;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointTerminalDiscoveryService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MercadoPagoInstallationPostgresTest {
    @TempDir Path data;

    @Test
    void configuresAndLinksBothEnvironmentsWithDeploymentFlagsOff() throws Exception {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        assumeTrue(url != null && !url.isBlank());
        var source = new DriverManagerDataSource(url, System.getenv("SCHEMA_TEST_DB_USER"), System.getenv("SCHEMA_TEST_DB_PASSWORD"));
        var jdbc = new JdbcTemplate(source);
        var vault = new JceksInstallationSecretStore("", "", data.toString());
        var builder = RestClient.builder();
        var remote = MockRestServiceServer.bindTo(builder).build();
        remote.expect(requestTo("https://api.mercadopago.com/users/me"))
                .andExpect(header("Authorization", "Bearer APP_USR-real-en-sandbox"))
                .andRespond(withSuccess("{\"id\":1234104,\"tags\":[]}", MediaType.APPLICATION_JSON));
        remote.expect(requestTo("https://api.mercadopago.com/users/me"))
                .andExpect(header("Authorization", "Bearer APP_USR-cuenta-de-prueba"))
                .andRespond(withSuccess("{\"id\":1234104,\"tags\":[\"test_user\"]}", MediaType.APPLICATION_JSON));
        expectProvider(remote, "TEST-", 1234106L, "POINT__TEST");
        expectProvider(remote, "APP_USR-", 1234105L, "POINT__REAL");

        var installation = new MercadoPagoInstallation(jdbc, vault, builder);
        var properties = new IntegrationProperties(null, new IntegrationProperties.MercadoPago(false, "sandbox",
                null, null, null, null, null));
        var auth = mock(AuthService.class);
        var actor = mock(AuthService.SessionUser.class);
        when(auth.authenticate("fixture")).thenReturn(actor);
        var discovery = new PointTerminalDiscoveryService(builder, properties, vault::require);
        var assignments = new PointTerminalAssignmentService(jdbc, auth, properties);
        ReflectionTestUtils.setField(discovery, "installation", installation);
        ReflectionTestUtils.setField(assignments, "installation", installation);
        var http = MockMvcBuilders.standaloneSetup(new MercadoPagoInstallationController(installation, auth),
                new PointTerminalController(discovery, assignments, auth,
                        new ar.com.dimensiontech.gestion.configuration.PaymentRoutingService(jdbc))).build();
        String path = "/api/v1/admin/integrations/mercado-pago";
        String terminals = "/api/v1/point-terminals";
        String bearer = "Bearer fixture";

        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            UUID branch = createBranch(jdbc);
            UUID box = jdbc.queryForObject("SELECT id FROM dimension_tech.cajas WHERE sucursal_id = ?", UUID.class, branch);
            assertDoesNotThrow(() -> {
                http.perform(put(path + "/credentials").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("TEST-", "production")))
                        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("El Access Token no corresponde al entorno seleccionado"));
                http.perform(put(path + "/credentials").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("APP_USR-", "sandbox").replace("APP_USR-acceso-sintetico", "APP_USR-real-en-sandbox")))
                        .andExpect(status().isOk());
                http.perform(post(path + "/verify").header("Authorization", bearer)).andExpect(status().isUnprocessableEntity());
                http.perform(put(path + "/credentials").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("APP_USR-", "sandbox").replace("APP_USR-acceso-sintetico", "APP_USR-cuenta-de-prueba")))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.environment").value("sandbox"));
                http.perform(post(path + "/verify").header("Authorization", bearer))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(true));
                for (String mode : new String[]{"sandbox", "production"}) {
                    boolean production = mode.equals("production");
                    String prefix = production ? "APP_USR-" : "TEST-";
                    String terminal = production ? "POINT__REAL" : "POINT__TEST";
                    http.perform(put(path + "/credentials").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                            .content(credentials(prefix, mode))).andExpect(status().isOk())
                            .andExpect(jsonPath("$.environment").value(mode)).andExpect(jsonPath("$.credentialsStored").value(true));
                    http.perform(get(terminals).header("Authorization", bearer)).andExpect(status().isConflict());
                    if (production) {
                        http.perform(post(path + "/verify").header("Authorization", bearer))
                                .andExpect(status().isOk()).andExpect(jsonPath("$.verified").value(true));
                    }
                    http.perform(put(path + "/enabled").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"enabled\":true}")).andExpect(status().isOk())
                            .andExpect(jsonPath("$.verified").value(true)).andExpect(jsonPath("$.enabled").value(true));
                    http.perform(get(path).header("Authorization", bearer)).andExpect(status().isOk())
                            .andExpect(content().json("""
                                    {"credentialsStored":true,"verified":true,"enabled":true,"environment":"%s"}
                                    """.formatted(mode), org.springframework.test.json.JsonCompareMode.STRICT));
                    http.perform(get(terminals).header("Authorization", bearer)).andExpect(status().isOk())
                            .andExpect(jsonPath("$.terminals[0].id").value(terminal));
                    if (!production) {
                        UUID method = jdbc.queryForObject("""
                                SELECT id FROM dimension_tech.medios_pago WHERE codigo = 'MERCADO_PAGO_QR'
                                """, UUID.class);
                        UUID account = UUID.randomUUID();
                        jdbc.update("""
                                INSERT INTO dimension_tech.tesoreria_cuentas
                                    (id, sucursal_id, codigo, nombre, tipo, moneda, activa)
                                VALUES (?, ?, 'POINT-MANUAL-CI', 'Cuenta Point', 'billetera', 'ARS', true)
                                """, account, branch);
                        String payload = """
                                {"terminalId":"PAX_A910__001","model":"Point Air","branchId":"%s",
                                 "boxId":"%s","methodId":"%s","accountId":"%s"}
                                """.formatted(branch, box, method, account);
                        http.perform(post(terminals + "/manual").header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON).content(payload.replace("PAX_A910__001", " ")))
                                .andExpect(status().isBadRequest());
                        http.perform(post(terminals + "/manual").header("Authorization", bearer)
                                .contentType(MediaType.APPLICATION_JSON).content(payload))
                                .andExpect(status().isCreated()).andExpect(jsonPath("$.state").value("MANUAL"));
                        assertEquals(account, jdbc.queryForObject("""
                                SELECT cuenta_tesoreria_id FROM dimension_tech.medios_pago_cuentas
                                WHERE sucursal_id = ? AND medio_pago_id = ? AND activo
                                """, UUID.class, branch, method));
                        http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                                .delete(terminals + "/PAX_A910__001/link").header("Authorization", bearer))
                                .andExpect(status().isNoContent());
                    }
                    http.perform(post(terminals + "/" + terminal + "/link").header("Authorization", bearer)
                            .contentType(MediaType.APPLICATION_JSON).content("""
                                    {"branchId":"%s","boxId":"%s"}
                                    """.formatted(branch, box))).andExpect(status().isCreated());
                    http.perform(get(terminals + "/assignments").header("Authorization", bearer))
                            .andExpect(status().isOk()).andExpect(jsonPath("$[0].terminalId").value(terminal));
                    assertEquals(prefix + "acceso-sintetico", vault.require(installation.resolve(null).accessTokenSecretReference()));
                }
            });
        });
        remote.verify();
        assertEquals(PosixFilePermissions.fromString("rw-------"),
                Files.getPosixFilePermissions(data.resolve("secrets/integraciones.jceks")));
    }

    private static String credentials(String prefix, String environment) {
        return """
                {"accessToken":"%sacceso-sintetico","publicKey":"%spublica-sintetica","environment":"%s"}
                """.formatted(prefix, prefix, environment);
    }

    private static void expectProvider(MockRestServiceServer remote, String prefix, long account, String terminal) {
        remote.expect(requestTo("https://api.mercadopago.com/users/me"))
                .andExpect(header("Authorization", "Bearer " + prefix + "acceso-sintetico"))
                .andRespond(withSuccess("{\"id\":" + account + "}", MediaType.APPLICATION_JSON));
        remote.expect(org.springframework.test.web.client.ExpectedCount.twice(),
                        requestTo("https://api.mercadopago.com/terminals/v1/list?offset=0&limit=50"))
                .andExpect(header("Authorization", "Bearer " + prefix + "acceso-sintetico"))
                .andRespond(withSuccess("""
                        {"data":{"terminals":[{"id":"%s","operating_mode":"PDV"}]}}
                        """.formatted(terminal), MediaType.APPLICATION_JSON));
    }

    private UUID createBranch(JdbcTemplate jdbc) {
        var organization = UUID.randomUUID();
        var branch = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                VALUES (?, 'Point CI', 'EMPRESA', 'AR', 'ACTIVA', now(), now())
                """, organization);
        jdbc.update("""
                INSERT INTO dimension_tech.sucursales (id, organizacion_id, codigo, nombre, tipo, pais,
                    zona_horaria, estado, creada_en, actualizada_en)
                VALUES (?, ?, 'POINT-CI', 'Caseros', 'LOCAL', 'AR', 'America/Argentina/Buenos_Aires', 'ACTIVO', now(), now())
                """, branch, organization);
        jdbc.query("SELECT dimension_tech.asegurar_caja_pos_principales(?)", rs -> null, branch);
        return branch;
    }
}
