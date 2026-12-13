package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import ar.com.dimensiontech.gestion.integrations.SecretProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import org.w3c.dom.Element;

/** Sandbox-only SOAP client for the core WSFEv1 methods. Fiscal persistence and sequencing live above this gateway. */
@Service
public class ArcaWsfeClient implements ArcaGateway {
    private static final String NAMESPACE = "http://ar.gov.afip.dif.FEV1/";
    private static final DateTimeFormatter ARCA_DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,20}");
    private final RestClient http;
    private final IntegrationProperties.Arca properties;
    private final SecretProvider secrets;
    private final ArcaWsaaClient wsaa;
    private final JdbcTemplate jdbc;

    public ArcaWsfeClient(RestClient.Builder builder, IntegrationProperties integrationProperties,
            SecretProvider secrets, ArcaWsaaClient wsaa) {
        this(builder, integrationProperties, secrets, wsaa, null);
    }

    @Autowired
    public ArcaWsfeClient(RestClient.Builder builder, IntegrationProperties integrationProperties,
            SecretProvider secrets, ArcaWsaaClient wsaa, JdbcTemplate jdbc) {
        this.properties = integrationProperties.arca();
        this.secrets = secrets;
        this.wsaa = wsaa;
        this.jdbc = jdbc;
        this.http = builder.build();
    }

    /** Verifies the homologation WSFEv1 endpoint and the configured point of sale. */
    public long verifyConnection(int pointOfSale, String cuit, ArcaWsaaClient.Ticket ticket) {
        if (properties == null || (!production() && !"sandbox".equalsIgnoreCase(properties.environment()))
                || endpointUrl() == null || endpointUrl().isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "La verificación WSFEv1 requiere un entorno de ARCA válido");
        }
        java.net.URI endpoint = java.net.URI.create(endpointUrl());
        String host = endpoint.getHost();
        if (!"https".equalsIgnoreCase(endpoint.getScheme()) || host == null
                || !(production() ? java.net.URI.create(PRODUCTION_URL).getHost() : "wswhomo.afip.gov.ar").equalsIgnoreCase(host) || endpoint.getUserInfo() != null
                || (endpoint.getPort() != -1 && endpoint.getPort() != 443)
                || endpoint.getQuery() != null || endpoint.getFragment() != null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Se bloqueó la conexión: WSFEv1 no coincide con el entorno de ARCA");
        }
        if (pointOfSale < 1 || pointOfSale > 99998 || cuit == null || !cuit.matches("[0-9]{11}")
                || ticket == null || !ticket.expiresAt().isAfter(java.time.Instant.now())) {
            throw badRequest("Los datos de verificación WSFEv1 son inválidos");
        }
        String body = "<ar:FECompUltimoAutorizado>" + auth(ticket, cuit)
                + "<ar:PtoVta>" + pointOfSale + "</ar:PtoVta>"
                + "<ar:CbteTipo>11</ar:CbteTipo></ar:FECompUltimoAutorizado>";
        Element result = invoke("FECompUltimoAutorizado", body, "FECompUltimoAutorizadoResult", true);
        ArcaVerificationFailure.checkInvoiceErrors(result);
        return parseLong(ArcaWsaaClient.childText(result, "CbteNro"), "número autorizado");
    }

    @Override
    public void validateVoucher(AuthorizeVoucher command) {
        requireSandbox();
        validate(command, true);
    }

    @Override
    public LastAuthorizedVoucher lastAuthorizedVoucher(int pointOfSale, int voucherType) {
        requireSandbox();
        if (pointOfSale < 1 || voucherType < 1) throw badRequest("Punto de venta y tipo de comprobante son obligatorios");
        ArcaWsaaClient.Ticket ticket = wsaa.accessTicket("wsfe");
        String cuit = requireCuit();
        String body = "<ar:FECompUltimoAutorizado>" + auth(ticket, cuit)
                + "<ar:PtoVta>" + pointOfSale + "</ar:PtoVta>"
                + "<ar:CbteTipo>" + voucherType + "</ar:CbteTipo></ar:FECompUltimoAutorizado>";
        Element result = invoke("FECompUltimoAutorizado", body, "FECompUltimoAutorizadoResult");
        checkErrors(result);
        long number = parseLong(ArcaWsaaClient.childText(result, "CbteNro"), "número autorizado");
        return new LastAuthorizedVoucher(pointOfSale, voucherType, number);
    }

    @Override
    public java.util.List<FiscalCatalogEntry> vatRates() {
        requireSandbox();
        ArcaWsaaClient.Ticket ticket = wsaa.accessTicket("wsfe");
        Element result = invoke("FEParamGetTiposIva",
                "<ar:FEParamGetTiposIva>" + auth(ticket, requireCuit()) + "</ar:FEParamGetTiposIva>",
                "FEParamGetTiposIvaResult");
        checkErrors(result);
        return catalogEntries(result, "IvaTipo", false);
    }

    @Override
    public java.util.List<FiscalCatalogEntry> taxTypes() {
        requireSandbox();
        ArcaWsaaClient.Ticket ticket = wsaa.accessTicket("wsfe");
        Element result = invoke("FEParamGetTiposTributos",
                "<ar:FEParamGetTiposTributos>" + auth(ticket, requireCuit()) + "</ar:FEParamGetTiposTributos>",
                "FEParamGetTiposTributosResult");
        checkErrors(result);
        return catalogEntries(result, "TributoTipo", false);
    }

    @Override
    public java.util.List<FiscalCatalogEntry> receiverVatConditions(String voucherClass) {
        requireSandbox();
        if (voucherClass != null && !java.util.Set.of("A", "ALEY", "B", "C", "BU", "49")
                .contains(voucherClass.toUpperCase(java.util.Locale.ROOT))) {
            throw badRequest("Clase de comprobante inválida para consultar condición IVA");
        }
        ArcaWsaaClient.Ticket ticket = wsaa.accessTicket("wsfe");
        String classCode = voucherClass == null ? null : voucherClass.toUpperCase(java.util.Locale.ROOT);
        if ("BU".equals(classCode)) classCode = "49";
        String classXml = classCode == null || classCode.isBlank()
                ? "" : "<ar:ClaseCmp>" + xml(classCode) + "</ar:ClaseCmp>";
        String body = "<ar:FEParamGetCondicionFrenteIvaReceptor>" + auth(ticket, requireCuit())
                + classXml + "</ar:FEParamGetCondicionFrenteIvaReceptor>";
        Element result = invoke("FEParamGetCondicionIvaReceptor", body,
                "FEParamGetCondicionIvaReceptorResult");
        checkErrors(result);
        return catalogEntries(result, "CondicionIvaReceptor", true);
    }

    private java.util.List<FiscalCatalogEntry> catalogEntries(Element result, String elementName,
            boolean includeVoucherClass) {
        var nodes = result.getElementsByTagNameNS("*", elementName);
        if (nodes.getLength() == 0) nodes = result.getElementsByTagName(elementName);
        java.util.List<FiscalCatalogEntry> entries = new java.util.ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Element item = (Element) nodes.item(i);
            String rawId = ArcaWsaaClient.childText(item, "Id");
            try {
                entries.add(new FiscalCatalogEntry(Integer.parseInt(rawId),
                        ArcaWsaaClient.childText(item, "Desc"),
                        blankToNull(ArcaWsaaClient.childText(item, "FchDesde")),
                        blankToNull(ArcaWsaaClient.childText(item, "FchHasta")),
                        includeVoucherClass ? blankToNull(ArcaWsaaClient.childText(item, "Cmp_Clase")) : null));
            } catch (NumberFormatException ex) {
                throw providerFailure("ARCA devolvió un identificador de catálogo inválido");
            }
        }
        if (entries.isEmpty()) throw providerFailure("ARCA devolvió un catálogo vacío");
        return java.util.List.copyOf(entries);
    }

    @Override
    public AuthorizationResult authorize(AuthorizeVoucher command) {
        requireSandbox();
        validate(command);
        ArcaWsaaClient.Ticket ticket = wsaa.accessTicket("wsfe");
        String cuit = requireCuit();
        String body = "<ar:FECAESolicitar>" + auth(ticket, cuit)
                + "<ar:FeCAEReq><ar:FeCabReq><ar:CantReg>1</ar:CantReg>"
                + "<ar:PtoVta>" + command.pointOfSale() + "</ar:PtoVta>"
                + "<ar:CbteTipo>" + command.voucherType() + "</ar:CbteTipo></ar:FeCabReq>"
                + "<ar:FeDetReq><ar:FECAEDetRequest>"
                + "<ar:Concepto>" + command.concept() + "</ar:Concepto>"
                + "<ar:DocTipo>" + command.receiverDocumentType() + "</ar:DocTipo>"
                + "<ar:DocNro>" + command.receiverDocumentNumber() + "</ar:DocNro>"
                + "<ar:CbteDesde>" + command.voucherNumber() + "</ar:CbteDesde>"
                + "<ar:CbteHasta>" + command.voucherNumber() + "</ar:CbteHasta>"
                + "<ar:CbteFch>" + ARCA_DATE.format(command.issueDate()) + "</ar:CbteFch>"
                + amount("ImpTotal", command.totalAmount())
                + amount("ImpTotConc", command.nonTaxedAmount())
                + amount("ImpNeto", command.netAmount())
                + amount("ImpOpEx", command.exemptAmount())
                + amount("ImpTrib", command.otherTaxAmount())
                + amount("ImpIVA", command.taxAmount())
                + "<ar:MonId>" + command.currency() + "</ar:MonId>"
                + amount("MonCotiz", command.exchangeRate())
                + "<ar:CondicionIVAReceptorId>" + command.receiverTaxCondition()
                + "</ar:CondicionIVAReceptorId>" + associatedVouchers(command) + taxBreakdown(command) + vatBreakdown(command)
                + "</ar:FECAEDetRequest></ar:FeDetReq></ar:FeCAEReq></ar:FECAESolicitar>";
        Element result = invoke("FECAESolicitar", body, "FECAESolicitarResult");
        requireResponseCoordinates(result, "FeCabResp", command.pointOfSale(), command.voucherType());
        Element detail = ArcaWsaaClient.firstElementByLocalName(result, "FECAEDetResponse");
        if (detail == null) {
            checkErrors(result);
            throw providerFailure("ARCA no devolvió el detalle del comprobante");
        }
        long from = parseLong(ArcaWsaaClient.childText(detail, "CbteDesde"), "número inicial autorizado");
        long to = parseLong(ArcaWsaaClient.childText(detail, "CbteHasta"), "número final autorizado");
        if (from != command.voucherNumber() || to != command.voucherNumber()) {
            throw providerFailure("ARCA respondió con un rango de comprobantes distinto al reservado");
        }
        String outcome = ArcaWsaaClient.childText(detail, "Resultado");
        String cae = ArcaWsaaClient.childText(detail, "CAE");
        LocalDate due = parseDate(ArcaWsaaClient.childText(detail, "CAEFchVto"));
        ErrorDetail error = firstError(detail);
        if (error == null) error = firstError(result);
        return new AuthorizationResult(outcome, command.voucherNumber(), blankToNull(cae), due,
                error == null ? null : error.code(), error == null ? null : error.message());
    }

    @Override
    public AuthorizationResult consult(int pointOfSale, int voucherType, long voucherNumber) {
        requireSandbox();
        if (pointOfSale < 1 || voucherType < 1 || voucherNumber < 1) {
            throw badRequest("Punto de venta, tipo y número de comprobante son obligatorios");
        }
        ArcaWsaaClient.Ticket ticket = wsaa.accessTicket("wsfe");
        String body = "<ar:FECompConsultar>" + auth(ticket, requireCuit())
                + "<ar:FeCompConsReq><ar:CbteTipo>" + voucherType
                + "</ar:CbteTipo><ar:CbteNro>" + voucherNumber
                + "</ar:CbteNro><ar:PtoVta>" + pointOfSale
                + "</ar:PtoVta></ar:FeCompConsReq></ar:FECompConsultar>";
        Element result = invoke("FECompConsultar", body, "FECompConsultarResult");
        Element voucher = ArcaWsaaClient.firstElementByLocalName(result, "ResultGet");
        if (voucher == null) {
            ErrorDetail error = firstError(result);
            return new AuthorizationResult("N", voucherNumber, null, null,
                    error == null ? null : error.code(), error == null ? "Comprobante no encontrado" : error.message());
        }
        requireResponseCoordinates(voucher, null, pointOfSale, voucherType);
        long from = parseLong(ArcaWsaaClient.childText(voucher, "CbteDesde"), "número consultado");
        long to = parseLong(ArcaWsaaClient.childText(voucher, "CbteHasta"), "número consultado");
        if (from != voucherNumber || to != voucherNumber) {
            throw providerFailure("ARCA devolvió un comprobante distinto al consultado");
        }
        String outcome = ArcaWsaaClient.childText(voucher, "Resultado");
        String cae = ArcaWsaaClient.childText(voucher, "CodAutorizacion");
        LocalDate due = parseDate(ArcaWsaaClient.childText(voucher, "FchVto"));
        ErrorDetail error = firstError(result);
        return new AuthorizationResult(outcome, voucherNumber, blankToNull(cae), due,
                error == null ? null : error.code(), error == null ? null : error.message());
    }

    private void requireResponseCoordinates(Element root, String containerName,
            int expectedPointOfSale, int expectedVoucherType) {
        Element coordinates = containerName == null ? root
                : ArcaWsaaClient.firstElementByLocalName(root, containerName);
        if (coordinates == null) throw providerFailure("ARCA no devolvió la cabecera fiscal de respuesta");
        long point = parseLong(ArcaWsaaClient.childText(coordinates, "PtoVta"), "punto de venta de respuesta");
        long type = parseLong(ArcaWsaaClient.childText(coordinates, "CbteTipo"), "tipo de comprobante de respuesta");
        if (point != expectedPointOfSale || type != expectedVoucherType) {
            throw providerFailure("ARCA respondió con un punto de venta o tipo de comprobante distinto");
        }
    }

    private Element invoke(String operation, String body, String resultName) {
        return invoke(operation, body, resultName, false);
    }

    private Element invoke(String operation, String body, String resultName, boolean verification) {
        try {
            String envelope = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                    + "xmlns:ar=\"" + NAMESPACE + "\"><soapenv:Header/><soapenv:Body>"
                    + body + "</soapenv:Body></soapenv:Envelope>";
            String response = http.post().uri(endpointUrl()).contentType(MediaType.parseMediaType("text/xml;charset=UTF-8"))
                    .header(HttpHeaders.ACCEPT, MediaType.TEXT_XML_VALUE)
                    .header("SOAPAction", "\"" + NAMESPACE + operation + "\"")
                    .body(envelope).retrieve().body(String.class);
            Element root = ArcaWsaaClient.parseXml(response).getDocumentElement();
            if (verification) ArcaVerificationFailure.checkFault(root, "WSFEv1");
            Element result = ArcaWsaaClient.firstElementByLocalName(root, resultName);
            if (result == null) throw new IllegalStateException("Respuesta WSFEv1 incompleta");
            return result;
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            if (verification) throw ArcaVerificationFailure.remote("WSFEv1", ex);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "No se pudo confirmar la respuesta de ARCA; consultá el comprobante antes de reintentar");
        }
    }

    private void validate(AuthorizeVoucher c) {
        validate(c, false);
    }

    private void validate(AuthorizeVoucher c, boolean allowUnassignedNumber) {
        if (c == null || c.idempotencyReference() == null || c.idempotencyReference().isBlank()
                || c.idempotencyReference().length() > 128 || c.concept() < 1 || c.concept() > 3
                || c.pointOfSale() < 1 || c.voucherType() < 1
                || (allowUnassignedNumber ? c.voucherNumber() < 0 : c.voucherNumber() < 1)
                || c.issueDate() == null || c.currency() == null || !c.currency().matches("[A-Z]{3}")
                || c.exchangeRate() == null || c.exchangeRate().signum() <= 0
                || c.voucherClass() == null || !java.util.Set.of("A", "ALEY", "B", "C", "BU", "49").contains(c.voucherClass())
                || c.receiverTaxCondition() == null || !c.receiverTaxCondition().matches("[0-9]{1,3}")
                || c.receiverDocumentType() == null || !DIGITS.matcher(c.receiverDocumentType()).matches()
                || c.receiverDocumentNumber() == null || !DIGITS.matcher(c.receiverDocumentNumber()).matches()
                || !nonNegative(c.netAmount()) || !nonNegative(c.nonTaxedAmount())
                || !nonNegative(c.exemptAmount()) || !nonNegative(c.taxAmount())
                || !nonNegative(c.otherTaxAmount()) || !nonNegative(c.totalAmount())) {
            throw badRequest("Los datos fiscales del comprobante están incompletos o son inválidos");
        }
        java.util.List<ArcaGateway.AssociatedVoucher> associated =
                c.associatedVouchers() == null ? java.util.List.of() : c.associatedVouchers();
        boolean creditOrDebitNote = java.util.Set.of(2, 3, 7, 8, 12, 13).contains(c.voucherType());
        if (creditOrDebitNote && associated.isEmpty()) {
            throw badRequest("Las notas de crédito y débito deben informar el comprobante asociado");
        }
        if (!associated.isEmpty() && !java.util.Set.of(1, 2, 3, 6, 7, 8, 12, 13, 51, 52, 53,
                63, 64, 201, 202, 203, 206, 207, 208, 211, 212, 213).contains(c.voucherType())) {
            throw badRequest("El tipo de comprobante no admite comprobantes asociados según WSFEv1");
        }
        java.util.Set<String> uniqueAssociations = new java.util.HashSet<>();
        for (ArcaGateway.AssociatedVoucher a : associated) {
            if (a == null || a.voucherType() < 1 || a.pointOfSale() < 1 || a.pointOfSale() >= 99999
                    || a.voucherNumber() < 1 || a.voucherNumber() > 99999999
                    || !uniqueAssociations.add(a.voucherType() + ":" + a.pointOfSale() + ":" + a.voucherNumber())) {
                throw badRequest("La lista de comprobantes asociados contiene datos inválidos o duplicados");
            }
        }
        java.util.List<ArcaGateway.FiscalTax> taxes =
                c.fiscalTaxes() == null ? java.util.List.of() : c.fiscalTaxes();
        BigDecimal taxTotal = BigDecimal.ZERO;
        java.util.Set<Integer> taxIds = new java.util.HashSet<>();
        for (ArcaGateway.FiscalTax tax : taxes) {
            if (tax == null || tax.id() < 1 || (tax.description() != null && tax.description().length() > 80)
                    || !nonNegative(tax.taxableBase()) || !nonNegative(tax.rate())
                    || !nonNegative(tax.amount()) || !taxIds.add(tax.id())) {
                throw badRequest("El desglose de tributos contiene datos inválidos o códigos repetidos");
            }
            taxTotal = taxTotal.add(tax.amount());
        }
        if (taxTotal.compareTo(c.otherTaxAmount()) != 0
                || (taxTotal.signum() == 0 && !taxes.isEmpty())) {
            throw badRequest("ImpTrib debe coincidir con la suma de los tributos informados");
        }
        BigDecimal expected = c.netAmount().add(c.nonTaxedAmount()).add(c.exemptAmount())
                .add(c.taxAmount()).add(c.otherTaxAmount()).setScale(2, RoundingMode.HALF_UP);
        if (expected.compareTo(c.totalAmount().setScale(2, RoundingMode.HALF_UP)) != 0) {
            throw badRequest("El total no coincide con neto, no gravado, exento e IVA");
        }
        if ("C".equals(c.voucherClass())) {
            if (c.taxAmount().signum() != 0 || (c.lines() != null && !c.lines().isEmpty())) {
                throw badRequest("Los comprobantes clase C no deben informar desglose de IVA");
            }
        } else if (c.taxAmount().signum() > 0 || c.netAmount().signum() > 0
                || (c.lines() != null && !c.lines().isEmpty())) {
            if (c.lines() == null || c.lines().isEmpty()) throw badRequest("Falta el desglose de alícuotas de IVA");
            BigDecimal bases = BigDecimal.ZERO;
            BigDecimal ivaTaxes = BigDecimal.ZERO;
            for (VoucherLine line : c.lines()) {
                if (line == null || line.ivaRateId() < 1
                        || !nonNegative(line.taxableBase()) || !nonNegative(line.taxAmount())) {
                    throw badRequest("El desglose de IVA contiene una alícuota o importe inválido");
                }
                bases = bases.add(line.taxableBase());
                ivaTaxes = ivaTaxes.add(line.taxAmount());
            }
            if (bases.compareTo(c.netAmount()) != 0 || ivaTaxes.compareTo(c.taxAmount()) != 0) {
                throw badRequest("El desglose de IVA no coincide con los totales del comprobante");
            }
        }
    }

    private String taxBreakdown(AuthorizeVoucher command) {
        if (command.fiscalTaxes() == null || command.fiscalTaxes().isEmpty()) return "";
        StringBuilder xml = new StringBuilder("<ar:Tributos>");
        for (ArcaGateway.FiscalTax tax : command.fiscalTaxes()) {
            xml.append("<ar:Tributo><ar:Id>").append(tax.id()).append("</ar:Id>");
            if (tax.description() != null && !tax.description().isBlank()) {
                xml.append("<ar:Desc>").append(xml(tax.description())).append("</ar:Desc>");
            }
            xml.append(amount("BaseImp", tax.taxableBase()))
                    .append(amount("Alic", tax.rate()))
                    .append(amount("Importe", tax.amount()))
                    .append("</ar:Tributo>");
        }
        return xml.append("</ar:Tributos>").toString();
    }

    private String associatedVouchers(AuthorizeVoucher command) {
        if (command.associatedVouchers() == null || command.associatedVouchers().isEmpty()) return "";
        StringBuilder xml = new StringBuilder("<ar:CbtesAsoc>");
        for (ArcaGateway.AssociatedVoucher associated : command.associatedVouchers()) {
            xml.append("<ar:CbteAsoc><ar:Tipo>").append(associated.voucherType())
                    .append("</ar:Tipo><ar:PtoVta>").append(associated.pointOfSale())
                    .append("</ar:PtoVta><ar:Nro>").append(associated.voucherNumber())
                    .append("</ar:Nro></ar:CbteAsoc>");
        }
        return xml.append("</ar:CbtesAsoc>").toString();
    }

    private String vatBreakdown(AuthorizeVoucher command) {
        if (command.lines() == null || command.lines().isEmpty()) return "";
        Map<Integer, Totals> byRate = new TreeMap<>();
        for (VoucherLine line : command.lines()) {
            Totals current = byRate.getOrDefault(line.ivaRateId(), new Totals(BigDecimal.ZERO, BigDecimal.ZERO));
            byRate.put(line.ivaRateId(), new Totals(
                    current.base().add(line.taxableBase()), current.tax().add(line.taxAmount())));
        }
        StringBuilder xml = new StringBuilder("<ar:Iva>");
        byRate.forEach((rate, totals) -> xml.append("<ar:AlicIva><ar:Id>").append(rate)
                .append("</ar:Id>").append(amount("BaseImp", totals.base()))
                .append(amount("Importe", totals.tax())).append("</ar:AlicIva>"));
        return xml.append("</ar:Iva>").toString();
    }

    private String auth(ArcaWsaaClient.Ticket ticket, String cuit) {
        return "<ar:Auth><ar:Token>" + xml(ticket.token()) + "</ar:Token><ar:Sign>"
                + xml(ticket.sign()) + "</ar:Sign><ar:Cuit>" + cuit + "</ar:Cuit></ar:Auth>";
    }

    private String requireCuit() {
        String cuit;
        if (jdbc != null) {
            java.util.List<String> configured = jdbc.query("""
                    SELECT cuit_emisor FROM dimension_tech.arca_instalacion_configuracion
                     WHERE id = 1
                       AND cuit_emisor IS NOT NULL
                    """, (rs, n) -> rs.getString("cuit_emisor"));
            if (configured.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "La instalación no tiene CUIT fiscal configurado para ARCA");
            }
            cuit = configured.get(0);
        } else {
            cuit = secrets.requireSecret(properties.cuitReference());
        }
        if (cuit == null || !cuit.matches("[0-9]{11}")) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "La referencia de CUIT configurada para ARCA no contiene un identificador válido");
        }
        return cuit;
    }

    private static final String PRODUCTION_URL = "https://servicios1.afip.gov.ar/wsfev1/service.asmx";

    private boolean production() {
        return jdbc != null && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.arca_instalacion_configuracion
                 WHERE id = 1 AND ambiente = 'PRODUCCION')
                """, Boolean.class));
    }

    private String endpointUrl() {
        return production() ? PRODUCTION_URL : properties.wsfeUrl();
    }

    private void requireSandbox() {
        boolean installationConfigurationAvailable = false;
        if (jdbc != null) {
            Integer configured = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.arca_instalacion_configuracion
                     WHERE id = 1
                       AND certificado_secret_ref IS NOT NULL
                       AND clave_privada_secret_ref IS NOT NULL
                    """, Integer.class);
            installationConfigurationAvailable = configured != null && configured == 1;
        }
        if (properties == null || (!production() && !"sandbox".equalsIgnoreCase(properties.environment()))
                || endpointUrl() == null || endpointUrl().isBlank()
                || (!installationConfigurationAvailable && !properties.enabled())) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "ARCA WSFEv1 no está habilitado para el entorno elegido");
        }
        java.net.URI endpoint = java.net.URI.create(endpointUrl());
        String host = endpoint.getHost();
        if (!"https".equalsIgnoreCase(endpoint.getScheme()) || host == null
                || !(production() ? java.net.URI.create(PRODUCTION_URL).getHost() : "wswhomo.afip.gov.ar").equalsIgnoreCase(host) || endpoint.getUserInfo() != null
                || (endpoint.getPort() != -1 && endpoint.getPort() != 443)
                || endpoint.getQuery() != null || endpoint.getFragment() != null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Se bloqueó la conexión: el endpoint WSFEv1 no corresponde al entorno de ARCA");
        }
    }

    private void checkErrors(Element result) {
        ErrorDetail error = firstError(result);
        if (error != null) throw providerFailure(error.message());
    }

    private ErrorDetail firstError(Element root) {
        Element error = ArcaWsaaClient.firstElementByLocalName(root, "Err");
        if (error == null) error = ArcaWsaaClient.firstElementByLocalName(root, "Obs");
        if (error == null) return null;
        return new ErrorDetail(ArcaWsaaClient.childText(error, "Code"),
                sanitize(ArcaWsaaClient.childText(error, "Msg")));
    }

    private ResponseStatusException providerFailure(String message) {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                message == null || message.isBlank() ? "ARCA rechazó la operación" : sanitize(message));
    }

    private String sanitize(String value) {
        if (value == null) return null;
        String sanitized = value.replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", " ")
                .replaceAll("[0-9]{8,11}", "[dato]");
        return sanitized.substring(0, Math.min(240, sanitized.length()));
    }

    private String amount(String name, BigDecimal value) {
        int scale = "MonCotiz".equals(name) ? 6 : 2;
        return "<ar:" + name + ">" + value.setScale(scale, RoundingMode.HALF_UP).toPlainString()
                + "</ar:" + name + ">";
    }

    private boolean nonNegative(BigDecimal value) { return value != null && value.signum() >= 0; }
    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private long parseLong(String value, String label) {
        try { return Long.parseLong(value); }
        catch (Exception ex) { throw providerFailure("ARCA devolvió un " + label + " inválido"); }
    }
    private LocalDate parseDate(String value) {
        if (value == null || value.isBlank()) return null;
        try { return LocalDate.parse(value, ARCA_DATE); }
        catch (Exception ex) { return null; }
    }
    private String blankToNull(String value) { return value == null || value.isBlank() ? null : value; }
    private String xml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
    }

    private record Totals(BigDecimal base, BigDecimal tax) {}
    private record ErrorDetail(String code, String message) {}
}
