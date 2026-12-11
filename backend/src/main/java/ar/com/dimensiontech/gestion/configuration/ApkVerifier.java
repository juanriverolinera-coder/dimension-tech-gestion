package ar.com.dimensiontech.gestion.configuration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class ApkVerifier {
    private static final Pattern SIGNER = Pattern.compile("(?m)^Signer #\\d+ certificate SHA-256 digest: ([a-f0-9]{64})\\s*$");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']*)'");
    private final String signerTool;
    private final String manifestTool;

    public ApkVerifier(@Value("${dimension-tech.android.apksigner}") String signerTool,
                       @Value("${dimension-tech.android.aapt2}") String manifestTool) {
        this.signerTool = signerTool;
        this.manifestTool = manifestTool;
    }

    public String verify(Path apk, int versionCode, String versionName) {
        var signers = SIGNER.matcher(run(List.of(signerTool, "verify", "--print-certs", apk.toString())));
        if (!signers.find()) throw invalid("El APK debe estar firmado con el certificado de distribución.");
        String signer = signers.group(1);
        if (signers.find()) throw invalid("El APK debe tener un único certificado de distribución.");
        String manifestOutput = run(List.of(manifestTool, "dump", "badging", apk.toString()));
        if (manifestOutput.lines().anyMatch(line -> line.startsWith("application-debuggable"))) {
            throw invalid("El APK debe ser una compilación de distribución.");
        }
        var manifest = PACKAGE.matcher(manifestOutput);
        if (!manifest.find() || !manifest.group(1).equals("ar.com.dimensiontech.gestion")
                || !manifest.group(2).equals(Integer.toString(versionCode)) || !manifest.group(3).equals(versionName)) {
            throw invalid("El paquete o la versión del APK no coincide con los datos ingresados.");
        }
        return signer;
    }

    private String run(List<String> command) {
        Process process;
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "El servidor no tiene disponible la herramienta de verificación de APK.", error);
        }
        FutureTask<byte[]> output = new FutureTask<>(() -> {
            try (var stream = process.getInputStream()) {
                return stream.readNBytes(128 * 1024 + 1);
            }
        });
        Thread.startVirtualThread(output);
        try {
            byte[] bytes = output.get(30, TimeUnit.SECONDS);
            if (bytes.length > 128 * 1024 || !process.waitFor(5, TimeUnit.SECONDS) || process.exitValue() != 0) {
                throw invalid("No se pudo verificar la firma o el manifiesto del APK.");
            }
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (ExecutionException | TimeoutException error) {
            throw invalid("No se pudo verificar el APK dentro del límite permitido.");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "La verificación del APK se interrumpió.");
        } finally {
            process.destroyForcibly();
            output.cancel(true);
        }
    }

    private ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
