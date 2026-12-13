package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MercadoPagoWebhookWorkerTest {
    private static PointOrderGateway.Scope scope() {
        return new PointOrderGateway.Scope(PointEnvironment.SANDBOX, "sandbox-account");
    }

    @Test
    void reconcilesProviderOrderAndPostsMatchedPaymentBeforeAcknowledgingEvent() {
        var properties = properties();
        var inbox = mock(MercadoPagoWebhookInbox.class);
        var gateway = mock(PointOrderGateway.class);
        var settlement = mock(PointPaymentSettlementService.class);
        UUID eventId = UUID.randomUUID();
        UUID operationId = UUID.randomUUID();
        var event = new MercadoPagoWebhookInbox.WebhookEvent(eventId, "order-123", 1);
        var order = new PointOrderGateway.PointOrder(
                "order-123", "processed", "accredited", "internal-ref",
                new BigDecimal("100.00"), "ARS", "terminal-1", "processed");
        when(inbox.claimBatch(anyString(), eq(20), eq(Duration.ofMinutes(2))))
                .thenReturn(List.of(event));
        when(gateway.get("order-123", scope())).thenReturn(order);
        when(settlement.findOperationId(scope(), "order-123")).thenReturn(operationId);
        when(inbox.associatePaymentOperation(eq(eventId), anyString(), eq(operationId))).thenReturn(true);
        when(settlement.confirm(operationId, scope(), order)).thenReturn(true);

        new MercadoPagoWebhookWorker(properties, inbox, gateway, settlement).processPendingEvents();

        verify(gateway).get("order-123", scope());
        verify(settlement).findOperationId(scope(), "order-123");
        verify(settlement).confirm(operationId, scope(), order);
        verify(inbox).markProcessed(eq(eventId), anyString());
        verify(inbox, never()).scheduleRetry(any(), anyString(), anyString());
    }

    @Test
    void finalProviderCancellationReleasesReservationAndAcknowledgesWithoutTreasurySettlement() {
        var inbox = mock(MercadoPagoWebhookInbox.class);
        var gateway = mock(PointOrderGateway.class);
        var settlement = mock(PointPaymentSettlementService.class);
        UUID eventId = UUID.randomUUID();
        UUID operationId = UUID.randomUUID();
        var event = new MercadoPagoWebhookInbox.WebhookEvent(eventId, "order-cancelled", 1);
        var order = new PointOrderGateway.PointOrder(
                "order-cancelled", "cancelled", "canceled", "internal-ref",
                new BigDecimal("100.00"), "ARS", "terminal-1", "cancelled");
        when(inbox.claimBatch(anyString(), eq(20), eq(Duration.ofMinutes(2))))
                .thenReturn(List.of(event));
        when(gateway.get("order-cancelled", scope())).thenReturn(order);
        when(settlement.findOperationId(scope(), "order-cancelled")).thenReturn(operationId);
        when(inbox.associatePaymentOperation(eq(eventId), anyString(), eq(operationId))).thenReturn(true);
        when(settlement.resolveFinalNonPayment(operationId, scope(), order)).thenReturn(true);

        new MercadoPagoWebhookWorker(properties(), inbox, gateway, settlement).processPendingEvents();

        verify(settlement).resolveFinalNonPayment(operationId, scope(), order);
        verify(settlement, never()).confirm(any(), any(), any());
        verify(inbox).markProcessed(eq(eventId), anyString());
        verify(inbox, never()).scheduleRetry(any(), anyString(), anyString());
    }

    @Test
    void finalFailedOrderIsClosedWithoutPostingPayment() {
        var inbox = mock(MercadoPagoWebhookInbox.class);
        var gateway = mock(PointOrderGateway.class);
        var settlement = mock(PointPaymentSettlementService.class);
        UUID eventId = UUID.randomUUID();
        UUID operationId = UUID.randomUUID();
        var event = new MercadoPagoWebhookInbox.WebhookEvent(eventId, "order-failed", 1);
        var order = new PointOrderGateway.PointOrder(
                "order-failed", "failed", "rejected_by_issuer", "internal-ref",
                new BigDecimal("100.00"), "ARS", "terminal-1", "failed");
        when(inbox.claimBatch(anyString(), eq(20), eq(Duration.ofMinutes(2))))
                .thenReturn(List.of(event));
        when(gateway.get("order-failed", scope())).thenReturn(order);
        when(settlement.findOperationId(scope(), "order-failed")).thenReturn(operationId);
        when(inbox.associatePaymentOperation(eq(eventId), anyString(), eq(operationId))).thenReturn(true);
        when(settlement.resolveFinalNonPayment(operationId, scope(), order)).thenReturn(true);

        new MercadoPagoWebhookWorker(properties(), inbox, gateway, settlement).processPendingEvents();

        verify(settlement).resolveFinalNonPayment(operationId, scope(), order);
        verify(settlement, never()).confirm(any(), any(), any());
        verify(inbox).markProcessed(eq(eventId), anyString());
        verify(inbox, never()).scheduleRetry(any(), anyString(), anyString());
    }

    @Test
    void retriesWhenProviderOrderDoesNotMatchNotificationResource() {
        var inbox = mock(MercadoPagoWebhookInbox.class);
        var gateway = mock(PointOrderGateway.class);
        var settlement = mock(PointPaymentSettlementService.class);
        var event = new MercadoPagoWebhookInbox.WebhookEvent(UUID.randomUUID(), "order-123", 2);
        when(inbox.claimBatch(anyString(), anyInt(), any()))
                .thenReturn(List.of(event));
        when(gateway.get("order-123", scope())).thenReturn(new PointOrderGateway.PointOrder(
                "other-order", "processed", "accredited", "internal-ref",
                new BigDecimal("100.00"), "ARS", "terminal-1", "processed"));

        new MercadoPagoWebhookWorker(properties(), inbox, gateway, settlement).processPendingEvents();

        verify(inbox).scheduleRetry(eq(event), anyString(), contains("No se pudo"));
        verify(inbox, never()).markProcessed(any(), anyString());
        verifyNoInteractions(settlement);
    }

    private static IntegrationProperties properties() {
        return new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(true, "sandbox", null,
                        null, null, "sandbox-account", "sandbox-terminal"));
    }
}
