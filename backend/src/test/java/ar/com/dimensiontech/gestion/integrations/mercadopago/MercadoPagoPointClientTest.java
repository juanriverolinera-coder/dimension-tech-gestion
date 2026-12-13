package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MercadoPagoPointClientTest {
    @Test
    void sendsProductionOrderOnlyWithMatchingScopeAndParsesProviderAmount() {
        var builder = RestClient.builder();
        var provider = MockRestServiceServer.bindTo(builder).build();
        var config = new IntegrationProperties(null, new IntegrationProperties.MercadoPago(true, "production",
                "https://api.mercadopago.com", "MP_TOKEN", null, "merchant", null));
        var gateway = new MercadoPagoPointClient(builder, config, ref -> "APP_USR-token-sintetico");
        var command = new PointOrderGateway.CreatePointOrder(UUID.randomUUID(), "POINT__CI",
                new BigDecimal("40000.00"), "ARS", "V-CI", "ci-idempotency");
        assertThrows(IllegalStateException.class, () -> gateway.create(command,
                new PointOrderGateway.Scope(PointEnvironment.SANDBOX, "merchant")));
        assertThrows(IllegalStateException.class, () -> gateway.create(command,
                new PointOrderGateway.Scope(PointEnvironment.PRODUCTION, "other-account")));
        provider.expect(requestTo("https://api.mercadopago.com/v1/orders"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer APP_USR-token-sintetico"))
                .andExpect(header("X-Idempotency-Key", "ci-idempotency"))
                .andExpect(jsonPath("$.config.point.terminal_id").value("POINT__CI"))
                .andRespond(withSuccess("""
                        {"id":"ORD-CI","status":"created","external_reference":"V-CI",
                         "config":{"point":{"terminal_id":"POINT__CI"}},
                         "transactions":{"payments":[{"amount":"40000.00"}]}}
                        """, MediaType.APPLICATION_JSON));
        var order = gateway.create(command, new PointOrderGateway.Scope(PointEnvironment.PRODUCTION, "merchant"));
        assertEquals(command.amount(), order.amount());
        assertEquals("ARS", order.currency());
        provider.verify();
    }
}
