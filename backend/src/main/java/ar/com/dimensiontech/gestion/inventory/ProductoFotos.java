package ar.com.dimensiontech.gestion.inventory;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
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
class ProductoFotos {
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private final Path root;
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final InventarioB2Consultas catalogo;

    ProductoFotos(@Value("${dimension-tech.storage.root}/products") String root, JdbcTemplate jdbc,
                  AuthService auth, InventarioB2Consultas catalogo) {
        this.root = Path.of(root).toAbsolutePath().normalize();
        this.jdbc = jdbc;
        this.auth = auth;
        this.catalogo = catalogo;
    }

    @Transactional
    public void guardar(SessionUser actor, UUID sucursalId, UUID itemId, MultipartFile foto) {
        auth.requireAdministrator(actor);
        catalogo.porId(actor, sucursalId, null, itemId);
        if (foto.isEmpty() || foto.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleccioná una foto de hasta 5 MB");
        }
        Foto anterior = metadata(itemId, " FOR UPDATE");
        Path carpeta = root.resolve(itemId.toString());
        UUID version = UUID.randomUUID();
        Path destino = carpeta.resolve(version.toString());
        try {
            byte[] bytes = foto.getBytes();
            String tipo = tipoImagen(bytes);
            Files.createDirectories(carpeta);
            Files.write(destino, bytes);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) limpiar(destino);
                    if (status == STATUS_COMMITTED && anterior.version() != null) {
                        limpiar(carpeta.resolve(anterior.version().toString()));
                    }
                }
            });
            jdbc.update("UPDATE dimension_tech.productos SET foto_tipo = ?, foto_version = ? WHERE id = ?",
                    tipo, version, itemId);
        } catch (IOException ex) {
            limpiar(destino);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo guardar la foto del producto", ex);
        }
    }

    @Transactional
    public Imagen obtener(SessionUser actor, UUID sucursalId, UUID itemId) {
        catalogo.porId(actor, sucursalId, null, itemId);
        Foto foto = metadata(itemId, " FOR SHARE");
        if (foto.version() == null) throw sinFoto();
        try {
            return new Imagen(Files.readAllBytes(root.resolve(itemId.toString()).resolve(foto.version().toString())), foto.tipo());
        } catch (java.nio.file.NoSuchFileException ex) {
            throw sinFoto();
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo leer la foto del producto", ex);
        }
    }

    private Foto metadata(UUID itemId, String lock) {
        return jdbc.queryForObject("SELECT foto_version, foto_tipo FROM dimension_tech.productos WHERE id = ?" + lock,
                (rs, row) -> new Foto(rs.getObject(1, UUID.class), rs.getString(2)), itemId);
    }

    static String tipoImagen(byte[] bytes) {
        if (firma(bytes, 0, 0xff, 0xd8, 0xff)) return "image/jpeg";
        if (firma(bytes, 0, 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)) return "image/png";
        if (firma(bytes, 0, 'R', 'I', 'F', 'F') && firma(bytes, 8, 'W', 'E', 'B', 'P')
                && (firma(bytes, 12, 'V', 'P', '8', ' ') || firma(bytes, 12, 'V', 'P', '8', 'L')
                    || firma(bytes, 12, 'V', 'P', '8', 'X'))) return "image/webp";
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La foto debe ser JPG, PNG o WebP");
    }

    private static boolean firma(byte[] bytes, int offset, int... firma) {
        if (bytes.length < offset + firma.length) return false;
        for (int i = 0; i < firma.length; i++) {
            if (Byte.toUnsignedInt(bytes[offset + i]) != firma[i]) return false;
        }
        return true;
    }

    private static void limpiar(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            org.slf4j.LoggerFactory.getLogger(ProductoFotos.class).warn("No se pudo eliminar una versión de foto", ex);
        }
    }

    private static ResponseStatusException sinFoto() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "El ítem todavía no tiene foto");
    }

    private record Foto(UUID version, String tipo) {}
    record Imagen(byte[] bytes, String tipo) {}
}
