package ar.com.dimensiontech.gestion.integrations;

/**
 * Resolves secret references from the installation's secret manager.
 * Implementations must never log secret values or persist them in application tables.
 */
public interface SecretProvider {
    String requireSecret(String reference);
}
