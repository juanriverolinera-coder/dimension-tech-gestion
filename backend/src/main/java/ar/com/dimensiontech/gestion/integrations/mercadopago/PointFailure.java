package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.inventory.SaleInventory;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.LinkedHashSet;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientResponseException;

/** Only provider diagnostic fields may reach the till or the sanitized response. */
final class PointFailure {
    private static final ObjectMapper JSON = new ObjectMapper();

    private PointFailure() {}

    static String describe(RuntimeException failure) {
        if (failure instanceof SaleInventory.InventoryConflict conflict) {
            return conflict.getReason() + " Consultá el estado antes de repetir el cobro.";
        }
        if (failure instanceof ResourceAccessException) {
            return "No se obtuvo respuesta de Mercado Pago. Revisá la conexión y consultá el estado antes de repetir el cobro.";
        }
        if (!(failure instanceof RestClientResponseException http)) {
            return "No se pudo validar la respuesta de Mercado Pago. Consultá el estado antes de repetir el cobro.";
        }
        var parts = new LinkedHashSet<String>();
        parts.add("Mercado Pago · HTTP " + http.getStatusCode().value());
        byte[] body = http.getResponseBodyAsByteArray();
        if (body.length > 0 && body.length <= 65536) {
            try {
                collect(JSON.readTree(body), parts, 0);
            } catch (IOException ignored) {
                // Never echo raw HTML, transport exceptions or headers.
            }
        }
        return String.join(" · ", parts).replaceFirst("(?s)^(.{480}).+$", "$1…");
    }

    static String clean(String text) {
        if (text == null || text.isBlank() || text.length() > 1000) return "";
        if (text.matches("(?i)(invalid|expired|missing)_(access_)?token")) return text;
        if (text.matches("(?is).*(authorization|bearer|token|secret|password|credential|APP_USR-|TEST-|eyJ|@|https?://|[<>]|[0-9]{13,}|[a-zA-Z0-9]{32,}).*")) return "";
        return text.replaceAll("[\\p{C}\\s]+", " ").strip();
    }

    private static void collect(JsonNode node, LinkedHashSet<String> parts, int depth) {
        if (node == null || depth > 5 || parts.size() >= 9) return;
        if (node.isArray()) {
            for (var child : node) collect(child, parts, depth + 1);
        } else if (node.isObject()) {
            for (String key : new String[]{"error", "code", "message", "description", "detail", "details", "cause", "errors"}) {
                collect(node.get(key), parts, depth + 1);
            }
        } else if (node.isTextual() || node.isNumber()) {
            String value = clean(node.asText());
            if (!value.isEmpty()) parts.add(value);
        }
    }
}
