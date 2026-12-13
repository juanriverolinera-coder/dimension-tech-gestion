package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/webhooks/mercado-pago")
public class MercadoPagoWebhookController {
    private static final int MAX_WEBHOOK_BODY_LENGTH = 65_536;
    private final IntegrationProperties.MercadoPago properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MercadoPagoInstallation installation;

    private IntegrationProperties.MercadoPago settings() {
        return installation == null ? properties : installation.resolve(properties);
    }
    private final PointWebhookSignatureVerifier signatures;
    private final MercadoPagoWebhookInbox inbox;
    private final ObjectMapper mapper;

    public MercadoPagoWebhookController(IntegrationProperties properties,
            PointWebhookSignatureVerifier signatures, MercadoPagoWebhookInbox inbox,
            ObjectMapper mapper) {
        this.properties = properties.mercadoPago();
        this.signatures = signatures;
        this.inbox = inbox;
        this.mapper = mapper;
    }

    @PostMapping("/point")
    public ResponseEntity<Void> receivePointNotification(
            @RequestParam(name = "data.id", required = false) String queryDataId,
            @RequestHeader(name = "x-request-id", required = false) String requestId,
            @RequestHeader(name = "x-signature", required = false) String signature,
            @RequestBody(required = false) String rawBody) {
        if (settings() == null || !settings().enabled()
                || !"sandbox".equalsIgnoreCase(settings().environment())) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        if (settings().accountReference() == null || settings().accountReference().isBlank()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
        if (queryDataId == null || queryDataId.isBlank() || queryDataId.length() > 160
                || requestId == null || requestId.isBlank() || requestId.length() > 128
                || signature == null || rawBody == null || rawBody.isBlank()
                || rawBody.length() > MAX_WEBHOOK_BODY_LENGTH) {
            return ResponseEntity.badRequest().build();
        }

        final JsonNode body;
        try {
            body = mapper.readTree(rawBody);
        } catch (Exception invalidJson) {
            return ResponseEntity.badRequest().build();
        }
        String bodyDataId = body.path("data").path("id").asText(null);
        if (bodyDataId == null || !bodyDataId.equalsIgnoreCase(queryDataId)) {
            return ResponseEntity.badRequest().build();
        }
        if (!signatures.isValid(queryDataId, requestId, signature)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }

        String eventType = body.path("action").asText(body.path("type").asText("unknown"));
        if (eventType.isBlank() || eventType.length() > 80) {
            return ResponseEntity.badRequest().build();
        }
        try {
            String sanitized = mapper.createObjectNode()
                    .put("type", body.path("type").asText(""))
                    .put("action", body.path("action").asText(""))
                    .put("dataId", queryDataId)
                    .toString();
            String payloadHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(rawBody.getBytes(StandardCharsets.UTF_8)));
            inbox.registerVerifiedEvent(settings().accountReference(), requestId, queryDataId,
                    eventType, payloadHash, sanitized);
            // Duplicate delivery is acknowledged; the unique account/event key prevents reprocessing.
            return ResponseEntity.accepted().build();
        } catch (Exception failure) {
            // Provider retries on server errors; internal details are never exposed.
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
        }
    }
}
