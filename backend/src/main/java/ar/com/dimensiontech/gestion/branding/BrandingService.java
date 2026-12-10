package ar.com.dimensiontech.gestion.branding;

import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BrandingService {
    private static final Logger LOG = LoggerFactory.getLogger(BrandingService.class);
    private static final int LIMIT = 2 * 1024 * 1024;
    private static final String URL = "/api/config/branding/logos/";
    private final JdbcTemplate jdbc;
    private final Path root;

    public BrandingService(JdbcTemplate jdbc, @Value("${dimension-tech.storage.root}/branding") String root) {
        this.jdbc = jdbc;
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    public Branding get() {
        var result = jdbc.queryForObject("""
                SELECT commercial_name, slogan, receipt_footer, dark_logo, light_logo
                  FROM dimension_tech.company_branding WHERE id = 1
                """, (rs, row) -> new Branding(rs.getString(1), rs.getString(2), rs.getString(3),
                url("dark", rs.getString(4)), url("light", rs.getString(5))));
        return result;
    }

    private static String url(String variant, String key) {
        return key == null ? null : URL + variant + "?v=" + key;
    }

    @Transactional
    public Branding update(SessionUser actor, BrandingController.Details details) {
        jdbc.update("""
                UPDATE dimension_tech.company_branding SET commercial_name = ?, slogan = ?, receipt_footer = ? WHERE id = 1
                """, details.commercialName().strip(), details.slogan().strip(), details.receiptFooter().strip());
        audit(actor, "MARCA_EDITADA");
        return get();
    }

    @Transactional
    public Branding upload(SessionUser actor, String variant, MultipartFile file) {
        String column = column(variant);
        try (var input = file.getInputStream()) {
            byte[] bytes = input.readNBytes(LIMIT + 1);
            if (bytes.length > LIMIT) {
                throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "El logotipo supera el límite de 2 MB.");
            }
            String extension = LogoFormat.validate(bytes);
            String previous = jdbc.queryForObject("SELECT " + column + " FROM dimension_tech.company_branding WHERE id = 1 FOR UPDATE", String.class);
            Files.createDirectories(root, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Directorio inválido");
            String key = UUID.randomUUID() + "." + extension;
            Path target = root.resolve(key);
            Files.createFile(target, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) delete(target);
                    if (status == STATUS_COMMITTED && previous != null) delete(path(previous));
                }
            });
            Files.write(target, bytes, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            jdbc.update("UPDATE dimension_tech.company_branding SET " + column + " = ? WHERE id = 1", key);
            audit(actor, "LOGOTIPO_REEMPLAZADO_" + variant.toUpperCase(java.util.Locale.ROOT));
            return get();
        } catch (IOException error) {
            throw storageError(error);
        }
    }

    @Transactional
    public Logo logo(String variant) {
        String column = column(variant);
        String key = jdbc.queryForObject("SELECT " + column + " FROM dimension_tech.company_branding WHERE id = 1 FOR SHARE", String.class);
        if (key == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Todavía no se cargó este logotipo.");
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) throw storageError(null);
        try (var input = Files.newInputStream(path(key), LinkOption.NOFOLLOW_LINKS)) {
            return new Logo(LogoFormat.mime(key.substring(key.lastIndexOf('.') + 1)), input.readNBytes(LIMIT + 1));
        } catch (IOException error) {
            throw storageError(error);
        }
    }

    private Path path(String key) {
        if (!key.matches("[0-9a-f-]{36}\\.(png|svg|webp)")) throw storageError(null);
        return root.resolve(key);
    }

    private void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException error) {
            LOG.error("No se pudo eliminar un archivo anterior de marca", error);
        }
    }

    private static String column(String variant) {
        return switch (variant) {
            case "dark" -> "dark_logo";
            case "light" -> "light_logo";
            default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La variante de logotipo no existe.");
        };
    }

    private void audit(SessionUser actor, String action) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (actor_usuario_id, accion, modulo, entidad, resultado, ocurrido_en)
                VALUES (?, ?, 'ADMINISTRACION', 'company_branding', 'EXITO', now())
                """, actor.userId(), action);
    }

    private static ResponseStatusException storageError(Exception cause) {
        return new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo acceder al archivo de marca.", cause);
    }

    public record Branding(String commercialName, String slogan, String receiptFooter, String darkLogoUrl, String lightLogoUrl) {}
    public record Logo(String mime, byte[] bytes) {}
}
