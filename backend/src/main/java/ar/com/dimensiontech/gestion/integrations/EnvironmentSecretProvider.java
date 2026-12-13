package ar.com.dimensiontech.gestion.integrations;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class EnvironmentSecretProvider implements SecretProvider {
    private final Environment environment;

    public EnvironmentSecretProvider(Environment environment) {
        this.environment = environment;
    }

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private InstallationSecretStore installation;

    @Override
    public String requireSecret(String reference) {
        if (reference != null && reference.startsWith("jceks://") && installation != null) {
            return installation.require(reference);
        }
        if (reference == null || !reference.matches("[A-Z][A-Z0-9_]{2,127}")) {
            throw new IllegalStateException("La referencia del secreto no está configurada correctamente");
        }
        String value = environment.getProperty(reference);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Falta configurar un secreto requerido en el entorno seguro");
        }
        return value;
    }
}
