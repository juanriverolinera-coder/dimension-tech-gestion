package ar.com.dimensiontech.gestion.branding;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class LogoFormatTest {
    @Test
    void acceptsStaticSvgAndRejectsNonImageDocuments() {
        assertEquals("svg", LogoFormat.validate(svg("<title>Archivo de prueba</title>")));
        assertThrows(ResponseStatusException.class, () -> LogoFormat.validate(svg("<script/>")));
        assertThrows(ResponseStatusException.class, () -> LogoFormat.validate(svg("<use href=\"https://example.invalid/icon\"/>")));
        assertThrows(ResponseStatusException.class, () -> LogoFormat.validate("Texto".getBytes(StandardCharsets.UTF_8)));
    }

    private byte[] svg(String content) {
        return ("<svg xmlns=\"http://www.w3.org/2000/svg\">" + content + "</svg>").getBytes(StandardCharsets.UTF_8);
    }
}
