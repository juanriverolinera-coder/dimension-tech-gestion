package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.integrations.SecretProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

class ArcaWsfeClientTest {
    private ArcaWsaaClient wsaa;
    private SecretProvider secrets;
    private ArcaWsfeClient client;

    @BeforeEach
    void setUp() {
        wsaa = mock(ArcaWsaaClient.class);
        secrets = mock(SecretProvider.class);
        var arca = new IntegrationProperties.Arca(true, "sandbox",
                "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT");
        client = new ArcaWsfeClient(RestClient.builder(),
                new IntegrationProperties(arca, null), secrets, wsaa);
    }

    @Test
    void refusesVatInvoiceWithoutRateBreakdownBeforeRequestingTicket() {
        var command = new ArcaGateway.AuthorizeVoucher("sale-1", 1, 1, 1, 1,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "1", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), BigDecimal.ZERO, new BigDecimal("121.00"), List.of());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> client.authorize(command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(wsaa, secrets);
    }

    @Test
    void refusesAdditionalTaxesUntilTheirDetailedBreakdownIsImplemented() {
        var command = new ArcaGateway.AuthorizeVoucher("sale-2", 1, 1, 1, 1,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "1", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), new BigDecimal("7.80"), new BigDecimal("128.80"), List.of(
                    new ArcaGateway.VoucherLine("repuesto", BigDecimal.ONE,
                            new BigDecimal("100.00"), new BigDecimal("100.00"),
                            new BigDecimal("21.00"), 5)));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> client.authorize(command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(wsaa, secrets);
    }
    @Test
    void blocksProductionWsfeEndpointEvenWhenSandboxIsEnabled() {
        var arca = new IntegrationProperties.Arca(true, "sandbox",
                "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                "https://servicios1.afip.gov.ar/wsfev1/service.asmx",
                "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT");
        var productionEndpointClient = new ArcaWsfeClient(RestClient.builder(),
                new IntegrationProperties(arca, null), secrets, wsaa);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> productionEndpointClient.lastAuthorizedVoucher(1, 1));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
        verifyNoInteractions(wsaa, secrets);
    }

    @Test
    void queriesLastAuthorizedVoucherThroughSandboxSoap() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        when(wsaa.accessTicket("wsfe")).thenReturn(new ArcaWsaaClient.Ticket(
                "ticket-token", "ticket-sign", java.time.Instant.now().plusSeconds(3600)));
        when(secrets.requireSecret("ARCA_CUIT")).thenReturn("20111111112");
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><FECompUltimoAutorizadoResponse xmlns="http://ar.gov.afip.dif.FEV1/">
                    <FECompUltimoAutorizadoResult><PtoVta>3</PtoVta><CbteTipo>1</CbteTipo><CbteNro>27</CbteNro></FECompUltimoAutorizadoResult>
                  </FECompUltimoAutorizadoResponse></soap:Body>
                </soap:Envelope>
                """;
        server.expect(requestTo("https://wswhomo.afip.gov.ar/wsfev1/service.asmx"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("<ar:FECompUltimoAutorizado>")))
                .andRespond(withSuccess(response, MediaType.TEXT_XML));
        var client = new ArcaWsfeClient(builder,
                new IntegrationProperties(new IntegrationProperties.Arca(true, "sandbox",
                        "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                        "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                        "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT"), null),
                secrets, wsaa);

        var result = client.lastAuthorizedVoucher(3, 1);

        assertEquals(27L, result.number());
        server.verify();
    }

    @Test
    void submitsSingleVoucherWithExplicitReceiverVatCondition() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        when(wsaa.accessTicket("wsfe")).thenReturn(new ArcaWsaaClient.Ticket(
                "ticket-token", "ticket-sign", java.time.Instant.now().plusSeconds(3600)));
        when(secrets.requireSecret("ARCA_CUIT")).thenReturn("20111111112");
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><FECAESolicitarResponse xmlns="http://ar.gov.afip.dif.FEV1/">
                    <FECAESolicitarResult><FeDetResp><FECAEDetResponse>
                      <Resultado>A</Resultado><CAE>74123456789012</CAE><CAEFchVto>20261201</CAEFchVto>
                    </FECAEDetResponse></FeDetResp></FECAESolicitarResult>
                  </FECAESolicitarResponse></soap:Body>
                </soap:Envelope>
                """;
        server.expect(requestTo("https://wswhomo.afip.gov.ar/wsfev1/service.asmx"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("<ar:CondicionIVAReceptorId>1</ar:CondicionIVAReceptorId>")))
                .andExpect(content().string(containsString("<ar:AlicIva>")))
                .andRespond(withSuccess(response, MediaType.TEXT_XML));
        var client = new ArcaWsfeClient(builder,
                new IntegrationProperties(new IntegrationProperties.Arca(true, "sandbox",
                        "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                        "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                        "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT"), null),
                secrets, wsaa);
        var command = new ArcaGateway.AuthorizeVoucher("sale-3", 1, 3, 1, 28,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "1", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), BigDecimal.ZERO, new BigDecimal("121.00"), List.of(
                    new ArcaGateway.VoucherLine("repuesto", BigDecimal.ONE,
                            new BigDecimal("100.00"), new BigDecimal("100.00"),
                            new BigDecimal("21.00"), 5)));

        var result = client.authorize(command);

        assertEquals("A", result.result());
        assertEquals("74123456789012", result.cae());
        assertEquals(LocalDate.of(2026, 12, 1), result.caeDueDate());
        server.verify();
    }

}
