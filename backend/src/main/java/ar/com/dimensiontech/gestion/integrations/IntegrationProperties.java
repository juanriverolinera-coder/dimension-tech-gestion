package ar.com.dimensiontech.gestion.integrations;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "integrations")
public record IntegrationProperties(
        Arca arca,
        MercadoPago mercadoPago) {

    public record Arca(boolean enabled, String environment, String wsaaUrl, String wsfeUrl,
            String certificateSecretReference, String privateKeySecretReference, String cuitReference) {}

    public record MercadoPago(boolean enabled, String environment, String apiBaseUrl,
            String accessTokenSecretReference, String webhookSecretReference,
            String accountReference, String terminalReference) {}
}
