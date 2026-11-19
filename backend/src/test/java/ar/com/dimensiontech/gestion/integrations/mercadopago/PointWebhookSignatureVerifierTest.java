package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.integrations.SecretProvider;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PointWebhookSignatureVerifierTest {
    private static final String SECRET = "sandbox-webhook-secret-for-unit-tests";

    @Test
    void acceptsOnlyMatchingHmacManifest() throws Exception {
        var properties = new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(true, "sandbox", "https://api.mercadopago.com",
                        "MP_ACCESS_TOKEN", "MP_WEBHOOK_SECRET", null, null));
        var verifier = new PointWebhookSignatureVerifier(properties, ref -> SECRET);
        String dataId = "123456789";
        String requestId = "request-abc";
        String timestamp = Long.toString(java.time.Instant.now().getEpochSecond());
        String manifest = "id:" + dataId + ";request-id:" + requestId + ";ts:" + timestamp + ";";
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = HexFormat.of().formatHex(mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8)));

        assertTrue(verifier.isValid(dataId, requestId, "ts=" + timestamp + ",v1=" + signature));
        assertFalse(verifier.isValid(dataId, "different-request", "ts=" + timestamp + ",v1=" + signature));
        assertFalse(verifier.isValid(dataId, requestId, "ts=" + timestamp + ",v1=" + "0".repeat(64)));
    }

    @Test
    void rejectsMissingConfigurationAndMalformedHeaders() {
        var disabled = new IntegrationProperties(null,
                new IntegrationProperties.MercadoPago(false, "sandbox", null, null, null, null, null));
        var verifier = new PointWebhookSignatureVerifier(disabled, ref -> SECRET);
        assertFalse(verifier.isValid("1", "req", "ts=1,v1=" + "a".repeat(64)));
        assertFalse(verifier.isValid("1", "req", "malformed"));
        assertFalse(verifier.isValid(null, "req", "ts=1,v1=" + "a".repeat(64)));
    }
}
