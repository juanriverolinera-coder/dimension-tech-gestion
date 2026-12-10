package ar.com.dimensiontech.gestion.branding;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class LogoFormat {
    private static final String SVG = "http://www.w3.org/2000/svg";
    private static final Set<String> ELEMENTS = Set.of("svg", "g", "defs", "path", "rect", "circle", "ellipse",
            "polygon", "polyline", "line", "text", "tspan", "title", "desc", "linearGradient", "radialGradient",
            "stop", "clipPath", "mask", "symbol", "use");

    private LogoFormat() {}

    static String validate(byte[] bytes) {
        if (bytes.length >= 24 && bytes[0] == (byte) 0x89 && ascii(bytes, 1, "PNG\r\n\u001a\n")
                && ascii(bytes, 12, "IHDR")) return "png";
        if (bytes.length >= 20 && ascii(bytes, 0, "RIFF") && ascii(bytes, 8, "WEBP")
                && (ascii(bytes, 12, "VP8 ") || ascii(bytes, 12, "VP8L") || ascii(bytes, 12, "VP8X"))) return "webp";
        if (safeSvg(bytes)) return "svg";
        throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "Subí un PNG, WebP o SVG estático, sin scripts ni referencias externas.");
    }

    private static boolean ascii(byte[] bytes, int offset, String value) {
        return value.equals(new String(bytes, offset, value.length(), StandardCharsets.US_ASCII));
    }

    private static boolean safeSvg(byte[] bytes) {
        boolean root = false;
        try {
            var factory = XMLInputFactory.newFactory();
            factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
            factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
            var reader = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
            int depth = 0;
            try {
                while (reader.hasNext()) {
                    int event = reader.next();
                    if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.PROCESSING_INSTRUCTION
                            || event == XMLStreamConstants.ENTITY_REFERENCE) return false;
                    if (event == XMLStreamConstants.END_ELEMENT) depth--;
                    if (event != XMLStreamConstants.START_ELEMENT) continue;
                    if (++depth > 80 || !SVG.equals(reader.getNamespaceURI()) || !ELEMENTS.contains(reader.getLocalName())) return false;
                    if (!root && !"svg".equals(reader.getLocalName())) return false;
                    root = true;
                    for (int i = 0; i < reader.getAttributeCount(); i++) {
                        String name = reader.getAttributeLocalName(i).toLowerCase(Locale.ROOT);
                        String value = reader.getAttributeValue(i).strip();
                        if (name.startsWith("on") || name.equals("base") || value.contains("\\") || value.contains("@")
                                || value.contains("/*")) return false;
                        if (name.equals("href") && !value.matches("#[A-Za-z0-9_.:-]+")) return false;
                        if (value.toLowerCase(Locale.ROOT).replaceAll("url\\(#[a-z0-9_.:-]+\\)", "").contains("url")) return false;
                    }
                }
            } finally {
                reader.close();
            }
        } catch (javax.xml.stream.XMLStreamException error) {
            return false;
        }
        return root;
    }

    static String mime(String extension) {
        return switch (extension) {
            case "png" -> "image/png";
            case "webp" -> "image/webp";
            case "svg" -> "image/svg+xml";
            default -> throw new IllegalArgumentException(extension);
        };
    }
}
