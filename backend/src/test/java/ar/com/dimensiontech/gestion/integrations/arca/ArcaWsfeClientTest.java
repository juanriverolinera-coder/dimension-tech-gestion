package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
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
                "A", "1", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), BigDecimal.ZERO, new BigDecimal("121.00"), List.of());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> client.authorize(command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(wsaa, secrets);
    }

    @Test
    void submitsOtherTaxesWithOfficialBreakdownAndMatchingImpTrib() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        when(wsaa.accessTicket("wsfe")).thenReturn(new ArcaWsaaClient.Ticket(
                "ticket-token", "ticket-sign", java.time.Instant.now().plusSeconds(3600)));
        when(secrets.requireSecret("ARCA_CUIT")).thenReturn("20111111112");
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><FECAESolicitarResponse xmlns="http://ar.gov.afip.dif.FEV1/">
                    <FECAESolicitarResult><FeCabResp><PtoVta>3</PtoVta><CbteTipo>1</CbteTipo></FeCabResp><FeDetResp><FECAEDetResponse><CbteDesde>30</CbteDesde><CbteHasta>30</CbteHasta>
                      <Resultado>A</Resultado><CAE>74123456789014</CAE><CAEFchVto>20261201</CAEFchVto>
                    </FECAEDetResponse></FeDetResp></FECAESolicitarResult>
                  </FECAESolicitarResponse></soap:Body>
                </soap:Envelope>
                """;
        server.expect(requestTo("https://wswhomo.afip.gov.ar/wsfev1/service.asmx"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("<ar:ImpTrib>7.80</ar:ImpTrib>")))
                .andExpect(content().string(containsString("<ar:Tributos><ar:Tributo><ar:Id>2</ar:Id><ar:Desc>IIBB Pcia Bs AS</ar:Desc><ar:BaseImp>100.00</ar:BaseImp><ar:Alic>7.80</ar:Alic><ar:Importe>7.80</ar:Importe></ar:Tributo></ar:Tributos>")))
                .andRespond(withSuccess(response, MediaType.TEXT_XML));
        var client = new ArcaWsfeClient(builder,
                new IntegrationProperties(new IntegrationProperties.Arca(true, "sandbox",
                        "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                        "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                        "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT"), null),
                secrets, wsaa);
        var command = new ArcaGateway.AuthorizeVoucher("sale-tax-1", 1, 3, 1, 30,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "A", "1", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), new BigDecimal("7.80"), new BigDecimal("128.80"),
                List.of(new ArcaGateway.VoucherLine("repuesto", BigDecimal.ONE,
                        new BigDecimal("100.00"), new BigDecimal("100.00"),
                        new BigDecimal("21.00"), 5)), List.of(),
                List.of(new ArcaGateway.FiscalTax(2, "IIBB Pcia Bs AS",
                        new BigDecimal("100.00"), new BigDecimal("7.8"), new BigDecimal("7.80"))));

        var result = client.authorize(command);

        assertEquals("A", result.result());
        assertEquals("74123456789014", result.cae());
        server.verify();
    }

    @Test
    void refusesOtherTaxesWhenBreakdownDoesNotMatchImpTrib() {
        var command = new ArcaGateway.AuthorizeVoucher("sale-tax-invalid", 1, 1, 1, 1,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "A", "1", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), new BigDecimal("7.80"), new BigDecimal("128.80"),
                List.of(new ArcaGateway.VoucherLine("repuesto", BigDecimal.ONE,
                        new BigDecimal("100.00"), new BigDecimal("100.00"),
                        new BigDecimal("21.00"), 5)), List.of(),
                List.of(new ArcaGateway.FiscalTax(2, "IIBB", new BigDecimal("100.00"),
                        new BigDecimal("5.00"), new BigDecimal("5.00"))));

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
    void verifiesConfiguredPointOfSaleUsingFreshHomologationTicket() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><FECompUltimoAutorizadoResponse xmlns="http://ar.gov.afip.dif.FEV1/">
                    <FECompUltimoAutorizadoResult><PtoVta>3</PtoVta><CbteTipo>11</CbteTipo><CbteNro>0</CbteNro></FECompUltimoAutorizadoResult>
                  </FECompUltimoAutorizadoResponse></soap:Body>
                </soap:Envelope>
                """;
        server.expect(requestTo("https://wswhomo.afip.gov.ar/wsfev1/service.asmx"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("<ar:CbteTipo>11</ar:CbteTipo>")))
                .andRespond(withSuccess(response, MediaType.TEXT_XML));
        var client = new ArcaWsfeClient(builder,
                new IntegrationProperties(new IntegrationProperties.Arca(false, "sandbox",
                        "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                        "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                        "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT"), null),
                secrets, wsaa);
        var ticket = new ArcaWsaaClient.Ticket("token", "sign",
                java.time.Instant.now().plusSeconds(600));

        assertEquals(0L, client.verifyConnection(3, "20111111112", ticket));
        server.verify();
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
                    <FECAESolicitarResult><FeCabResp><PtoVta>3</PtoVta><CbteTipo>1</CbteTipo></FeCabResp><FeDetResp><FECAEDetResponse><CbteDesde>28</CbteDesde><CbteHasta>28</CbteHasta>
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
                "A", "1", "80", "20111111112",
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

    @Test
    void downloadsOfficialVatRatesFromArcaCatalog() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        when(wsaa.accessTicket("wsfe")).thenReturn(new ArcaWsaaClient.Ticket(
                "ticket-token", "ticket-sign", java.time.Instant.now().plusSeconds(3600)));
        when(secrets.requireSecret("ARCA_CUIT")).thenReturn("20111111112");
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><FEParamGetTiposIvaResponse xmlns="http://ar.gov.afip.dif.FEV1/">
                    <FEParamGetTiposIvaResult><ResultGet>
                      <IvaTipo><Id>5</Id><Desc>21%</Desc><FchDesde>19940101</FchDesde></IvaTipo>
                      <IvaTipo><Id>4</Id><Desc>10.5%</Desc><FchDesde>19940101</FchDesde></IvaTipo>
                    </ResultGet></FEParamGetTiposIvaResult>
                  </FEParamGetTiposIvaResponse></soap:Body>
                </soap:Envelope>
                """;
        server.expect(requestTo("https://wswhomo.afip.gov.ar/wsfev1/service.asmx"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("<ar:FEParamGetTiposIva>")))
                .andRespond(withSuccess(response, MediaType.TEXT_XML));
        var client = new ArcaWsfeClient(builder,
                new IntegrationProperties(new IntegrationProperties.Arca(true, "sandbox",
                        "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                        "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                        "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT"), null),
                secrets, wsaa);

        var catalog = client.vatRates();

        assertEquals(2, catalog.size());
        assertEquals(5, catalog.get(0).id());
        assertEquals("21%", catalog.get(0).description());
        server.verify();
    }

    @Test
    void downloadsOfficialOtherTaxTypesFromArcaCatalog() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        when(wsaa.accessTicket("wsfe")).thenReturn(new ArcaWsaaClient.Ticket(
                "ticket-token", "ticket-sign", java.time.Instant.now().plusSeconds(3600)));
        when(secrets.requireSecret("ARCA_CUIT")).thenReturn("20111111112");
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><FEParamGetTiposTributosResponse xmlns="http://ar.gov.afip.dif.FEV1/">
                    <FEParamGetTiposTributosResult><ResultGet>
                      <TributoTipo><Id>2</Id><Desc>Ingresos Brutos</Desc><FchDesde>19940101</FchDesde></TributoTipo>
                      <TributoTipo><Id>3</Id><Desc>Impuestos Municipales</Desc><FchDesde>19940101</FchDesde></TributoTipo>
                    </ResultGet></FEParamGetTiposTributosResult>
                  </FEParamGetTiposTributosResponse></soap:Body>
                </soap:Envelope>
                """;
        server.expect(requestTo("https://wswhomo.afip.gov.ar/wsfev1/service.asmx"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("<ar:FEParamGetTiposTributos>")))
                .andRespond(withSuccess(response, MediaType.TEXT_XML));
        var client = new ArcaWsfeClient(builder,
                new IntegrationProperties(new IntegrationProperties.Arca(true, "sandbox",
                        "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                        "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                        "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT"), null),
                secrets, wsaa);

        var catalog = client.taxTypes();

        assertEquals(2, catalog.size());
        assertEquals(2, catalog.get(0).id());
        assertEquals("Ingresos Brutos", catalog.get(0).description());
        server.verify();
    }

    @Test
    void downloadsReceiverVatConditionsForVoucherClass() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        when(wsaa.accessTicket("wsfe")).thenReturn(new ArcaWsaaClient.Ticket(
                "ticket-token", "ticket-sign", java.time.Instant.now().plusSeconds(3600)));
        when(secrets.requireSecret("ARCA_CUIT")).thenReturn("20111111112");
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><FEParamGetCondicionIvaReceptorResponse xmlns="http://ar.gov.afip.dif.FEV1/">
                    <FEParamGetCondicionIvaReceptorResult><ResultGet>
                      <CondicionIvaReceptor><Id>1</Id><Desc>IVA Responsable Inscripto</Desc><Cmp_Clase>A</Cmp_Clase></CondicionIvaReceptor>
                      <CondicionIvaReceptor><Id>5</Id><Desc>Consumidor Final</Desc><Cmp_Clase>A</Cmp_Clase></CondicionIvaReceptor>
                    </ResultGet></FEParamGetCondicionIvaReceptorResult>
                  </FEParamGetCondicionIvaReceptorResponse></soap:Body>
                </soap:Envelope>
                """;
        server.expect(requestTo("https://wswhomo.afip.gov.ar/wsfev1/service.asmx"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("<ar:FEParamGetCondicionFrenteIvaReceptor>")))
                .andExpect(content().string(containsString("<ar:ClaseCmp>A</ar:ClaseCmp>")))
                .andRespond(withSuccess(response, MediaType.TEXT_XML));
        var client = new ArcaWsfeClient(builder,
                new IntegrationProperties(new IntegrationProperties.Arca(true, "sandbox",
                        "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                        "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                        "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT"), null),
                secrets, wsaa);

        var catalog = client.receiverVatConditions("A");

        assertEquals(2, catalog.size());
        assertEquals(1, catalog.get(0).id());
        assertEquals("A", catalog.get(0).voucherClass());
        server.verify();
    }

    @Test
    void preflightAcceptsUnassignedVoucherNumberBeforeLocalReservation() {
        var command = new ArcaGateway.AuthorizeVoucher("preflight-key-123", 1, 3, 1, 0,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "A", "1", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), BigDecimal.ZERO, new BigDecimal("121.00"), List.of(
                    new ArcaGateway.VoucherLine("repuesto", BigDecimal.ONE,
                            new BigDecimal("100.00"), new BigDecimal("100.00"),
                            new BigDecimal("21.00"), 5)));

        assertDoesNotThrow(() -> client.validateVoucher(command));
        verifyNoInteractions(wsaa, secrets);
    }


    @Test
    void refusesCreditNoteWithoutAssociatedVoucherBeforeRequestingTicket() {
        var command = new ArcaGateway.AuthorizeVoucher("credit-note-1", 1, 3, 8, 29,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "B", "5", "99", "0",
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> client.authorize(command));

        assertEquals(HttpStatus.BAD_REQUEST, error.getStatusCode());
        verifyNoInteractions(wsaa, secrets);
    }

    @Test
    void submitsCreditNoteWithAssociatedOriginalVoucher() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        when(wsaa.accessTicket("wsfe")).thenReturn(new ArcaWsaaClient.Ticket(
                "ticket-token", "ticket-sign", java.time.Instant.now().plusSeconds(3600)));
        when(secrets.requireSecret("ARCA_CUIT")).thenReturn("20111111112");
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><FECAESolicitarResponse xmlns="http://ar.gov.afip.dif.FEV1/">
                    <FECAESolicitarResult><FeCabResp><PtoVta>3</PtoVta><CbteTipo>8</CbteTipo></FeCabResp><FeDetResp><FECAEDetResponse><CbteDesde>29</CbteDesde><CbteHasta>29</CbteHasta>
                      <Resultado>A</Resultado><CAE>74123456789013</CAE><CAEFchVto>20261201</CAEFchVto>
                    </FECAEDetResponse></FeDetResp></FECAESolicitarResult>
                  </FECAESolicitarResponse></soap:Body>
                </soap:Envelope>
                """;
        server.expect(requestTo("https://wswhomo.afip.gov.ar/wsfev1/service.asmx"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("<ar:CbtesAsoc><ar:CbteAsoc><ar:Tipo>6</ar:Tipo><ar:PtoVta>3</ar:PtoVta><ar:Nro>28</ar:Nro></ar:CbteAsoc></ar:CbtesAsoc>")))
                .andRespond(withSuccess(response, MediaType.TEXT_XML));
        var client = new ArcaWsfeClient(builder,
                new IntegrationProperties(new IntegrationProperties.Arca(true, "sandbox",
                        "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                        "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                        "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT"), null),
                secrets, wsaa);
        var command = new ArcaGateway.AuthorizeVoucher("credit-note-2", 1, 3, 8, 29,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "B", "5", "99", "0",
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, List.of(),
                List.of(new ArcaGateway.AssociatedVoucher(java.util.UUID.randomUUID(), 6, 3, 28)));

        var result = client.authorize(command);

        assertEquals("A", result.result());
        assertEquals("74123456789013", result.cae());
        server.verify();
    }
    @Test
    void refusesAuthorizationResponseWithDifferentPointOfSaleOrVoucherType() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        when(wsaa.accessTicket("wsfe")).thenReturn(new ArcaWsaaClient.Ticket(
                "ticket-token", "ticket-sign", java.time.Instant.now().plusSeconds(3600)));
        when(secrets.requireSecret("ARCA_CUIT")).thenReturn("20111111112");
        String response = """
                <soap:Envelope xmlns:soap="http://schemas.xmlsoap.org/soap/envelope/">
                  <soap:Body><FECAESolicitarResponse xmlns="http://ar.gov.afip.dif.FEV1/">
                    <FECAESolicitarResult>
                      <FeCabResp><PtoVta>4</PtoVta><CbteTipo>1</CbteTipo></FeCabResp>
                      <FeDetResp><FECAEDetResponse><CbteDesde>30</CbteDesde><CbteHasta>30</CbteHasta>
                        <Resultado>A</Resultado><CAE>74123456789014</CAE><CAEFchVto>20261201</CAEFchVto>
                      </FECAEDetResponse></FeDetResp>
                    </FECAESolicitarResult>
                  </FECAESolicitarResponse></soap:Body>
                </soap:Envelope>
                """;
        server.expect(requestTo("https://wswhomo.afip.gov.ar/wsfev1/service.asmx"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess(response, MediaType.TEXT_XML));
        var client = new ArcaWsfeClient(builder,
                new IntegrationProperties(new IntegrationProperties.Arca(true, "sandbox",
                        "https://wsaahomo.afip.gov.ar/ws/services/LoginCms",
                        "https://wswhomo.afip.gov.ar/wsfev1/service.asmx",
                        "ARCA_CERTIFICATE_PEM", "ARCA_PRIVATE_KEY_PEM", "ARCA_CUIT"), null),
                secrets, wsaa);
        var command = new ArcaGateway.AuthorizeVoucher("sale-coordinate-check", 1, 3, 1, 30,
                LocalDate.of(2026, 11, 18), "PES", BigDecimal.ONE,
                "A", "1", "80", "20111111112",
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("21.00"), BigDecimal.ZERO, new BigDecimal("121.00"),
                List.of(new ArcaGateway.VoucherLine("repuesto", BigDecimal.ONE,
                        new BigDecimal("100.00"), new BigDecimal("100.00"),
                        new BigDecimal("21.00"), 5)));

        assertThrows(ResponseStatusException.class, () -> client.authorize(command));
        server.verify();
    }

}
