package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.integrations.SecretProvider;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

@Component
public class PointWebhookSignatureVerifier {
    private static final long MAX_CLOCK_SKEW_SECONDS = 300;
    private final IntegrationProperties.MercadoPago properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MercadoPagoInstallation installation;

    private IntegrationProperties.MercadoPago settings() {
        return installation == null ? properties : installation.resolve(properties);
    }
    private final SecretProvider secrets;

    public PointWebhookSignatureVerifier(IntegrationProperties properties, SecretProvider secrets) {
        this.properties = properties.mercadoPago();
        this.secrets = secrets;
    }

    public boolean isValid(String dataId, String requestId, String signatureHeader) {
        if (settings() == null || !settings().enabled() || dataId == null || requestId == null
                || signatureHeader == null) return false;
        Map<String, String> parts = new HashMap<>();
        for (String part : signatureHeader.split(",")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length == 2) parts.put(pair[0], pair[1]);
        }
        String timestamp = parts.get("ts");
        String received = parts.get("v1");
        if (timestamp == null || received == null || !timestamp.matches("[0-9]+")
                || !received.matches("[a-fA-F0-9]{64}")) return false;
        try {
            long timestampSeconds = Long.parseLong(timestamp);
            if (Math.abs(Instant.now().getEpochSecond() - timestampSeconds) > MAX_CLOCK_SKEW_SECONDS) {
                return false;
            }
            String manifest = "id:" + dataId.toLowerCase() + ";request-id:" + requestId
                    + ";ts:" + timestamp + ";";
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secrets.requireSecret(settings().webhookSecretReference())
                    .getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = mac.doFinal(manifest.getBytes(StandardCharsets.UTF_8));
            byte[] actual = java.util.HexFormat.of().parseHex(received);
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception ex) {
            return false;
        }
    }
}
