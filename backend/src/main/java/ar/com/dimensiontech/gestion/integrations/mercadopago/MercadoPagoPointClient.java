package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.integrations.SecretProvider;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class MercadoPagoPointClient implements PointOrderGateway {
    private final RestClient http;
    private final RestClient installationHttp;
    private final IntegrationProperties.MercadoPago properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MercadoPagoInstallation installation;

    private IntegrationProperties.MercadoPago settings() {
        return installation == null ? properties : installation.resolve(properties);
    }
    private final SecretProvider secrets;

    public MercadoPagoPointClient(RestClient.Builder builder, IntegrationProperties properties,
            SecretProvider secrets) {
        this.properties = properties.mercadoPago();
        this.secrets = secrets;
        this.installationHttp = builder.clone().baseUrl("https://api.mercadopago.com").build();
        this.http = builder.baseUrl(this.properties.apiBaseUrl() == null
                ? "https://api.mercadopago.com" : this.properties.apiBaseUrl()).build();
    }

    @Override
    public PointOrder create(CreatePointOrder command) {
        var config = requireEnabled();
        if (command == null || command.amount() == null || command.amount().signum() <= 0
                || command.currency() == null || !command.currency().matches("[A-Z]{3}")
                || command.terminalId() == null || command.terminalId().isBlank()
                || command.idempotencyKey() == null || command.idempotencyKey().isBlank()
                || command.externalReference() == null
                || !command.externalReference().matches("[A-Za-z0-9_-]{1,64}")) {
            throw new IllegalArgumentException("La orden Point tiene datos incompletos o inválidos");
        }
        Map<String, Object> body = Map.of(
                "type", "point",
                "external_reference", command.externalReference(),
                "config", Map.of("point", Map.of("terminal_id", command.terminalId())),
                "transactions", Map.of("payments", new Object[] {
                    Map.of("amount", command.amount().toPlainString())
                }),
                "description", "Cobro de operación " + command.operationId());
        JsonNode response = transport(config).post().uri("/v1/orders")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secrets.requireSecret(config.accessTokenSecretReference()))
                .header("X-Idempotency-Key", command.idempotencyKey())
                .contentType(MediaType.APPLICATION_JSON)
                .body(body).retrieve().body(JsonNode.class);
        return map(response);
    }

    @Override
    public PointOrder get(String providerOrderId) {
        var config = requireEnabled();
        if (providerOrderId == null || providerOrderId.isBlank()) {
            throw new IllegalArgumentException("Falta el identificador de la orden Point");
        }
        JsonNode response = transport(config).get().uri("/v1/orders/{id}", providerOrderId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secrets.requireSecret(config.accessTokenSecretReference()))
                .retrieve().body(JsonNode.class);
        return map(response);
    }

    @Override
    public PointOrder cancel(String providerOrderId, String idempotencyKey, boolean allowAtTerminal) {
        var config = requireEnabled();
        if (providerOrderId == null || providerOrderId.isBlank()
                || idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Faltan datos para cancelar la orden Point");
        }
        var request = transport(config).post().uri("/v1/orders/{id}/cancel", providerOrderId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + secrets.requireSecret(config.accessTokenSecretReference()))
                .header("X-Idempotency-Key", idempotencyKey);
        if (allowAtTerminal) request.header("x-allow-cancelable-status", "at_terminal");
        JsonNode response = request.retrieve().body(JsonNode.class);
        return response == null ? get(providerOrderId) : map(response);
    }

    private IntegrationProperties.MercadoPago requireEnabled() {
        var config = settings();
        if (config == null || !config.enabled()) {
            throw new IllegalStateException("La integración Mercado Pago Point está desactivada");
        }
        if (!"sandbox".equalsIgnoreCase(config.environment())) {
            throw new IllegalStateException("Este adaptador solo permite ambiente sandbox");
        }
        return config;
    }

    private RestClient transport(IntegrationProperties.MercadoPago config) {
        return config.accessTokenSecretReference() != null && config.accessTokenSecretReference().startsWith("jceks://")
                ? installationHttp : http;
    }

    private PointOrder map(JsonNode node) {
        if (node == null || node.path("id").isMissingNode()) {
            throw new IllegalStateException("Mercado Pago devolvió una respuesta sin identificador de orden");
        }
        JsonNode point = node.path("config").path("point");
        JsonNode transaction = node.path("transactions").path("payments");
        BigDecimal amount = transaction.isArray() && !transaction.isEmpty()
                ? transaction.get(0).path("amount").decimalValue() : BigDecimal.ZERO;
        String transactionDetail = transaction.isArray() && !transaction.isEmpty()
                ? transaction.get(0).path("status_detail").asText() : "";
        String orderDetail = node.path("status_detail").asText();
        return new PointOrder(node.path("id").asText(), node.path("status").asText(),
                transactionDetail.isBlank() ? orderDetail : transactionDetail, node.path("external_reference").asText(),
                amount, node.path("currency").asText(), point.path("terminal_id").asText(),
                node.path("status").asText());
    }
}
