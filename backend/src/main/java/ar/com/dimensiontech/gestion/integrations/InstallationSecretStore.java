package ar.com.dimensiontech.gestion.integrations;

/**
 * Secure storage for installation-scoped integration secrets.
 * The returned reference is safe to persist in application tables; secret values are not.
 */
public interface InstallationSecretStore {
    String put(String scope, String name, String value);
    String require(String reference);
    boolean delete(String reference);
}
