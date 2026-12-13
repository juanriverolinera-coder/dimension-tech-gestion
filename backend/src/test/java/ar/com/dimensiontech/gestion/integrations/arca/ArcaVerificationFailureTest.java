package ar.com.dimensiontech.gestion.integrations.arca;

import static org.junit.jupiter.api.Assertions.*;

import java.net.UnknownHostException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

class ArcaVerificationFailureTest {
    @Test
    void soapFaultKeepsOnlyCodeAndPlainReason() throws Exception {
        var root = ArcaWsaaClient.parseXml("""
                <Envelope><Fault><Code><Value>soap:Sender</Value></Code>
                <Reason><Text>Acceso denegado<token>privado</token></Text></Reason>
                <Detail>datos privados</Detail></Fault></Envelope>
                """).getDocumentElement();
        var failure = assertThrows(ArcaVerificationFailure.class,
                () -> ArcaVerificationFailure.checkFault(root, "WSFEv1"));
        assertEquals("WSFEv1 · soap:Sender · Acceso denegado", failure.getReason());
    }

    @Test
    void boundsAuditDetailAndRemovesIdentifiersAndLogBreaks() {
        String message = "CUIT 20-11111111-2\r\n" + "motivo largo ".repeat(100);
        String reason = ArcaVerificationFailure.rejection("WSAA", "", message).getReason();
        assertEquals(240, reason.length());
        assertTrue(reason.startsWith("WSAA · CUIT [dato] motivo largo"));
        assertEquals("WSAA · Error [dato protegido]", ArcaVerificationFailure.rejection("WSAA", "",
                "Error -----BEGIN PRIVATE KEY-----\nprivado").getReason());
    }

    @Test
    void masksUntrustedNetworkMessagesAndNonSoapBodies() {
        var dns = new ResourceAccessException("URL privada", new UnknownHostException("host privado"));
        assertEquals("WSAA · No se pudo resolver el servidor (DNS)", ArcaVerificationFailure.remote("WSAA", dns).getReason());
        var http = new HttpServerErrorException(HttpStatus.BAD_GATEWAY, "privado", null,
                "<html>privado</html>".getBytes(java.nio.charset.StandardCharsets.UTF_8), null);
        assertEquals("WSFEv1 · HTTP 502", ArcaVerificationFailure.remote("WSFEv1", http).getReason());
    }
}
