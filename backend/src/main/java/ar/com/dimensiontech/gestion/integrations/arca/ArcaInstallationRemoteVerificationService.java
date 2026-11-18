package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.integrations.InstallationSecretStore;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Remote ARCA checks for one installation. It never authorizes fiscal issuance. */
@Service
public class ArcaInstallationRemoteVerificationService {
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

    public VerificationResult verify() {
        List<Setup> rows = jdbc.query("""
                SELECT cuit_emisor, punto_venta, certificado_secret_ref,
                       clave_privada_secret_ref, certificado_valido_hasta
                  FROM dimension_tech.arca_instalacion_configuracion
                 WHERE id = 1 AND ambiente = 'HOMOLOGACION'
                """, (rs, n) -> new Setup(rs.getString("cuit_emisor"),
                (Integer) rs.getObject("punto_venta"), rs.getString("certificado_secret_ref"),
                rs.getString("clave_privada_secret_ref"),
                rs.getObject("certificado_valido_hasta", java.time.OffsetDateTime.class)));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Primero guardá los datos fiscales de ARCA");
        Setup setup = rows.get(0);
        if (setup.cuit() == null || !setup.cuit().matches("[0-9]{11}")
                || setup.pointOfSale() == null || setup.pointOfSale() < 1
                || setup.certificateRef() == null || setup.privateKeyRef() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Faltan datos fiscales o credenciales para verificar ARCA");
        }

        try {
            String certificatePem = secrets.require(setup.certificateRef());
            String privateKeyPem = secrets.require(setup.privateKeyRef());
            X509Certificate certificate = (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(
                            certificatePem.getBytes(StandardCharsets.UTF_8)));
            certificate.checkValidity();
            String certificateCuit = extractCuit(certificate);
            if (!setup.cuit().equals(certificateCuit)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El CUIT del certificado no coincide con el CUIT fiscal configurado");
            }

            ArcaWsaaClient.Ticket ticket = wsaa.accessTicketForVerification(
                    "wsfe", certificatePem, privateKeyPem);
            long lastAuthorized = wsfe.verifyConnection(setup.pointOfSale(), setup.cuit(), ticket);

            jdbc.update("""
                    UPDATE dimension_tech.arca_instalacion_configuracion
                       SET certificado_cuit = ?, certificado_valido_desde = ?,
                           certificado_valido_hasta = ?, certificado_verificado = TRUE,
                           clave_verificada = TRUE, wsaa_verificado = TRUE,
                           wsfev1_verificado = TRUE, estado = 'VERIFICADA',
                           ultima_verificacion_en = now(), emision_habilitada = FALSE,
                           actualizado_en = now()
                     WHERE id = 1
                    """, certificateCuit, certificate.getNotBefore().toInstant(),
                    certificate.getNotAfter().toInstant());
            audit("VERIFICACION_REMOTA_OK",
                    "Certificado, CUIT, WSAA y WSFEv1 verificados; emisión continúa bloqueada");
            return new VerificationResult(true, true, true, true, false,
                    "VERIFICADA", lastAuthorized,
                    "ARCA respondió correctamente en homologación. La emisión sigue deshabilitada.");
        } catch (Exception ex) {
            jdbc.update("""
                    UPDATE dimension_tech.arca_instalacion_configuracion
                       SET certificado_verificado = FALSE, clave_verificada = FALSE,
                           wsaa_verificado = FALSE, wsfev1_verificado = FALSE,
                           estado = 'ERROR', emision_habilitada = FALSE,
                           ultima_verificacion_en = now(), actualizado_en = now()
                     WHERE id = 1
                    """);
            audit("VERIFICACION_REMOTA_ERROR",
                    "La verificación no se completó; revisar credenciales, certificado y conexión");
            if (ex instanceof ResponseStatusException status
                    && (status.getStatusCode().is4xxClientError()
                        || status.getStatusCode().is5xxServerError())) {
                throw status;
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo completar la verificación remota de ARCA en homologación");
        }
    }

    public void enableSandboxIssuance() {
        Integer ready = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.arca_instalacion_configuracion
                 WHERE id = 1 AND ambiente = 'HOMOLOGACION'
                   AND estado = 'VERIFICADA'
                   AND certificado_verificado = TRUE AND clave_verificada = TRUE
                   AND wsaa_verificado = TRUE AND wsfev1_verificado = TRUE
                   AND certificado_cuit = cuit_emisor
                   AND cuit_emisor IS NOT NULL AND punto_venta IS NOT NULL
                   AND certificado_secret_ref LIKE 'jceks://sha256/%'
                   AND clave_privada_secret_ref LIKE 'jceks://sha256/%'
                   AND certificado_valido_hasta > now()
                """, Integer.class);
        if (ready == null || ready != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede habilitar: faltan verificaciones válidas de certificado, CUIT, WSAA o WSFEv1");
        }
        jdbc.update("""
                UPDATE dimension_tech.arca_instalacion_configuracion
                   SET emision_habilitada = TRUE, actualizado_en = now()
                 WHERE id = 1 AND ambiente = 'HOMOLOGACION' AND estado = 'VERIFICADA'
                """);
        audit("EMISION_HOMOLOGACION_HABILITADA",
                "Habilitación administrativa explícita; producción continúa bloqueada");
    }

    public void disableIssuance() {
        jdbc.update("""
                UPDATE dimension_tech.arca_instalacion_configuracion
                   SET emision_habilitada = FALSE, actualizado_en = now()
                 WHERE id = 1
                """);
        audit("EMISION_DESHABILITADA", "Emisión fiscal bloqueada por administración");
    }

    private String extractCuit(X509Certificate certificate) {
        Matcher matcher = CUIT_IN_SUBJECT.matcher(certificate.getSubjectX500Principal().getName("RFC2253"));
        while (matcher.find()) {
            String digits = matcher.group(1).replaceAll("[^0-9]", "");
            if (digits.length() == 11) return digits;
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El certificado no contiene un CUIT identificable en su titular");
    }

    private void audit(String event, String detail) {
        jdbc.update("""
                INSERT INTO dimension_tech.arca_configuracion_auditoria
                    (evento, resultado, codigo_correlacion, detalle_saneado)
                VALUES (?, ?, gen_random_uuid(), ?)
                """, event, event.endsWith("_OK") || event.equals("EMISION_HOMOLOGACION_HABILITADA")
                        || event.equals("EMISION_DESHABILITADA") ? "OK" : "ERROR", detail);
    }

    private record Setup(String cuit, Integer pointOfSale, String certificateRef,
            String privateKeyRef, java.time.OffsetDateTime certificateValidUntil) {}

    public record VerificationResult(boolean certificateVerified, boolean keyVerified,
            boolean wsaaVerified, boolean wsfev1Verified, boolean issuanceEnabled,
            String status, long lastAuthorizedVoucher,
            String message) {}
}
