package ar.com.dimensiontech.gestion.integrations.arca;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.util.regex.Pattern;
import javax.net.ssl.SSLException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;
import org.w3c.dom.Element;

/** Only the bounded reason may cross the admin API, audit and log boundaries. */
final class ArcaVerificationFailure extends ResponseStatusException {
    private static final Pattern SENSITIVE = Pattern.compile(
            "(?iu)(?:<|>|-----BEGIN|\\w{1,16}://|\\bBearer\\s+|\\b(?:token|sign|cms|password|clave|authorization|firma|access_token|secret|private_key)"
            + "[\"']?\\s*[:=]|\\b(?:CN|SERIALNUMBER)=|[\\w+/=-]{40,}).*");

    ArcaVerificationFailure(HttpStatusCode status, String service, String detail) {
        super(status, safe(service + " · " + detail));
    }

    private static String safe(String text) {
        String line = text.substring(0, Math.min(2048, text.length())).replaceAll("[\\p{C}\\p{Z}]+", " ").strip();
        line = SENSITIVE.matcher(line).replaceAll("[dato protegido]")
                .replaceAll("\\d{2}[- ]\\d{8}[- ]\\d|\\d{8,}", "[dato]");
        return line.substring(0, Math.min(240, line.length()));
    }

    // getTextContent() also concatenates nested elements, which may contain credentials.
    private static String field(Element parent, String name) {
        Element element = ArcaWsaaClient.firstElementByLocalName(parent, name);
        if (element == null) return "";
        StringBuilder text = new StringBuilder();
        for (var node = element.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof org.w3c.dom.Text) text.append(node.getNodeValue());
        }
        return text.toString().strip();
    }

    static void checkInvoiceErrors(Element result) {
        Element error = ArcaWsaaClient.firstElementByLocalName(result, "Err");
        if (error == null) error = ArcaWsaaClient.firstElementByLocalName(result, "Obs");
        if (error != null) throw rejection("WSFEv1", field(error, "Code"), field(error, "Msg"));
    }

    static void checkFault(Element root, String service) {
        Element fault = "Fault".equals(root.getLocalName()) ? root : ArcaWsaaClient.firstElementByLocalName(root, "Fault");
        if (fault == null) return;
        String code = field(fault, "faultcode");
        if (code.isBlank()) code = field(fault, "Value");
        String reason = field(fault, "faultstring");
        if (reason.isBlank()) reason = field(fault, "Text");
        throw rejection(service, code, reason);
    }

    static ArcaVerificationFailure rejection(String service, String code, String reason) {
        String prefix = code != null && code.matches("[\\w.:-]{1,80}") ? code + " · " : "";
        return new ArcaVerificationFailure(HttpStatus.BAD_GATEWAY, service,
                prefix + (reason.isBlank() ? "ARCA rechazó la solicitud" : reason));
    }

    static ArcaVerificationFailure remote(String service, Exception error) {
        if (error instanceof RestClientResponseException http) {
            // SOAP 1.1 also returns faults with HTTP 500. Never echo an arbitrary HTTP body.
            String body = http.getResponseBodyAsString();
            if (body.stripLeading().startsWith("<")) {
                try {
                    Element root = ArcaWsaaClient.parseXml(body).getDocumentElement();
                    checkFault(root, service);
                    if ("WSFEv1".equals(service)) {
                        Element result = ArcaWsaaClient.firstElementByLocalName(root, "FECompUltimoAutorizadoResult");
                        if (result != null) checkInvoiceErrors(result);
                    }
                } catch (ArcaVerificationFailure fault) {
                    return fault;
                } catch (Exception ignored) {
                    // Non-SOAP response from the upstream server.
                }
            }
            return rejection(service, "", "HTTP " + http.getStatusCode().value());
        }
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof UnknownHostException) return rejection(service, "", "No se pudo resolver el servidor (DNS)");
            if (cause instanceof SSLException) return rejection(service, "", "Falló la conexión segura TLS. Revisá el certificado y la fecha del sistema");
            if (cause instanceof SocketTimeoutException || cause instanceof HttpTimeoutException)
                return rejection(service, "", "Se agotó el tiempo de espera de la conexión");
            if (cause instanceof ConnectException) return rejection(service, "", "No se pudo establecer la conexión con el servidor");
        }
        if (error instanceof org.springframework.web.client.ResourceAccessException)
            return rejection(service, "", "Error de red al comunicarse con ARCA");
        return rejection(service, "", "La respuesta de ARCA está incompleta o tiene un formato inválido");
    }
}
