package ar.com.dimensiontech.gestion.integrations.mercadopago;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class PointPosServiceTest {

    @Test
    void acceptsExpectedAmountWhenItMatchesServerPricedTotal() {
        assertDoesNotThrow(() -> PointPosService.validateExpectedAmount(
                new BigDecimal("12500.00"), new BigDecimal("12500.000")));
    }

    @Test
    void rejectsExpectedAmountWhenCatalogPriceIsStale() {
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> PointPosService.validateExpectedAmount(
                        new BigDecimal("12500.00"), new BigDecimal("12990.00")));

        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
    }

    @Test
    void rejectsMissingNonPositiveOrOverPrecisionExpectedAmount() {
        assertThrows(ResponseStatusException.class,
                () -> PointPosService.validateExpectedAmount(null, new BigDecimal("100.00")));
        assertThrows(ResponseStatusException.class,
                () -> PointPosService.validateExpectedAmount(BigDecimal.ZERO, new BigDecimal("100.00")));
        assertThrows(ResponseStatusException.class,
                () -> PointPosService.validateExpectedAmount(new BigDecimal("100.001"), new BigDecimal("100.00")));
    }
}
