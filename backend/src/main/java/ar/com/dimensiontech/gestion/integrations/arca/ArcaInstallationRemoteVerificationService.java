package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.integrations.InstallationSecretStore;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.security.auth.x500.X500Principal;
import org.bouncycastle.asn1.ASN1String;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Remote ARCA checks. A pending certificate is promoted only after all remote checks pass. */
@Service
public class ArcaInstallationRemoteVerificationService {
    private static final Logger LOG = LoggerFactory.getLogger(ArcaInstallationRemoteVerificationService.class);
    private static final Pattern CUIT_IN_SUBJECT =
            Pattern.compile("(?i)CUIT\\s*([0-9][0-9\\s-]{9,})");
    private final JdbcTemplate jdbc;
    private final InstallationSecretStore secrets;
    private final ArcaWsaaClient wsaa;
    private final ArcaWsfeClient wsfe;

    public ArcaInstallationRemoteVerificationService(JdbcTemplate jdbc,
            InstallationSecretStore secrets, ArcaWsaaClient wsaa, ArcaWsfeClient wsfe) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.wsaa = wsaa;
        this.wsfe = wsfe;
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public VerificationResult verify() {
        List<Setup> rows = jdbc.query("""
                SELECT cuit_emisor, punto_venta, certificado_secret_ref,
                       clave_privada_secret_ref, certificado_pendiente_secret_ref,
                       clave_privada_pendiente_secret_ref
                  FROM dimension_tech.arca_instalacion_configuracion
                 WHERE id = 1
                 FOR UPDATE
                """, (rs, n) -> new Setup(rs.getString("cuit_emisor"),
                (Integer) rs.getObject("punto_venta"), rs.getString("certificado_secret_ref"),
                rs.getString("clave_privada_secret_ref"), rs.getString("certificado_pendiente_secret_ref"),
                rs.getString("clave_privada_pendiente_secret_ref")));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Primero guardá los datos fiscales de ARCA");
        Setup setup = rows.get(0);
        boolean rotation = setup.pendingCertificateRef() != null || setup.pendingPrivateKeyRef() != null;
        String certificateRef = rotation ? setup.pendingCertificateRef() : setup.activeCertificateRef();
        String privateKeyRef = rotation ? setup.pendingPrivateKeyRef() : setup.activePrivateKeyRef();
        if (setup.cuit() == null || !setup.cuit().matches("[0-9]{11}")
                || setup.pointOfSale() == null || setup.pointOfSale() < 1
                || certificateRef == null || privateKeyRef == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Faltan datos fiscales o credenciales para verificar ARCA");
        }

        String stage = "Certificado ARCA";
        final String certificateCuit;
        final X509Certificate certificate;
        final long lastAuthorized;
        try {
            String certificatePem = secrets.require(certificateRef);
            String privateKeyPem = secrets.require(privateKeyRef);
            certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(certificatePem.getBytes(StandardCharsets.UTF_8)));
            certificate.checkValidity();
            certificateCuit = extractCuit(certificate);
            if (!setup.cuit().equals(certificateCuit)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El CUIT del certificado no coincide con el CUIT fiscal configurado");
            }
            stage = "WSAA";
            ArcaWsaaClient.Ticket ticket = wsaa.accessTicketForVerification("wsfe", certificatePem, privateKeyPem);
            stage = "WSFEv1";
            lastAuthorized = wsfe.verifyConnection(setup.pointOfSale(), setup.cuit(), ticket);
        } catch (Exception ex) {
            ArcaVerificationFailure failure = switch (ex) {
                case ArcaVerificationFailure diagnostic -> diagnostic;
                case ResponseStatusException status -> new ArcaVerificationFailure(status.getStatusCode(), stage,
                        status.getReason() == null ? "Verificación rechazada" : status.getReason());
                case java.security.cert.CertificateExpiredException expired ->
                        new ArcaVerificationFailure(HttpStatus.CONFLICT, stage, "El certificado está vencido");
                case java.security.cert.CertificateNotYetValidException early ->
                        new ArcaVerificationFailure(HttpStatus.CONFLICT, stage, "El certificado aún no está vigente");
                default -> stage.equals("Certificado ARCA")
                        ? new ArcaVerificationFailure(HttpStatus.BAD_GATEWAY, stage, "No se pudieron leer las credenciales")
                        : ArcaVerificationFailure.remote(stage, ex);
            };
            String event = rotation ? "RENOVACION_CERTIFICADO_VERIFICACION_ERROR" : "VERIFICACION_REMOTA_ERROR";
            LOG.warn("{} · {}", event, failure.getReason());
            audit(event, failure.getReason());
            if (!rotation) {
                jdbc.update("""
                        UPDATE dimension_tech.arca_instalacion_configuracion
                           SET certificado_verificado = FALSE, clave_verificada = FALSE,
                               wsaa_verificado = FALSE, wsfev1_verificado = FALSE,
                               estado = 'ERROR', emision_habilitada = FALSE,
                               ultima_verificacion_en = now(), actualizado_en = now()
                         WHERE id = 1
                        """);
            }
            throw failure;
        }

        if (rotation) {
            if (setup.activeCertificateRef() != null) enqueueRetirement(setup.activeCertificateRef());
            if (setup.activePrivateKeyRef() != null) enqueueRetirement(setup.activePrivateKeyRef());
        }
        jdbc.update("""
                UPDATE dimension_tech.arca_instalacion_configuracion
                   SET certificado_secret_ref = CASE WHEN ? THEN certificado_pendiente_secret_ref ELSE certificado_secret_ref END,
                       clave_privada_secret_ref = CASE WHEN ? THEN clave_privada_pendiente_secret_ref ELSE clave_privada_secret_ref END,
                       certificado_numero_serie = CASE WHEN ? THEN certificado_pendiente_numero_serie ELSE certificado_numero_serie END,
                       certificado_valido_desde = ?,
                       certificado_valido_hasta = ?,
                       certificado_pendiente_secret_ref = NULL,
                       clave_privada_pendiente_secret_ref = NULL,
                       certificado_pendiente_numero_serie = NULL,
                       certificado_pendiente_valido_desde = NULL,
                       certificado_pendiente_valido_hasta = NULL,
                       certificado_cuit = ?, certificado_verificado = TRUE,
                       clave_verificada = TRUE, wsaa_verificado = TRUE,
                       wsfev1_verificado = TRUE, estado = 'VERIFICADA',
                       ultima_verificacion_en = now(), emision_habilitada = FALSE,
                       actualizado_en = now()
                 WHERE id = 1
                """, rotation, rotation, rotation, java.sql.Timestamp.from(certificate.getNotBefore().toInstant()),
                java.sql.Timestamp.from(certificate.getNotAfter().toInstant()), certificateCuit);
        audit(rotation ? "RENOVACION_CERTIFICADO_PROMOVIDA" : "VERIFICACION_REMOTA_OK",
                "Certificado, CUIT, WSAA y WSFEv1 verificados; emisión continúa bloqueada");
        return new VerificationResult(true, true, true, true, false,
                "VERIFICADA", lastAuthorized,
                rotation
                    ? "El nuevo certificado fue verificado y activado. La emisión continúa bloqueada hasta habilitación administrativa."
                    : "ARCA respondió correctamente en el entorno seleccionado. La emisión sigue deshabilitada.");
    }

    /** Retry durable cleanup; failed deletes remain queued for the next attempt. */
    public int cleanupRetiredSecrets() {
        List<RetiredSecret> pending = jdbc.query("""
                SELECT id, secret_ref FROM dimension_tech.arca_secretos_pendientes_limpieza
                 ORDER BY creado_en ASC LIMIT 50
                """, (rs, n) -> new RetiredSecret(rs.getObject("id", java.util.UUID.class),
                rs.getString("secret_ref")));
        int removed = 0;
        for (RetiredSecret item : pending) {
            try {
                secrets.delete(item.reference());
                jdbc.update("DELETE FROM dimension_tech.arca_secretos_pendientes_limpieza WHERE id = ?",
                        item.id());
                removed++;
            } catch (RuntimeException ex) {
                jdbc.update("""
                        UPDATE dimension_tech.arca_secretos_pendientes_limpieza
                           SET intentos = intentos + 1, ultimo_intento_en = now(),
                               ultimo_error = 'No se pudo retirar del almacén seguro'
                         WHERE id = ?
                        """, item.id());
            }
        }
        return removed;
    }

    private void enqueueRetirement(String reference) {
        jdbc.update("""
                INSERT INTO dimension_tech.arca_secretos_pendientes_limpieza (secret_ref)
                VALUES (?) ON CONFLICT (secret_ref) DO NOTHING
                """, reference);
    }

    @Transactional
    public void discardPendingCredentials() {
        List<Setup> rows = jdbc.query("""
                SELECT certificado_pendiente_secret_ref, clave_privada_pendiente_secret_ref,
                       certificado_secret_ref
                  FROM dimension_tech.arca_instalacion_configuracion
                 WHERE id = 1 FOR UPDATE
                """, (rs, n) -> new Setup(null, null, rs.getString("certificado_secret_ref"),
                null, rs.getString("certificado_pendiente_secret_ref"),
                rs.getString("clave_privada_pendiente_secret_ref")));
        if (rows.isEmpty()) return;
        Setup setup = rows.get(0);
        if (setup.pendingCertificateRef() == null && setup.pendingPrivateKeyRef() == null) return;
        if (setup.pendingCertificateRef() != null) enqueueRetirement(setup.pendingCertificateRef());
        if (setup.pendingPrivateKeyRef() != null) enqueueRetirement(setup.pendingPrivateKeyRef());
        jdbc.update("""
                UPDATE dimension_tech.arca_instalacion_configuracion
                   SET certificado_pendiente_secret_ref = NULL,
                       clave_privada_pendiente_secret_ref = NULL,
                       certificado_pendiente_numero_serie = NULL,
                       certificado_pendiente_valido_desde = NULL,
                       certificado_pendiente_valido_hasta = NULL,
                       estado = CASE WHEN certificado_secret_ref IS NULL THEN 'INCOMPLETA' ELSE estado END,
                       actualizado_en = now()
                 WHERE id = 1
                """);
        audit("RENOVACION_CERTIFICADO_DESCARTADA",
                "Se descartó el candidato pendiente; las credenciales activas se conservaron");
    }

    @Transactional
    public void enableSandboxIssuance() {
        Integer ready = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.arca_instalacion_configuracion
                 WHERE id = 1
                   AND estado = 'VERIFICADA'
                   AND certificado_verificado = TRUE AND clave_verificada = TRUE
                   AND wsaa_verificado = TRUE AND wsfev1_verificado = TRUE
                   AND certificado_cuit = cuit_emisor
                   AND cuit_emisor IS NOT NULL AND punto_venta IS NOT NULL
                   AND certificado_secret_ref LIKE 'jceks://sha256/%'
                   AND clave_privada_secret_ref LIKE 'jceks://sha256/%'
                   AND certificado_valido_hasta > now()
                   AND certificado_pendiente_secret_ref IS NULL
                   AND clave_privada_pendiente_secret_ref IS NULL
                """, Integer.class);
        if (ready == null || ready != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede habilitar: faltan verificaciones válidas o hay una renovación pendiente");
        }
        jdbc.update("""
                UPDATE dimension_tech.arca_instalacion_configuracion
                   SET emision_habilitada = TRUE, actualizado_en = now()
                 WHERE id = 1 AND estado = 'VERIFICADA'
                """);
        audit("EMISION_ARCA_HABILITADA",
                "Habilitación administrativa explícita en el entorno verificado");
    }

    @Transactional
    public void disableIssuance() {
        jdbc.update("""
                UPDATE dimension_tech.arca_instalacion_configuracion
                   SET emision_habilitada = FALSE, actualizado_en = now()
                 WHERE id = 1
                """);
        audit("EMISION_DESHABILITADA", "Emisión fiscal bloqueada por administración");
    }

    static String extractCuit(X509Certificate certificate) {
        X500Principal subject = certificate.getSubjectX500Principal();
        // RFC2253 renders serialNumber (2.5.4.5) as #<hex DER>. Read the original ASN.1 value.
        for (var rdn : X500Name.getInstance(subject.getEncoded()).getRDNs(BCStyle.SERIALNUMBER)) {
            for (var attribute : rdn.getTypesAndValues()) {
                if (BCStyle.SERIALNUMBER.equals(attribute.getType()) && attribute.getValue() instanceof ASN1String serial) {
                    String cuit = findCuit(serial.getString());
                    if (cuit != null) return cuit;
                }
            }
        }
        for (String format : List.of(X500Principal.RFC1779, X500Principal.CANONICAL)) {
            String cuit = findCuit(subject.getName(format));
            if (cuit != null) return cuit;
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El certificado no contiene un CUIT identificable en su titular");
    }

    private static String findCuit(String text) {
        Matcher matcher = CUIT_IN_SUBJECT.matcher(text);
        while (matcher.find()) {
            String digits = matcher.group(1).replaceAll("[^0-9]", "");
            if (digits.length() == 11) return digits;
        }
        return null;
    }

    private void audit(String event, String detail) {
        jdbc.update("""
                INSERT INTO dimension_tech.arca_configuracion_auditoria
                    (evento, resultado, codigo_correlacion, detalle_saneado)
                VALUES (?, ?, gen_random_uuid(), ?)
                """, event, event.endsWith("_OK") || event.equals("RENOVACION_CERTIFICADO_PROMOVIDA")
                        || event.equals("EMISION_ARCA_HABILITADA")
                        || event.equals("EMISION_DESHABILITADA") || event.equals("RENOVACION_CERTIFICADO_DESCARTADA") ? "OK" : "ERROR", detail);
    }

    private record Setup(String cuit, Integer pointOfSale, String activeCertificateRef,
            String activePrivateKeyRef, String pendingCertificateRef, String pendingPrivateKeyRef) {}
    private record RetiredSecret(java.util.UUID id, String reference) {}

    public record VerificationResult(boolean certificateVerified, boolean keyVerified,
            boolean wsaaVerified, boolean wsfev1Verified, boolean issuanceEnabled,
            String status, long lastAuthorizedVoucher, String message) {}
}
