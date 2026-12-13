package ar.com.dimensiontech.gestion.integrations;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermission;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Local installation vault backed by an encrypted JCEKS keystore.
 *
 * The keystore password must be supplied by the host's secret manager/environment,
 * never by application.yml, source control, or the business database. The vault file
 * must live outside the repository and on a volume accessible only to the service account.
 */
@Component
public class JceksInstallationSecretStore implements InstallationSecretStore {
    private static final String TYPE = "JCEKS";
    private static final String PREFIX = "jceks://sha256/";
    private final Path file;
    private char[] password;
    private final boolean installationDefault;
    private final Object lock = new Object();

    @Autowired
    public JceksInstallationSecretStore(
            @Value("${integrations.secrets.keystore-path:}") String path,
            @Value("${INTEGRATIONS_KEYSTORE_PASSWORD:}") String password,
            @Value("${dimension-tech.storage.root:./var/files}") String root) {
        this(path == null || path.isBlank() ? Path.of(root, "secrets", "integraciones.jceks").toString() : path,
                password == null ? new char[0] : password.toCharArray(), path == null || path.isBlank());
    }

    JceksInstallationSecretStore(String path, char[] password) {
        this(path, password, false);
    }

    private JceksInstallationSecretStore(String path, char[] password, boolean installationDefault) {
        this.file = path == null || path.isBlank() ? null : Path.of(path).toAbsolutePath().normalize();
        this.password = password == null ? new char[0] : password.clone();
        this.installationDefault = installationDefault;
    }

    @Override
    public String put(String scope, String name, String value) {
        if (scope == null || scope.isBlank() || name == null || name.isBlank()
                || value == null || value.isBlank()) {
            throw new IllegalArgumentException("El alcance, nombre y valor del secreto son obligatorios");
        }
        String reference = reference(scope, name);
        synchronized (lock) {
            try {
                ensureConfigured();
                KeyStore store = load();
                String alias = alias(reference);
                SecretKey key = new SecretKeySpec(value.getBytes(StandardCharsets.UTF_8), "RAW");
                store.setEntry(alias, new KeyStore.SecretKeyEntry(key),
                        new KeyStore.PasswordProtection(password));
                persist(store);
                return reference;
            } catch (GeneralSecurityException | IOException ex) {
                throw new IllegalStateException("No se pudo guardar el secreto en el almacén seguro", ex);
            }
        }
    }

    @Override
    public String require(String reference) {
        if (reference == null || !reference.startsWith(PREFIX) || reference.length() != PREFIX.length() + 64) {
            throw new IllegalArgumentException("La referencia del secreto no es válida");
        }
        synchronized (lock) {
            try {
                ensureConfigured();
                KeyStore store = load();
                if (!store.containsAlias(alias(reference))) {
                    throw new IllegalStateException("El secreto solicitado no existe en el almacén seguro");
                }
                KeyStore.Entry entry = store.getEntry(alias(reference),
                        new KeyStore.PasswordProtection(password));
                if (!(entry instanceof KeyStore.SecretKeyEntry secretEntry)) {
                    throw new IllegalStateException("El elemento almacenado no es un secreto válido");
                }
                return new String(secretEntry.getSecretKey().getEncoded(), StandardCharsets.UTF_8);
            } catch (GeneralSecurityException | IOException ex) {
                throw new IllegalStateException("No se pudo leer el almacén seguro", ex);
            }
        }
    }

    @Override
    public boolean delete(String reference) {
        if (reference == null || !reference.startsWith(PREFIX) || reference.length() != PREFIX.length() + 64) {
            throw new IllegalArgumentException("La referencia del secreto no es válida");
        }
        synchronized (lock) {
            try {
                ensureConfigured();
                KeyStore store = load();
                String alias = alias(reference);
                if (!store.containsAlias(alias)) return false;
                store.deleteEntry(alias);
                persist(store);
                return true;
            } catch (GeneralSecurityException | IOException ex) {
                throw new IllegalStateException("No se pudo actualizar el almacén seguro", ex);
            }
        }
    }

    private void ensureConfigured() throws IOException {
        if (installationDefault && password.length == 0) {
            var parent = file.getParent();
            if (Files.isSymbolicLink(parent)) throw new IOException("El directorio de secretos es un enlace simbólico");
            Files.createDirectories(parent);
            Files.setPosixFilePermissions(parent, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
            var key = parent.resolve(".integraciones-password");
            if (!Files.exists(key, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                if (Files.exists(file)) throw new IOException("Falta la contraseña del almacén existente");
                byte[] random = new byte[32];
                new java.security.SecureRandom().nextBytes(random);
                var temporary = Files.createTempFile(parent, ".vault-password-", ".tmp");
                try {
                    restrict(temporary);
                    Files.writeString(temporary, HexFormat.of().formatHex(random));
                    try {
                        Files.createLink(key, temporary);
                    } catch (java.nio.file.FileAlreadyExistsException ignored) {
                        // Another process initialized the installation first.
                    }
                } finally {
                    Files.deleteIfExists(temporary);
                }
            }
            if (Files.isSymbolicLink(key)) throw new IOException("La contraseña del almacén es un enlace simbólico");
            restrict(key);
            password = Files.readString(key).strip().toCharArray();
        }
        if (file == null || password.length < 24) {
            throw new IllegalStateException("El almacén seguro requiere una ruta externa y una contraseña de al menos 24 caracteres");
        }
    }

    private KeyStore load() throws GeneralSecurityException, IOException {
        KeyStore store = KeyStore.getInstance(TYPE);
        if (Files.exists(file)) {
            if (Files.isSymbolicLink(file)) throw new IOException("La ruta del almacén no puede ser un enlace simbólico");
            try (var input = Files.newInputStream(file)) { store.load(input, password); }
        } else {
            store.load(null, password);
        }
        return store;
    }

    private void persist(KeyStore store) throws GeneralSecurityException, IOException {
        Path parent = file.getParent();
        if (parent == null) throw new IOException("La ruta del almacén no tiene directorio padre");
        Files.createDirectories(parent);
        Path temporary = Files.createTempFile(parent, ".arca-vault-", ".tmp");
        try {
            restrict(temporary);
            try (var output = Files.newOutputStream(temporary)) { store.store(output, password); }
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            restrict(file);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void restrict(Path path) throws IOException {
        try {
            Files.setPosixFilePermissions(path, Set.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE));
        } catch (UnsupportedOperationException ignored) {
            // Windows ACLs must be restricted by the installer/service account.
        }
    }

    private String reference(String scope, String name) {
        try {
            String canonical = scope.trim() + ":" + name.trim();
            return PREFIX + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }

    private String alias(String reference) {
        return "secret-" + reference.substring(PREFIX.length());
    }
}
