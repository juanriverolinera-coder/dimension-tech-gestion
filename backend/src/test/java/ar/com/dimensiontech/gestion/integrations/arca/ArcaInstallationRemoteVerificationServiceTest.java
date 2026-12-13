package ar.com.dimensiontech.gestion.integrations.arca;

import static ar.com.dimensiontech.gestion.integrations.arca.ArcaInstallationRemoteVerificationService.extractCuit;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.security.KeyPairGenerator;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.Date;
import javax.security.auth.x500.X500Principal;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class ArcaInstallationRemoteVerificationServiceTest {
    @Test
    void extractsWsassCuitFromHexEncodedSerialNumber() throws Exception {
        var cert = certificate("O=Dimension Tech,CN=DimensionTechHomo,serialNumber=CUIT 20142164001");
        assertTrue(cert.getSubjectX500Principal().getName(X500Principal.RFC2253).contains("2.5.4.5=#1310"));
        assertEquals("20142164001", extractCuit(cert));
    }

    @Test
    void prefersSerialNumberOverCuitInDisplayName() throws Exception {
        var cert = certificate("2.5.4.5=CUIT 20-14216400-1,CN=CUIT 20999999999");
        assertEquals("20142164001", extractCuit(cert));
    }

    @Test
    void stillReadsHumanReadableCuit() throws Exception {
        assertEquals("20142164001", extractCuit(certificate("CN=cuit 20-14216400-1")));
    }

    @Test
    void rejectsSerialNumberWithoutAnIdentifiableCuit() throws Exception {
        var cert = certificate("CN=DimensionTechHomo,serialNumber=CUIT 12345");
        var error = assertThrows(ResponseStatusException.class, () -> extractCuit(cert));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    private static X509Certificate certificate(String subject) throws Exception {
        var keys = KeyPairGenerator.getInstance("RSA").generateKeyPair();
        var name = new X500Name(subject);
        var now = Instant.now();
        var signed = new JcaX509v3CertificateBuilder(name, BigInteger.ONE, Date.from(now.minusSeconds(60)),
                Date.from(now.plusSeconds(3600)), name, keys.getPublic())
                .build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate()));
        return (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(signed.getEncoded()));
    }
}
