package ar.com.dimensiontech.gestion.configuration;

import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.DigestInputStream;
import java.security.NoSuchAlgorithmException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AndroidReleaseService {
    static final long LIMIT = 150L * 1024 * 1024;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final ApkVerifier verifier;
    private final Path root;
    private final String configuredSigner;

    public AndroidReleaseService(JdbcTemplate jdbc, TransactionTemplate transaction, ApkVerifier verifier,
                                 @Value("${dimension-tech.storage.root}/android-releases") String root,
                                 @Value("${dimension-tech.android.signer-sha256}") String configuredSigner) {
        this.jdbc = jdbc;
        this.transaction = transaction;
        this.verifier = verifier;
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.configuredSigner = configuredSigner.strip().toLowerCase(java.util.Locale.ROOT);
    }

    public Version version() {
        var active = active();
        return active == null ? null : active.version();
    }

    public Version publish(SessionUser actor, MultipartFile file, int versionCode, String versionName,
                           String notes, boolean mandatory) {
        String filename = file.getOriginalFilename();
        if (file.isEmpty() || filename == null || !filename.toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleccioná un archivo APK firmado.");
        }
        if (file.getSize() > LIMIT) throw tooLarge();
        versionName = versionName.strip();
        notes = notes.strip();
        if (versionCode <= 0 || versionCode > 2100000000 || !versionName.matches("[A-Za-z0-9][A-Za-z0-9._+-]{0,63}")
                || notes.isEmpty() || notes.length() > 4000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Revisá el código, el nombre y las notas de la versión.");
        }

        UUID key = UUID.randomUUID();
        Path target = path(key);
        boolean published = false;
        try {
            Files.createDirectories(root, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Directorio inválido");
            Files.createFile(target, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            var digest = sha256();
            long count = 0;
            try (var input = new DigestInputStream(file.getInputStream(), digest);
                 var output = Files.newOutputStream(target, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
                byte[] buffer = new byte[65536];
                for (int size; (size = input.read(buffer)) != -1;) {
                    count += size;
                    if (count > LIMIT) throw tooLarge();
                    output.write(buffer, 0, size);
                }
            }
            String signer = verifier.verify(target, versionCode, versionName);
            var candidate = new Version(versionCode, versionName, notes, mandatory, count,
                    HexFormat.of().formatHex(digest.digest()), Instant.now());
            Version result = transaction.execute(status -> activate(actor, key, candidate, signer));
            published = true;
            return result;
        } catch (IOException problem) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo guardar el APK.", problem);
        } finally {
            if (!published) {
                try { Files.deleteIfExists(target); }
                catch (IOException error) {
                    org.slf4j.LoggerFactory.getLogger(getClass()).warn("No se pudo limpiar el APK rechazado", error);
                }
            }
        }
    }

    private Version activate(SessionUser actor, UUID key, Version version, String signer) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtext('dimension-tech:android-release'))", rs -> null);
        var current = active();
        if (current != null && version.versionCode() <= current.version().versionCode()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El código de versión debe ser mayor que el vigente.");
        }
        if ((!configuredSigner.isEmpty() && !configuredSigner.equals(signer))
                || (current != null && !current.signer().equals(signer))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El APK usa un certificado distinto al de distribución.");
        }
        jdbc.update("""
                INSERT INTO dimension_tech.android_releases
                    (version_code, version_name, notes, mandatory, storage_key, size_bytes, sha256, signer_sha256, created_by, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, version.versionCode(), version.versionName(), version.notes(), version.mandatory(), key,
                version.sizeBytes(), version.sha256(), signer, actor.userId(), java.sql.Timestamp.from(version.publishedAt()));
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos (actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, 'APK_PUBLICADO', 'ADMINISTRACION', 'android_releases', ?, 'EXITO', now())
                """, actor.userId(), key);
        return version;
    }

    public Download download(Integer expectedVersion) {
        var active = active();
        if (active == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Todavía no se publicó un APK.");
        if (expectedVersion != null && expectedVersion != active.version().versionCode()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La versión vigente cambió. Volvé a consultar la actualización.");
        }
        Path file = path(active.key());
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS) || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El APK vigente no está disponible.");
        }
        return new Download(active.version(), file);
    }

    private Release active() {
        var rows = jdbc.query("""
                SELECT version_code, version_name, notes, mandatory, size_bytes, sha256, created_at, storage_key, signer_sha256
                  FROM dimension_tech.android_releases ORDER BY version_code DESC LIMIT 1
                """, (rs, row) -> new Release(new Version(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getBoolean(4),
                rs.getLong(5), rs.getString(6), rs.getTimestamp(7).toInstant()), rs.getObject(8, UUID.class), rs.getString(9)));
        return rows.isEmpty() ? null : rows.getFirst();
    }

    private Path path(UUID key) { return root.resolve(key + ".apk"); }

    private static MessageDigest sha256() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }

    private static ResponseStatusException tooLarge() {
        return new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "El APK supera el límite de 150 MB.");
    }

    public record Version(int versionCode, String versionName, String notes, boolean mandatory,
                          long sizeBytes, String sha256, Instant publishedAt) {}
    private record Release(Version version, UUID key, String signer) {}
    public record Download(Version version, Path path) {}
}
