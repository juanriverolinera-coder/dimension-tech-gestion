package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MercadoPagoWebhookRetryPolicyTest {
    @Test
    void retryDelayGrowsExponentiallyAndStopsAtFifteenMinutes() {
        assertEquals(5, MercadoPagoWebhookInbox.RetryPolicy.delaySeconds(1));
        assertEquals(10, MercadoPagoWebhookInbox.RetryPolicy.delaySeconds(2));
        assertEquals(20, MercadoPagoWebhookInbox.RetryPolicy.delaySeconds(3));
        assertEquals(900, MercadoPagoWebhookInbox.RetryPolicy.delaySeconds(10));
        assertEquals(900, MercadoPagoWebhookInbox.RetryPolicy.delaySeconds(30));
    }
}
