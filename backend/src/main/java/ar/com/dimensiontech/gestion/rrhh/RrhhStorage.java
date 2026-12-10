package ar.com.dimensiontech.gestion.rrhh;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Component
class RrhhStorage {
    private static final Logger LOG = LoggerFactory.getLogger(RrhhStorage.class);
    private static final int MAX_BYTES = 10 * 1024 * 1024;
    private static final byte[] PDF = {'%', 'P', 'D', 'F', '-'};
    private static final byte[] JPEG = {(byte) 0xff, (byte) 0xd8, (byte) 0xff};
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
    private final Path root;

    RrhhStorage(@Value("${dimension-tech.rrhh.storage-root}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    void guardar(AdjuntoLaboral adjunto, MultipartFile archivo) {
        adjunto.nombreArchivo = nombreArchivo(archivo.getOriginalFilename());
        if (archivo.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo está vacío");
        if (archivo.getSize() > MAX_BYTES) throw demasiadoGrande();

        Path destino = null;
        try (var entrada = archivo.getInputStream()) {
            byte[] bytes = entrada.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw demasiadoGrande();
            adjunto.contentType = tipo(bytes);
            adjunto.tamanoBytes = bytes.length;
            adjunto.sha256 = sha256(bytes);
            Files.createDirectories(root, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Directorio inválido");

            // El archivo se crea de forma exclusiva y con permisos para el proceso propietario.
            destino = Files.createTempFile(root, "rrhh-", ".bin",
                    PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            Path archivoGuardado = destino;
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) eliminar(archivoGuardado);
                }
            });
            Files.write(destino, bytes, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
            adjunto.storageKey = destino.getFileName().toString();
        } catch (IOException error) {
            if (destino != null) eliminar(destino);
            throw errorAlmacenamiento(error);
        }
    }

    byte[] leer(AdjuntoLaboral adjunto) {
        try (var entrada = Files.newInputStream(ruta(adjunto), LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = entrada.readNBytes(MAX_BYTES + 1);
            if (bytes.length != adjunto.tamanoBytes || !sha256(bytes).equals(adjunto.sha256)) {
                throw new IOException("El contenido del adjunto no coincide con el registro");
            }
            return bytes;
        } catch (IOException error) {
            throw errorAlmacenamiento(error);
        }
    }

    void eliminarAlConfirmar(AdjuntoLaboral adjunto) {
        final Path archivo;
        try {
            archivo = ruta(adjunto);
        } catch (IOException error) {
            throw errorAlmacenamiento(error);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                eliminar(archivo);
            }
        });
    }

    private Path ruta(AdjuntoLaboral adjunto) throws IOException {
        if (!adjunto.storageKey.matches("rrhh-[0-9]+\\.bin") || !Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Ruta de adjunto inválida");
        }
        return root.resolve(adjunto.storageKey);
    }

    private void eliminar(Path archivo) {
        try {
            Files.deleteIfExists(archivo);
        } catch (IOException error) {
            LOG.error("Falló la eliminación de un archivo de RRHH", error);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 no está disponible para verificar el adjunto", error);
        }
    }

    private static String nombreArchivo(String nombre) {
        if (nombre == null) throw archivoInvalido();
        String limpio = nombre.substring(Math.max(nombre.lastIndexOf('/'), nombre.lastIndexOf('\\')) + 1).strip();
        if (limpio.isBlank() || limpio.equals(".") || limpio.equals("..") || limpio.length() > 255
                || limpio.chars().anyMatch(Character::isISOControl)) throw archivoInvalido();
        return limpio;
    }

    private static String tipo(byte[] bytes) {
        if (empiezaCon(bytes, PDF)) return "application/pdf";
        if (empiezaCon(bytes, JPEG)) return "image/jpeg";
        if (empiezaCon(bytes, PNG)) return "image/png";
        throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Solo se admiten archivos PDF, JPG o PNG");
    }

    private static boolean empiezaCon(byte[] bytes, byte[] firma) {
        return bytes.length > firma.length && Arrays.equals(bytes, 0, firma.length, firma, 0, firma.length);
    }

    static ResponseStatusException demasiadoGrande() {
        return new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "El archivo supera el límite de 10 MB");
    }

    private static ResponseStatusException archivoInvalido() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "El nombre del archivo no es válido");
    }

    private static ResponseStatusException errorAlmacenamiento(IOException error) {
        return new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo acceder al archivo del legajo", error);
    }
}
