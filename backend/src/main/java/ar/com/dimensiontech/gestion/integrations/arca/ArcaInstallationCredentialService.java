package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.integrations.InstallationSecretStore;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.UUID;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

/**
 * Stages a candidate certificate/key pair. Active credentials remain untouched until
 * remote WSAA/WSFEv1 verification promotes the candidate.
 */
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
        String certificateRef = null;
        String privateKeyRef = null;
        try {
            X509Certificate certificate = parseCertificate(certificateBytes);
            PrivateKey privateKey = parsePrivateKey(privateKeyBytes);
            verifyPair(certificate, privateKey);

            java.util.List<Integer> configured = jdbc.query("""
                    SELECT id FROM dimension_tech.arca_instalacion_configuracion
                     WHERE id = 1 AND cuit_emisor IS NOT NULL AND punto_venta IS NOT NULL
                     FOR UPDATE
                    """, (rs, n) -> rs.getInt(1));
            if (configured.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Primero guardá los datos fiscales antes de cargar el certificado");
            }
            Integer pending = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.arca_instalacion_configuracion
                     WHERE id = 1 AND certificado_pendiente_secret_ref IS NOT NULL
                    """, Integer.class);
            if (pending != null && pending > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Ya hay una renovación pendiente. Verificala o descartala antes de cargar otra");
            }

            String certificatePem = new String(certificateBytes, StandardCharsets.UTF_8);
            String privateKeyPem = new String(privateKeyBytes, StandardCharsets.UTF_8);
            String scope = "installation:default:arca";
            String suffix = UUID.randomUUID().toString();
            certificateRef = secrets.put(scope, "pending-certificate-" + suffix, certificatePem);
            privateKeyRef = secrets.put(scope, "pending-private-key-" + suffix, privateKeyPem);

            int updated = jdbc.update("""
                    UPDATE dimension_tech.arca_instalacion_configuracion
                       SET certificado_pendiente_secret_ref = ?,
                           clave_privada_pendiente_secret_ref = ?,
                           certificado_pendiente_numero_serie = ?,
                           certificado_pendiente_valido_desde = ?,
                           certificado_pendiente_valido_hasta = ?,
                           estado = CASE
                               WHEN certificado_secret_ref IS NULL THEN 'PENDIENTE_VERIFICACION'
                               ELSE estado
                           END,
                           emision_habilitada = CASE
                               WHEN certificado_secret_ref IS NULL THEN FALSE
                               ELSE emision_habilitada
                           END,
                           actualizado_en = now()
                     WHERE id = 1
                    """, certificateRef, privateKeyRef,
                    certificate.getSerialNumber().toString(16),
                    java.sql.Timestamp.from(certificate.getNotBefore().toInstant()), java.sql.Timestamp.from(certificate.getNotAfter().toInstant()));
            if (updated != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "No existe una configuración fiscal inicial para esta instalación");
            }
            jdbc.update("""
                    INSERT INTO dimension_tech.arca_configuracion_auditoria
                        (evento, resultado, codigo_correlacion, detalle_saneado)
                    VALUES ('RENOVACION_CERTIFICADO_PREPARADA', 'PENDIENTE_VERIFICACION',
                            gen_random_uuid(), 'Nuevo par guardado en espera; las credenciales activas no fueron modificadas')
                    """);
            return new CredentialStatus(certificate.getSerialNumber().toString(16),
                    certificate.getNotAfter().toInstant().toString(), true, false,
                    "RENOVACION_PENDIENTE");
        } catch (RuntimeException ex) {
            if (certificateRef != null) safeDeleteUncommitted(certificateRef);
            if (privateKeyRef != null) safeDeleteUncommitted(privateKeyRef);
            throw ex;
        } finally {
            java.util.Arrays.fill(privateKeyBytes, (byte) 0);
            java.util.Arrays.fill(certificateBytes, (byte) 0);
        }
    }

    private void safeDeleteUncommitted(String reference) {
        try { secrets.delete(reference); }
        catch (RuntimeException ignored) {
            // An unreferenced vault entry is safer than deleting an active credential.
            // Operational cleanup can reconcile orphaned entries without affecting issuance.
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
            return (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(bytes));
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
            if (!"RSA".equalsIgnoreCase(certificate.getPublicKey().getAlgorithm())
                    || !"RSA".equalsIgnoreCase(privateKey.getAlgorithm())) {
                throw new IllegalArgumentException("ARCA WSAA requiere un par de claves RSA");
            }
            byte[] challenge = new byte[48];
            new java.security.SecureRandom().nextBytes(challenge);
            Signature signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(privateKey);
            signer.update(challenge);
            byte[] signed = signer.sign();
            Signature verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(certificate.getPublicKey());
            verifier.update(challenge);
            boolean matches = verifier.verify(signed);
            java.util.Arrays.fill(challenge, (byte) 0);
            java.util.Arrays.fill(signed, (byte) 0);
            if (!matches) {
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
