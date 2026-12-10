package ar.com.dimensiontech.gestion.orders;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.customers.CustomerService;
import ar.com.dimensiontech.gestion.equipment.EquipmentService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

class ContinuousReceptionServiceTest {
    @Test
    void refusesAnotherBranchBeforeQueryingOrWriting() {
        var auth = mock(AuthService.class);
        var jdbc = mock(NamedParameterJdbcTemplate.class);
        var customers = mock(CustomerService.class);
        var equipment = mock(EquipmentService.class);
        var service = new ContinuousReceptionService(jdbc, auth, customers, equipment);
        var actor = new AuthService.SessionUser(UUID.randomUUID(), UUID.randomUUID(), "a3@example.invalid", false);
        when(auth.workContext(actor)).thenReturn(new AuthService.WorkContext(false, UUID.randomUUID(),
                "Caseros", null, "Recepción", "RECEPCION", "Recepción", "Recepción"));
        UUID other = UUID.randomUUID();
        var error = assertThrows(ResponseStatusException.class, () -> service.search(actor, other, "123"));
        assertEquals(403, error.getStatusCode().value());
        assertEquals("La sucursal no corresponde a tu sesión", error.getReason());
        assertEquals(403, assertThrows(ResponseStatusException.class, () -> service.register(actor,
                new ContinuousReceptionService.Registration(other, null, null, null))).getStatusCode().value());
        verifyNoInteractions(jdbc, customers, equipment);
    }
}
