package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.integrations.SecretProvider;
import ar.com.dimensiontech.gestion.integrations.InstallationSecretStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.Security;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.SignerInfoGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

/**
 * Sandbox-only WSAA client. It signs the LoginTicketRequest in CMS and keeps
 * short-lived access tickets in memory; credentials and tickets are never logged or persisted.
 */
@Service
public class ArcaWsaaClient {
    private static final ZoneId AR_ZONE = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final DateTimeFormatter TRA_TIME = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private final RestClient http;
    private final IntegrationProperties.Arca properties;
    private final SecretProvider secrets;
    private final JdbcTemplate jdbc;
    private final InstallationSecretStore installationSecrets;
    private final ConcurrentHashMap<String, Ticket> tickets = new ConcurrentHashMap<>();
    private final AtomicLong uniqueIds = new AtomicLong();

    public ArcaWsaaClient(RestClient.Builder builder, IntegrationProperties integrationProperties,
            SecretProvider secrets) {
        this(builder, integrationProperties, secrets, null, null);
    }

    @Autowired
    public ArcaWsaaClient(RestClient.Builder builder, IntegrationProperties integrationProperties,
            SecretProvider secrets, JdbcTemplate jdbc, InstallationSecretStore installationSecrets) {
        this.properties = integrationProperties.arca();
        this.secrets = secrets;
        this.jdbc = jdbc;
        this.installationSecrets = installationSecrets;
        this.http = builder.build();
    }

    public synchronized Ticket accessTicket(String service) {
        requireSandbox();
        if (service == null || !service.matches("[a-z][a-z0-9_]{1,63}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Identificador de servicio ARCA inválido");
        }
        String certificateReference = properties.certificateSecretReference();
        String privateKeyReference = properties.privateKeySecretReference();
        if (installationSecrets != null && jdbc != null) {
            List<CredentialReferences> configured = jdbc.query("""
                    SELECT certificado_secret_ref, clave_privada_secret_ref
                      FROM dimension_tech.arca_instalacion_configuracion
                     WHERE id = 1
                       AND certificado_secret_ref IS NOT NULL
                       AND clave_privada_secret_ref IS NOT NULL
                    """, (rs, n) -> new CredentialReferences(
                    rs.getString("certificado_secret_ref"), rs.getString("clave_privada_secret_ref")));
            if (configured.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "La instalación no tiene credenciales ARCA configuradas");
            }
            certificateReference = configured.get(0).certificateReference();
            privateKeyReference = configured.get(0).privateKeyReference();
            if (!certificateReference.startsWith("jceks://")
                    || !privateKeyReference.startsWith("jceks://")) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Las credenciales fiscales no están guardadas en el almacén seguro de esta instalación");
            }
        }
        String cacheKey = endpointUrl() + ":" + service + ":" + certificateReference + ":" + privateKeyReference;
        Ticket cached = tickets.get(cacheKey);
        if (cached != null && cached.expiresAt().isAfter(Instant.now().plus(Duration.ofMinutes(5)))) {
            return cached;
        }
        try {
            String certificatePem = installationSecrets != null && certificateReference.startsWith("jceks://")
                    ? installationSecrets.require(certificateReference)
                    : secrets.requireSecret(certificateReference);
            String privateKeyPem = installationSecrets != null && privateKeyReference.startsWith("jceks://")
                    ? installationSecrets.require(privateKeyReference)
                    : secrets.requireSecret(privateKeyReference);
            X509Certificate certificate = readCertificate(certificatePem);
            certificate.checkValidity();
            PrivateKey privateKey = readPrivateKey(privateKeyPem);
            Instant now = Instant.now();
            long uniqueId = uniqueIds.updateAndGet(previous -> Math.max(now.getEpochSecond(), previous + 1));
            String tra = buildLoginTicketRequest(service, now, uniqueId);
            String cms = signCms(tra, certificate, privateKey);
            String soap = soapRequest(cms);
            String response = http.post().uri(endpointUrl())
                    .contentType(MediaType.parseMediaType("text/xml;charset=UTF-8"))
                    .header(HttpHeaders.ACCEPT, MediaType.TEXT_XML_VALUE)
                    .header("SOAPAction", "\"\"")
                    .body(soap).retrieve().body(String.class);
            Ticket ticket = parseTicket(response);
            if (!ticket.expiresAt().isAfter(Instant.now())) {
                throw new IllegalStateException("ARCA devolvió un ticket vencido");
            }
            tickets.put(cacheKey, ticket);
            return ticket;
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            // Do not expose provider payloads, certificate material, key contents or SOAP faults to callers.
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo obtener el ticket de acceso de ARCA");
        }
    }

    private static final String PRODUCTION_URL = "https://wsaa.afip.gov.ar/ws/services/LoginCms";

    private boolean production() {
        return jdbc != null && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.arca_instalacion_configuracion
                 WHERE id = 1 AND ambiente = 'PRODUCCION')
                """, Boolean.class));
    }

    private String endpointUrl() {
        return production() ? PRODUCTION_URL : properties.wsaaUrl();
    }

    private void requireSandbox() {
        boolean installationConfigurationAvailable = false;
        if (installationSecrets != null && jdbc != null) {
            Integer configured = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.arca_instalacion_configuracion
                     WHERE id = 1
                       AND certificado_secret_ref IS NOT NULL
                       AND clave_privada_secret_ref IS NOT NULL
                    """, Integer.class);
            installationConfigurationAvailable = configured != null && configured == 1;
        }
        if (properties == null || (!production() && !"sandbox".equalsIgnoreCase(properties.environment()))
                || (!installationConfigurationAvailable && (!properties.enabled()
                    || properties.certificateSecretReference() == null
                    || properties.privateKeySecretReference() == null))) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "ARCA WSAA no está habilitado para el entorno elegido");
        }
        requireSandboxEndpoint();
    }

    private void requireSandboxEndpoint() {
        if (properties == null || (!production() && !"sandbox".equalsIgnoreCase(properties.environment()))
                || endpointUrl() == null || endpointUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "La verificación de ARCA requiere un entorno de ARCA válido");
        }
        java.net.URI endpoint = java.net.URI.create(endpointUrl());
        String host = endpoint.getHost();
        if (!"https".equalsIgnoreCase(endpoint.getScheme()) || host == null
                || !(production() ? java.net.URI.create(PRODUCTION_URL).getHost() : "wsaahomo.afip.gov.ar").equalsIgnoreCase(host) || endpoint.getUserInfo() != null
                || (endpoint.getPort() != -1 && endpoint.getPort() != 443)
                || endpoint.getQuery() != null || endpoint.getFragment() != null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Se bloqueó la conexión: el endpoint configurado no corresponde al entorno de ARCA");
        }
    }

    /** Performs a fresh WSAA login with the credentials stored for this installation. */
    public Ticket accessTicketForVerification(String service, String certificatePem, String privateKeyPem) {
        requireSandboxEndpoint();
        if (service == null || !service.matches("[a-z][a-z0-9_]{1,63}")
                || certificatePem == null || privateKeyPem == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Faltan datos para verificar WSAA");
        }
        final String soap;
        try {
            X509Certificate certificate = readCertificate(certificatePem);
            certificate.checkValidity();
            PrivateKey privateKey = readPrivateKey(privateKeyPem);
            Instant now = Instant.now();
            long uniqueId = uniqueIds.updateAndGet(previous -> Math.max(now.getEpochSecond(), previous + 1));
            String tra = buildLoginTicketRequest(service, now, uniqueId);
            String cms = signCms(tra, certificate, privateKey);
            soap = soapRequest(cms);
        } catch (Exception ex) {
            throw ArcaVerificationFailure.rejection("WSAA", "", "No se pudo firmar la solicitud. Revisá el certificado y la clave privada");
        }
        try {
            String response = http.post().uri(endpointUrl())
                    .contentType(MediaType.parseMediaType("text/xml;charset=UTF-8"))
                    .header(HttpHeaders.ACCEPT, MediaType.TEXT_XML_VALUE)
                    .header("SOAPAction", "\"\"")
                    .body(soap).retrieve().body(String.class);
            Document document = parseXml(response);
            ArcaVerificationFailure.checkFault(document.getDocumentElement(), "WSAA");
            Ticket ticket = parseTicket(document);
            if (!ticket.expiresAt().isAfter(Instant.now())) {
                throw ArcaVerificationFailure.rejection("WSAA", "", "ARCA devolvió un ticket vencido");
            }
            return ticket;
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw ArcaVerificationFailure.remote("WSAA", ex);
        }
    }

    static String buildLoginTicketRequest(String service, Instant now) {
        return buildLoginTicketRequest(service, now, now.getEpochSecond());
    }

    static String buildLoginTicketRequest(String service, Instant now, long uniqueId) {
        LocalDateTime localNow = LocalDateTime.ofInstant(now, AR_ZONE);
        return "<loginTicketRequest version=\"1.0\"><header><uniqueId>" + uniqueId
                + "</uniqueId><generationTime>" + TRA_TIME.format(localNow.minusMinutes(10))
                + "</generationTime><expirationTime>" + TRA_TIME.format(localNow.plusMinutes(10))
                + "</expirationTime></header><service>" + service
                + "</service></loginTicketRequest>";
    }

    static String soapRequest(String cms) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "xmlns:wsaa=\"http://wsaa.view.sua.dvadac.desein.afip.gov\">"
                + "<soapenv:Header/><soapenv:Body><wsaa:loginCms><wsaa:in0><![CDATA["
                + cms + "]]></wsaa:in0></wsaa:loginCms></soapenv:Body></soapenv:Envelope>";
    }

    private String signCms(String tra, X509Certificate certificate, PrivateKey privateKey) throws Exception {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        ContentSigner signer = new JcaContentSignerBuilder("SHA256withRSA")
                .setProvider(BouncyCastleProvider.PROVIDER_NAME).build(privateKey);
        var digestProvider = new JcaDigestCalculatorProviderBuilder()
                .setProvider(BouncyCastleProvider.PROVIDER_NAME).build();
        SignerInfoGenerator signerInfo = new JcaSignerInfoGeneratorBuilder(digestProvider)
                .build(signer, certificate);
        CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
        generator.addSignerInfoGenerator(signerInfo);
        generator.addCertificates(new JcaCertStore(List.of(certificate)));
        CMSSignedData signed = generator.generate(
                new CMSProcessableByteArray(tra.getBytes(StandardCharsets.UTF_8)), true);
        String encoded = Base64.getMimeEncoder(64, new byte[] {'\n'})
                .encodeToString(signed.getEncoded());
        return "-----BEGIN CMS-----\n" + encoded + "\n-----END CMS-----";
    }

    private X509Certificate readCertificate(String pem) throws Exception {
        byte[] bytes = pem.getBytes(StandardCharsets.UTF_8);
        return (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(bytes));
    }

    private PrivateKey readPrivateKey(String pem) throws Exception {
        try (PEMParser parser = new PEMParser(new StringReader(pem))) {
            Object object = parser.readObject();
            JcaPEMKeyConverter converter = new JcaPEMKeyConverter()
                    .setProvider(BouncyCastleProvider.PROVIDER_NAME);
            if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
                Security.addProvider(new BouncyCastleProvider());
            }
            if (object instanceof PEMKeyPair pair) return converter.getKeyPair(pair).getPrivate();
            if (object instanceof PrivateKeyInfo keyInfo) return converter.getPrivateKey(keyInfo);
            throw new IllegalArgumentException("La referencia no contiene una clave privada PEM compatible");
        }
    }

    static Ticket parseTicket(String soapResponse) throws Exception {
        return parseTicket(parseXml(soapResponse));
    }

    private static Ticket parseTicket(Document soap) throws Exception {
        Element returnNode = firstElementByLocalName(soap.getDocumentElement(), "loginCmsReturn");
        if (returnNode == null) throw new IllegalStateException("Respuesta WSAA sin loginCmsReturn");
        Document ticketXml = parseXml(returnNode.getTextContent().trim());
        Element root = ticketXml.getDocumentElement();
        Element credentials = firstElementByLocalName(root, "credentials");
        Element expiration = firstElementByLocalName(root, "expirationTime");
        if (credentials == null || expiration == null) throw new IllegalStateException("Ticket WSAA incompleto");
        String token = childText(credentials, "token");
        String sign = childText(credentials, "sign");
        String expiry = expiration.getTextContent().trim();
        Instant expiresAt;
        try {
            expiresAt = OffsetDateTime.parse(expiry).toInstant();
        } catch (java.time.format.DateTimeParseException ex) {
            expiresAt = LocalDateTime.parse(expiry).atZone(AR_ZONE).toInstant();
        }
        if (token.isBlank() || sign.isBlank()) throw new IllegalStateException("Credenciales WSAA vacías");
        return new Ticket(token, sign, expiresAt);
    }

    static Document parseXml(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var builder = factory.newDocumentBuilder();
        // Avoid the default parser printing fragments of malformed provider input to stderr.
        builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler());
        return builder.parse(new InputSource(new StringReader(xml)));
    }

    static Element firstElementByLocalName(Element parent, String name) {
        var nodes = parent.getElementsByTagNameNS("*", name);
        if (nodes.getLength() > 0) return (Element) nodes.item(0);
        var fallback = parent.getElementsByTagName(name);
        return fallback.getLength() > 0 ? (Element) fallback.item(0) : null;
    }

    static String childText(Element parent, String name) {
        Element child = firstElementByLocalName(parent, name);
        return child == null ? "" : child.getTextContent().trim();
    }

    private record CredentialReferences(String certificateReference, String privateKeyReference) {}

    public record Ticket(String token, String sign, Instant expiresAt) {}
}
