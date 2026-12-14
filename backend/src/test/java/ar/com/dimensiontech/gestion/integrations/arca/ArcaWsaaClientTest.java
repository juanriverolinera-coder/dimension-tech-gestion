package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.integrations.SecretProvider;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.Map;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class ArcaWsaaClientTest {
    @Test
    void buildsTicketRequestWithTenMinuteWindowAndWsfeService() {
        Instant now = Instant.parse("2026-11-18T15:00:00Z");
        String tra = ArcaWsaaClient.buildLoginTicketRequest("wsfe", now);

        assertTrue(tra.contains("<service>wsfe</service>"));
        assertTrue(tra.contains("<generationTime>2026-11-18T11:50:00</generationTime>"));
        assertTrue(tra.contains("<expirationTime>2026-11-18T12:10:00</expirationTime>"));
        assertTrue(tra.contains("<uniqueId>1795014000</uniqueId>"));
    }

    @Test
    void parsesSoapLoginCmsReturnAndTicketExpiration() throws Exception {
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><loginCmsResponse>
                    <loginCmsReturn><![CDATA[
                      <loginTicketResponse version="1.0">
                        <header><expirationTime>2026-11-19T01:00:00.000-03:00</expirationTime></header>
                        <credentials><token>token-test</token><sign>sign-test</sign></credentials>
                      </loginTicketResponse>
                    ]]></loginCmsReturn>
                  </loginCmsResponse></soap:Body>
                </soap:Envelope>
                """;

        ArcaWsaaClient.Ticket ticket = ArcaWsaaClient.parseTicket(response);

        assertEquals("token-test", ticket.token());
        assertEquals("sign-test", ticket.sign());
        assertEquals(Instant.parse("2026-11-19T04:00:00Z"), ticket.expiresAt());
    }

    @Test
    void rejectsMalformedOrIncompleteTicket() {
        assertThrows(Exception.class, () -> ArcaWsaaClient.parseTicket("<Envelope/>"));
    }

    @Test
    void remoteVerificationRejectsNonHomologationHostEvenWhenIntegrationIsDisabled() {
        var arca = new IntegrationProperties.Arca(false, "sandbox",
                "https://servicios1.afip.gov.ar/ws/services/LoginCms",
                "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                null, null, null);
        var client = new ArcaWsaaClient(RestClient.builder(),
                new IntegrationProperties(arca, null), mock(SecretProvider.class));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> client.accessTicketForVerification("wsfe", "not-a-certificate", "not-a-key"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }

    @Test
    void wrapsOnlyBase64InSoapLoginCmsRequest() {
        String soap = ArcaWsaaClient.soapRequest("AQ+/AA==");
        assertTrue(soap.contains("<wsaa:loginCms><wsaa:in0>AQ+/AA==</wsaa:in0></wsaa:loginCms>"));
    }

    @Test
    void sendsSingleLineBase64WithValidCmsSignatureForBothLoginPaths() throws Exception {
        var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var name = new X500Name("CN=WSAA Test");
        var now = Instant.now();
        var cert = new JcaX509v3CertificateBuilder(name, BigInteger.ONE, Date.from(now.minusSeconds(60)),
                Date.from(now.plusSeconds(3600)), name, keys.getPublic())
                .build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate()));
        var secrets = Map.of("cert", pem("CERTIFICATE", cert.getEncoded()),
                "key", pem("PRIVATE KEY", keys.getPrivate().getEncoded()));
        String endpoint = "https://wsaahomo.afip.gov.ar/ws/services/LoginCms";
        var arca = new IntegrationProperties.Arca(true, "sandbox", endpoint, null, "cert", "key", null);
        var builder = RestClient.builder();
        var server = MockRestServiceServer.bindTo(builder).build();
        server.expect(ExpectedCount.twice(), requestTo(endpoint)).andExpect(request -> assertDoesNotThrow(() -> {
            String soap = ((MockClientHttpRequest) request).getBodyAsString(StandardCharsets.UTF_8);
            var root = ArcaWsaaClient.parseXml(soap).getDocumentElement();
            String payload = ArcaWsaaClient.firstElementByLocalName(root, "in0").getTextContent();
            byte[] encoded = Base64.getDecoder().decode(payload);
            assertEquals(payload, Base64.getEncoder().encodeToString(encoded));
            var signed = new CMSSignedData(encoded);
            var signer = signed.getSignerInfos().getSigners().iterator().next();
            assertTrue(signer.verify(new JcaSimpleSignerInfoVerifierBuilder().build(cert)));
            String tra = new String((byte[]) signed.getSignedContent().getContent(), StandardCharsets.UTF_8);
            assertTrue(tra.contains("<service>wsfe</service>"));
        })).andRespond(withSuccess("""
                <Envelope><loginCmsReturn><![CDATA[<ticket><expirationTime>%s</expirationTime>
                <credentials><token>test</token><sign>test</sign></credentials>
                </ticket>]]></loginCmsReturn></Envelope>
                """.formatted(now.plusSeconds(3600)), MediaType.TEXT_XML));
        var client = new ArcaWsaaClient(builder, new IntegrationProperties(arca, null), secrets::get);
        client.accessTicket("wsfe");
        client.accessTicketForVerification("wsfe", secrets.get("cert"), secrets.get("key"));
        server.verify();
    }

    private static String pem(String type, byte[] bytes) {
        return "-----BEGIN " + type + "-----\n" + Base64.getMimeEncoder().encodeToString(bytes)
                + "\n-----END " + type + "-----\n";
    }
}
