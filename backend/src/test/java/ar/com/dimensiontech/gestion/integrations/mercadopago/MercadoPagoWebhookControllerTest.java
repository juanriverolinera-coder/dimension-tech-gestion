package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class MercadoPagoWebhookControllerTest {
    private static final String BODY =
            "{\"type\":\"payment\",\"action\":\"payment.created\",\"data\":{\"id\":\"12345\"}}";

    @Test
    void acceptsVerifiedNotificationAndStoresOnlySanitizedPayload() {
        var properties = new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(true, "sandbox", null,
                        null, null, null, null));
        var verifier = mock(PointWebhookSignatureVerifier.class);
        when(verifier.isValid("12345", "request-1", "ts=1,v1=signature")).thenReturn(true);
        var inbox = mock(MercadoPagoWebhookInbox.class);
        var controller = new MercadoPagoWebhookController(properties, verifier, inbox, new ObjectMapper());

        var response = controller.receivePointNotification(
                "12345", "request-1", "ts=1,v1=signature", BODY);

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        verify(inbox).registerVerifiedEvent(isNull(), eq("request-1"), eq("12345"),
                eq("payment.created"), matches("[a-f0-9]{64}"),
                eq("{\"type\":\"payment\",\"action\":\"payment.created\",\"dataId\":\"12345\"}"));
    }

    @Test
    void rejectsBodyAndQueryResourceMismatchBeforePersistence() {
        var properties = new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(true, "sandbox", null,
                        null, null, null, null));
        var verifier = mock(PointWebhookSignatureVerifier.class);
        var inbox = mock(MercadoPagoWebhookInbox.class);
        var controller = new MercadoPagoWebhookController(properties, verifier, inbox, new ObjectMapper());

        var response = controller.receivePointNotification(
                "99999", "request-1", "ts=1,v1=signature", BODY);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        verifyNoInteractions(verifier, inbox);
    }

    @Test
    void rejectsInvalidSignatureWithoutPersistingEvent() {
        var properties = new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(true, "sandbox", null,
                        null, null, null, null));
        var verifier = mock(PointWebhookSignatureVerifier.class);
        when(verifier.isValid("12345", "request-1", "bad")).thenReturn(false);
        var inbox = mock(MercadoPagoWebhookInbox.class);
        var controller = new MercadoPagoWebhookController(properties, verifier, inbox, new ObjectMapper());

        var response = controller.receivePointNotification("12345", "request-1", "bad", BODY);

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        verifyNoInteractions(inbox);
    }
}
