package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.integrations.InstallationSecretStore;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.math.BigInteger;
import java.net.SocketTimeoutException;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

@ExtendWith(OutputCaptureExtension.class)
class ArcaVerificationPostgresTest {
    @Test
    void renewalShowsAndAuditsOnlySafeDiagnosticsWithoutReplacingCredentials(CapturedOutput output) throws Exception {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        assumeTrue(url != null && !url.isBlank());
        var source = new DriverManagerDataSource(url, System.getenv("SCHEMA_TEST_DB_USER"), System.getenv("SCHEMA_TEST_DB_PASSWORD"));
        var jdbc = new JdbcTemplate(source);
        var store = mock(InstallationSecretStore.class);
        var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var name = new X500Name("CN=DimensionTechHomo,serialNumber=CUIT 20111111112");
        var now = Instant.now();
        var cert = new JcaX509v3CertificateBuilder(name, BigInteger.ONE, Date.from(now.minusSeconds(60)),
                Date.from(now.plusSeconds(3600)), name, keys.getPublic())
                .build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate()));
        when(store.require("jceks://sha256/newcert")).thenReturn(pem("CERTIFICATE", cert.getEncoded()));
        when(store.require("jceks://sha256/newkey")).thenReturn(pem("PRIVATE KEY", keys.getPrivate().getEncoded()));

        String login = "https://wsaahomo.afip.gov.ar/ws/services/LoginCms";
        String invoices = "https://wswhomo.afip.gov.ar/wsfev1/service.asmx";
        var config = new IntegrationProperties(new IntegrationProperties.Arca(false, "sandbox", login, invoices,
                null, null, null), null);
        var builder = RestClient.builder();
        var remote = MockRestServiceServer.bindTo(builder).build();
        remote.expect(requestTo(login)).andRespond(withServerError().contentType(MediaType.TEXT_XML).body("""
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/"><soap:Body>
                <soap:Fault><faultcode>coe.notAuthorized</faultcode>
                <faultstring>Certificado no autorizado para wsfe&#10;token=secreto-prueba</faultstring>
                <detail>contenido-privado</detail></soap:Fault></soap:Body></soap:Envelope>
                """));
        remote.expect(requestTo(login)).andRespond(withSuccess("""
                <Envelope><loginCmsReturn><![CDATA[<ticket><expirationTime>%s</expirationTime>
                <credentials><token>token-privado</token><sign>firma-privada</sign></credentials>
                </ticket>]]></loginCmsReturn></Envelope>
                """.formatted(now.plusSeconds(3600)), MediaType.TEXT_XML));
        remote.expect(requestTo(invoices)).andRespond(withSuccess("""
                <Envelope><FECompUltimoAutorizadoResult><Errors><Err><Code>10016</Code>
                <Msg>Punto de venta inexistente para CUIT 20111111112</Msg></Err></Errors>
                </FECompUltimoAutorizadoResult></Envelope>
                """, MediaType.TEXT_XML));
        remote.expect(requestTo(login)).andRespond(withException(new SocketTimeoutException("contenido-privado")));
        var wsaa = new ArcaWsaaClient(builder, config, null);
        var service = new ArcaInstallationRemoteVerificationService(jdbc, store, wsaa,
                new ArcaWsfeClient(builder, config, null, wsaa));
        var auth = mock(AuthService.class);
        var http = MockMvcBuilders.standaloneSetup(new ArcaInstallationAdminController(auth, null, null, service)).build();

        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            assertEquals(2, jdbc.queryForObject("""
                    SELECT count(*) FROM information_schema.columns
                    WHERE table_schema = 'dimension_tech' AND table_name = 'arca_configuracion_auditoria'
                      AND column_name IN ('evento', 'resultado') AND character_maximum_length = 120
                    """, Integer.class));
            jdbc.update("""
                    INSERT INTO dimension_tech.arca_instalacion_configuracion
                    (id, cuit_emisor, punto_venta, certificado_secret_ref, clave_privada_secret_ref,
                     certificado_pendiente_secret_ref, clave_privada_pendiente_secret_ref)
                    VALUES (1, '20111111112', 3, 'jceks://sha256/oldcert', 'jceks://sha256/oldkey',
                            'jceks://sha256/newcert', 'jceks://sha256/newkey')
                    """);
            for (String reason : new String[] {
                    "WSAA · coe.notAuthorized · Certificado no autorizado para wsfe [dato protegido]",
                    "WSFEv1 · 10016 · Punto de venta inexistente para CUIT [dato]",
                    "WSAA · Se agotó el tiempo de espera de la conexión"}) {
                assertDoesNotThrow(() -> {
                    http.perform(post("/api/v1/admin/integrations/arca/verify").header("Authorization", "Bearer admin"))
                            .andExpect(status().isBadGateway()).andExpect(jsonPath("$.message").value(reason));
                });
                assertTrue(output.getAll().contains(reason));
                assertEquals(1, jdbc.queryForObject("""
                        SELECT count(*) FROM dimension_tech.arca_configuracion_auditoria
                        WHERE evento = 'RENOVACION_CERTIFICADO_VERIFICACION_ERROR'
                          AND resultado = 'ERROR' AND detalle_saneado = ?
                        """, Integer.class, reason));
            }
            assertEquals("jceks://sha256/oldcert", jdbc.queryForObject("""
                    SELECT certificado_secret_ref FROM dimension_tech.arca_instalacion_configuracion WHERE id = 1
                    """, String.class));
        });
        remote.verify();
        assertFalse(output.getAll().contains("secreto-prueba"));
        assertFalse(output.getAll().contains("contenido-privado"));
    }

    private static String pem(String type, byte[] bytes) {
        return "-----BEGIN " + type + "-----\n" + Base64.getMimeEncoder().encodeToString(bytes)
                + "\n-----END " + type + "-----\n";
    }
}
