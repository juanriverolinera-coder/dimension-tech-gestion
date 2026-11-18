package ar.com.dimensiontech.gestion.integrations;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JceksInstallationSecretStoreTest {
    @TempDir Path directory;

    @Test
    void storesSecretsEncryptedAndSeparatesInstallationAndEnvironmentScopes() {
        char[] password = "test-only-password-with-more-than-24".toCharArray();
        var store = new JceksInstallationSecretStore(
                directory.resolve("vault.jceks").toString(), password);

        String sandboxRef = store.put("installation-a:homologacion", "arca-certificate", "CERTIFICATE-TEST");
        String productionRef = store.put("installation-a:produccion", "arca-certificate", "OTHER-CERTIFICATE");
        String otherInstallationRef = store.put("installation-b:homologacion", "arca-certificate", "THIRD-CERTIFICATE");

        assertNotEquals(sandboxRef, productionRef);
        assertNotEquals(sandboxRef, otherInstallationRef);
        assertEquals("CERTIFICATE-TEST", store.require(sandboxRef));
        assertEquals("OTHER-CERTIFICATE", store.require(productionRef));
        assertEquals("THIRD-CERTIFICATE", store.require(otherInstallationRef));

        var restarted = new JceksInstallationSecretStore(
                directory.resolve("vault.jceks").toString(), password);
        assertEquals("CERTIFICATE-TEST", restarted.require(sandboxRef));
        assertTrue(restarted.delete(sandboxRef));
        assertFalse(restarted.delete(sandboxRef));
        assertThrows(IllegalStateException.class, () -> restarted.require(sandboxRef));
    }

    @Test
    void rejectsWeakMasterPasswordAndInvalidReferences() {
        var weakStore = new JceksInstallationSecretStore(
                directory.resolve("weak.jceks").toString(), "short".toCharArray());
        assertThrows(IllegalStateException.class, () -> weakStore.put("installation", "certificate", "TEST"));
        var unconfiguredStore = new JceksInstallationSecretStore("", new char[0]);
        assertThrows(IllegalStateException.class, () -> unconfiguredStore.put("installation", "certificate", "TEST"));
        var store = new JceksInstallationSecretStore(
                directory.resolve("vault.jceks").toString(), "test-only-password-with-more-than-24".toCharArray());
        assertThrows(IllegalArgumentException.class, () -> store.require("ARCA_PRIVATE_KEY"));
    }
}
