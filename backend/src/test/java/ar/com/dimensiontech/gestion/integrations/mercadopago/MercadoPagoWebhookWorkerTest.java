package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.mockito.Mockito.*;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MercadoPagoWebhookWorkerTest {
    @Test
    void verifiesCurrentProviderOrderBeforeAcknowledgingEventAsProcessed() {
        var properties = new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(true, "sandbox", null,
                        null, null, "sandbox-account", "sandbox-terminal"));
        var inbox = mock(MercadoPagoWebhookInbox.class);
        var gateway = mock(PointOrderGateway.class);
        UUID eventId = UUID.randomUUID();
        when(inbox.claimBatch(anyString(), eq(20), eq(Duration.ofMinutes(2))))
                .thenReturn(List.of(new MercadoPagoWebhookInbox.WebhookEvent(eventId, "order-123", 1)));
        when(gateway.get("order-123")).thenReturn(new PointOrderGateway.PointOrder(
                "order-123", "processed", "accredited", "internal-ref",
                new BigDecimal("100.00"), "ARS", "terminal-1", "processed"));

        new MercadoPagoWebhookWorker(properties, inbox, gateway).processPendingEvents();

        verify(gateway).get("order-123");
        verify(inbox).markProcessed(eq(eventId), anyString());
        verify(inbox, never()).scheduleRetry(any(), anyString(), anyString());
    }

    @Test
    void retriesWhenProviderOrderDoesNotMatchNotificationResource() {
        var properties = new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(true, "sandbox", null,
                        null, null, "sandbox-account", "sandbox-terminal"));
        var inbox = mock(MercadoPagoWebhookInbox.class);
        var gateway = mock(PointOrderGateway.class);
        var event = new MercadoPagoWebhookInbox.WebhookEvent(UUID.randomUUID(), "order-123", 2);
        when(inbox.claimBatch(anyString(), anyInt(), any()))
                .thenReturn(List.of(event));
        when(gateway.get("order-123")).thenReturn(new PointOrderGateway.PointOrder(
                "other-order", "processed", "accredited", "internal-ref",
                new BigDecimal("100.00"), "ARS", "terminal-1", "processed"));

        new MercadoPagoWebhookWorker(properties, inbox, gateway).processPendingEvents();

        verify(inbox).scheduleRetry(eq(event), anyString(), contains("No se pudo"));
        verify(inbox, never()).markProcessed(any(), anyString());
    }
}
