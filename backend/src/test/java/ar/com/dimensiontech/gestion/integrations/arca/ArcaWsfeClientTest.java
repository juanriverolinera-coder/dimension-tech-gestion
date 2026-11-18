package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

}
