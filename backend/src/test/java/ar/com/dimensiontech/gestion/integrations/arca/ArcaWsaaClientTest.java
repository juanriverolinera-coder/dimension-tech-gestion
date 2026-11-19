package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.integrations.SecretProvider;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import static org.mockito.Mockito.mock;

import java.time.Instant;
import org.junit.jupiter.api.Test;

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
    void wrapsCmsInSoapLoginCmsRequest() {
        String soap = ArcaWsaaClient.soapRequest("-----BEGIN CMS-----\nabc\n-----END CMS-----");
        assertTrue(soap.contains("<wsaa:loginCms>"));
        assertTrue(soap.contains("<wsaa:in0><![CDATA[-----BEGIN CMS-----"));
    }
}
