package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class PointTerminalDiscoveryServiceTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void mapsDifferentSmartModelsWithoutModelSpecificRules() throws Exception {
        var json = mapper.readTree("""
                {
                  "data": {"terminals": [
                    {"id":"NEWLAND_N950__SERIAL-A","pos_id":"101","store_id":"201","external_pos_id":"CAJA-A","operating_mode":"PDV"},
                    {"id":"PAX_A910__SERIAL-B","pos_id":"102","store_id":"202","external_pos_id":"CAJA-B","operating_mode":"SELF_SERVICE"},
                    {"id":"FUTURE_MODEL__SERIAL-C","operating_mode":"UNDEFINED"}
                  ]},
                  "paging":{"total":3,"offset":0,"limit":50}
                }
                """);
        var page = PointTerminalDiscoveryService.map(json, 0, 50);
        assertEquals(3, page.total());
        assertEquals("NEWLAND_N950", page.terminals().get(0).model());
        assertEquals("PAX_A910", page.terminals().get(1).model());
        assertEquals("FUTURE_MODEL", page.terminals().get(2).model());
        assertEquals("SELF_SERVICE", page.terminals().get(1).operatingMode());
        assertEquals("SERIAL-A", page.terminals().get(0).id().split("__", 2)[1]);
    }

    @Test
    void rejectsMalformedProviderTerminalList() throws Exception {
        var json = mapper.readTree("{\"data\":{\"terminals\":\"not-an-array\"}}");
        assertThrows(IllegalStateException.class, () -> PointTerminalDiscoveryService.map(json, 0, 50));
    }
}
