package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.integrations.InstallationSecretStore;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.UUID;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Validates and stores a certificate/key pair without writing credential bytes to SQL. */
@Service
public class ArcaInstallationCredentialService {
    private static final long MAX_FILE_BYTES = 256 * 1024;
    private final JdbcTemplate jdbc;
    private final InstallationSecretStore secrets;

    public ArcaInstallationCredentialService(JdbcTemplate jdbc, InstallationSecretStore secrets) {
        this.jdbc = jdbc;
        this.secrets = secrets;
    }

    @Transactional
    public CredentialStatus replace(MultipartFile certificateFile, MultipartFile privateKeyFile) {
        byte[] certificateBytes = readBounded(certificateFile, "certificado");
        byte[] privateKeyBytes = readBounded(privateKeyFile, "clave privada");
        X509Certificate certificate = parseCertificate(certificateBytes);
        PrivateKey privateKey = parsePrivateKey(privateKeyBytes);
        verifyPair(certificate, privateKey);

        String certificatePem = new String(certificateBytes, StandardCharsets.UTF_8);
        String privateKeyPem = new String(privateKeyBytes, StandardCharsets.UTF_8);
        String scope = "installation:default:arca:homologacion";
        String suffix = UUID.randomUUID().toString();
        String certificateRef = secrets.put(scope, "certificate-" + suffix, certificatePem);
        String privateKeyRef = null;
        try {
            privateKeyRef = secrets.put(scope, "private-key-" + suffix, privateKeyPem);
            String oldCertificateRef = jdbc.queryForObject("""
                    SELECT certificado_secret_ref
                      FROM dimension_tech.arca_instalacion_configuracion
                     WHERE id = 1
                    """, String.class);
            String oldPrivateKeyRef = jdbc.queryForObject("""
                    SELECT clave_privada_secret_ref
                      FROM dimension_tech.arca_instalacion_configuracion
                     WHERE id = 1
                    """, String.class);
            jdbc.update("""
                    UPDATE dimension_tech.arca_instalacion_configuracion
                       SET certificado_secret_ref = ?, clave_privada_secret_ref = ?,
                           certificado_numero_serie = ?, certificado_valido_desde = ?,
                           certificado_valido_hasta = ?, certificado_verificado = FALSE,
                           clave_verificada = TRUE, wsaa_verificado = FALSE,
                           wsfev1_verificado = FALSE, estado = 'PENDIENTE_VERIFICACION',
                           emision_habilitada = FALSE, ultima_verificacion_en = NULL,
                           actualizado_en = now()
                     WHERE id = 1
                    """, certificateRef, privateKeyRef,
                    certificate.getSerialNumber().toString(16),
                    certificate.getNotBefore().toInstant(), certificate.getNotAfter().toInstant());
            jdbc.update("""
                    INSERT INTO dimension_tech.arca_configuracion_auditoria
                        (evento, resultado, codigo_correlacion, detalle_saneado)
                    VALUES ('CERTIFICADO_Y_CLAVE_REEMPLAZADOS', 'PENDIENTE_VERIFICACION',
                            gen_random_uuid(), 'Par criptográfico validado localmente; falta verificar ARCA')
                    """);
            // Previous references are deliberately retained until a separate ARCA
            // verification succeeds; local key-pair validation alone is not enough.
            return new CredentialStatus(certificate.getSerialNumber().toString(16),
                    certificate.getNotAfter().toInstant().toString(), true, false,
                    "PENDIENTE_VERIFICACION");
        } catch (RuntimeException ex) {
            secrets.delete(certificateRef);
            if (privateKeyRef != null) secrets.delete(privateKeyRef);
            throw ex;
        } finally {
            java.util.Arrays.fill(privateKeyBytes, (byte) 0);
        }
    }

    private byte[] readBounded(MultipartFile file, String label) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_FILE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El archivo de " + label + " está vacío o supera el máximo permitido de 256 KB");
        }
        try {
            return file.getBytes();
        } catch (java.io.IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "No se pudo leer el archivo de " + label);
        }
    }

    private X509Certificate parseCertificate(byte[] bytes) {
        try {
            var factory = CertificateFactory.getInstance("X.509");
            return (X509Certificate) factory.generateCertificate(new ByteArrayInputStream(bytes));
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El certificado no es un X.509 válido");
        }
    }

    private PrivateKey parsePrivateKey(byte[] bytes) {
        try (PEMParser parser = new PEMParser(new java.io.StringReader(
                new String(bytes, StandardCharsets.UTF_8)))) {
            Object object = parser.readObject();
            JcaPEMKeyConverter converter = new JcaPEMKeyConverter();
            if (object instanceof PEMKeyPair pair) return converter.getKeyPair(pair).getPrivate();
            if (object instanceof PrivateKeyInfo info) return converter.getPrivateKey(info);
            throw new IllegalArgumentException("Formato de clave privada no admitido");
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La clave privada debe estar en formato PEM PKCS#8 o PEM key pair sin contraseña");
        }
    }

    private void verifyPair(X509Certificate certificate, PrivateKey privateKey) {
        try {
            certificate.checkValidity();
            String algorithm = switch (certificate.getPublicKey().getAlgorithm().toUpperCase()) {
                case "RSA" -> "SHA256withRSA";
                case "EC" -> "SHA256withECDSA";
                default -> throw new IllegalArgumentException("Algoritmo de certificado no admitido");
            };
            byte[] challenge = new byte[48];
            new java.security.SecureRandom().nextBytes(challenge);
            Signature signer = Signature.getInstance(algorithm);
            signer.initSign(privateKey);
            signer.update(challenge);
            byte[] signed = signer.sign();
            Signature verifier = Signature.getInstance(algorithm);
            verifier.initVerify(certificate.getPublicKey());
            verifier.update(challenge);
            if (!verifier.verify(signed)) {
                throw new IllegalArgumentException("La clave privada no corresponde al certificado");
            }
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El certificado está vencido, aún no es válido o no coincide con la clave privada");
        }
    }

    public record CredentialStatus(String certificateSerial, String validUntil,
            boolean keyPairMatches, boolean arcaConnectionVerified, String status) {}
}
