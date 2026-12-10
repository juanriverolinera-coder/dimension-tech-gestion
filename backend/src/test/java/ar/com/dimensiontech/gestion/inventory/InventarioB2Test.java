package ar.com.dimensiontech.gestion.inventory;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class InventarioB2Test {
    @Test
    void unaDevolucionNoAumentaElDisponible() {
        var delta = InventarioB2.calcularMovimiento(TipoMovimientoInventario.DEVOLUCION_CLIENTE,
                2, BigDecimal.ZERO, 0);
        assertEquals(BigDecimal.valueOf(2), delta.fisico());
        assertEquals(BigDecimal.ZERO, delta.disponible());
        assertEquals(2, delta.cuarentena());
    }

    @Test
    void impideRetirarUnaCantidadSuperiorAlDisponible() {
        var error = assertThrows(ResponseStatusException.class, () -> InventarioB2.calcularMovimiento(
                TipoMovimientoInventario.ENVIO_CUARENTENA, 2, BigDecimal.ONE, 0));
        assertEquals(HttpStatus.CONFLICT, error.getStatusCode());
        assertEquals("No hay suficiente stock disponible", error.getReason());
    }
}
