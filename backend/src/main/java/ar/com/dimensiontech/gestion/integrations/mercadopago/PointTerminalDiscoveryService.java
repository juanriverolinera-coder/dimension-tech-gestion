package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.integrations.SecretProvider;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Discovers every Point terminal authorized for the configured seller account.
 * The provider terminal ID is opaque: no model or serial is hard-coded here.
 */
@Service
public class PointTerminalDiscoveryService {
    private final RestClient http;
    private final RestClient installationHttp;
    private final IntegrationProperties.MercadoPago properties;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MercadoPagoInstallation installation;

    private IntegrationProperties.MercadoPago settings() {
        return installation == null ? properties : installation.resolve(properties);
    }
    private final SecretProvider secrets;

    public PointTerminalDiscoveryService(RestClient.Builder builder, IntegrationProperties properties,
            SecretProvider secrets) {
        this.properties = properties.mercadoPago();
        this.secrets = secrets;
        this.installationHttp = builder.clone().baseUrl("https://api.mercadopago.com").build();
        this.http = builder.baseUrl(this.settings() == null || this.properties.apiBaseUrl() == null
                ? "https://api.mercadopago.com" : this.properties.apiBaseUrl()).build();
    }

    public TerminalPage list(int offset, int limit) {
        var config = requireActive();
        if (offset < 0 || limit < 1 || limit > 50) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST,
                    "La paginación de terminales debe usar offset >= 0 y limit entre 1 y 50");
        }
        var transport = config.accessTokenSecretReference() != null && config.accessTokenSecretReference().startsWith("jceks://")
                ? installationHttp : http;
        try {
            JsonNode response = transport.get().uri(uri -> uri.path("/terminals/v1/list")
                            .queryParam("offset", offset).queryParam("limit", limit).build())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + secrets.requireSecret(config.accessTokenSecretReference()))
                    .retrieve().body(JsonNode.class);
            return map(response, offset, limit);
        } catch (org.springframework.web.client.RestClientResponseException ex) {
            String message = ex.getStatusCode().value() == 401 || ex.getStatusCode().value() == 403
                    ? "Mercado Pago rechazó el acceso a las terminales. Revisá el token y los permisos de la cuenta"
                    : "Mercado Pago no pudo listar las terminales Point";
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY, message);
        } catch (RuntimeException ex) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_GATEWAY,
                    "No se pudo obtener el listado de terminales Point");
        }
    }

    static TerminalPage map(JsonNode response, int offset, int limit) {
        JsonNode data = response == null ? null : response.path("data").path("terminals");
        if (data == null || !data.isArray()) {
            throw new IllegalStateException("Mercado Pago devolvió un listado de terminales inválido");
        }
        List<Terminal> terminals = new ArrayList<>();
        for (JsonNode node : data) {
            String id = node.path("id").asText("");
            if (id.isBlank()) continue;
            String model = id.contains("__") ? id.substring(0, id.indexOf("__")) : "MODELO_NO_INFORMADO";
            terminals.add(new Terminal(id, model, node.path("pos_id").asText(null),
                    node.path("store_id").asText(null), node.path("external_pos_id").asText(null),
                    node.path("operating_mode").asText("UNDEFINED")));
        }
        JsonNode paging = response.path("paging");
        return new TerminalPage(List.copyOf(terminals),
                paging.path("total").asInt(terminals.size()),
                paging.path("offset").asInt(offset), paging.path("limit").asInt(limit));
    }

    private IntegrationProperties.MercadoPago requireActive() {
        var config = settings();
        if (config == null || !config.enabled() || PointEnvironment.from(config.environment()) == null) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                    "Activá Mercado Pago antes de consultar las terminales Point");
        }
        return config;
    }

    public record Terminal(String id, String model, String posId, String storeId,
                           String externalPosId, String operatingMode) {}
    public record TerminalPage(List<Terminal> terminals, int total, int offset, int limit) {}
}
