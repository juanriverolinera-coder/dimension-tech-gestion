package ar.com.dimensiontech.gestion.inventory;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public final class InventarioB2 {
    private InventarioB2() {}

    public record Alta(UUID sucursalId, UUID depositoId, UUID categoriaId, String sku,
                       String nombre, int cantidadInicial, String referencia, DatosComerciales comercial, String descripcion) {
        public Alta(UUID sucursalId, UUID depositoId, UUID categoriaId, String sku, String nombre,
                    int cantidadInicial, String referencia, DatosComerciales comercial) {
            this(sucursalId, depositoId, categoriaId, sku, nombre, cantidadInicial, referencia, comercial, null);
        }
        public Alta(UUID sucursalId, UUID depositoId, UUID categoriaId, String sku,
                    String nombre, int cantidadInicial, String referencia) {
            this(sucursalId, depositoId, categoriaId, sku, nombre, cantidadInicial, referencia, null);
        }
    }
    public record DatosComerciales(BigDecimal stockMinimo, BigDecimal costoUnitario, String monedaCosto,
                                  BigDecimal precioVentaArs, BigDecimal precioVentaUsd) {}
    public record AltaRepuesto(Alta datos, String marcaDispositivo, String modeloCompatible,
                               String calidadRepuesto, String ubicacionGaveta, String codigoBarrasFabricante) {
        public AltaRepuesto(Alta datos, String marcaDispositivo, String modeloCompatible,
                            String calidadRepuesto, String ubicacionGaveta) {
            this(datos, marcaDispositivo, modeloCompatible, calidadRepuesto, ubicacionGaveta, null);
        }
    }
    public record AltaProducto(Alta datos, String categoriaComercial, String codigoBarrasFabricante,
                               UUID rubroId, String marca, String modelo, String color) {
        public AltaProducto(Alta datos, String categoriaComercial, String codigoBarrasFabricante) {
            this(datos, categoriaComercial, codigoBarrasFabricante, null, null, null, null);
        }
    }
    public record Saldo(UUID itemId, UUID sucursalId, UUID depositoId, String sku,
                       BigDecimal stockDisponible, int stockCuarentena, UUID movimientoId) {}

    static Delta calcularMovimiento(TipoMovimientoInventario tipo, int cantidad,
                                    BigDecimal disponible, int cuarentena) {
        BigDecimal units = BigDecimal.valueOf(cantidad);
        if ((tipo == TipoMovimientoInventario.ENVIO_CUARENTENA || tipo == TipoMovimientoInventario.EGRESO)
                && disponible.compareTo(units) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No hay suficiente stock disponible");
        }
        if ((tipo == TipoMovimientoInventario.REINGRESO_APROBADO || tipo == TipoMovimientoInventario.BAJA_RMA)
                && cuarentena < cantidad) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No hay suficiente stock en cuarentena");
        }
        if ((tipo == TipoMovimientoInventario.ENVIO_CUARENTENA || tipo == TipoMovimientoInventario.DEVOLUCION_CLIENTE)
                && cantidad > Integer.MAX_VALUE - cuarentena) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cantidad supera el máximo de stock en cuarentena");
        }
        return switch (tipo) {
            case INGRESO -> new Delta(units, units, 0);
            case EGRESO -> new Delta(units.negate(), units.negate(), 0);
            case ENVIO_CUARENTENA -> new Delta(BigDecimal.ZERO, units.negate(), cantidad);
            case DEVOLUCION_CLIENTE -> new Delta(units, BigDecimal.ZERO, cantidad);
            case REINGRESO_APROBADO -> new Delta(BigDecimal.ZERO, units, -cantidad);
            case BAJA_RMA -> new Delta(units.negate(), BigDecimal.ZERO, -cantidad);
        };
    }

    record Delta(BigDecimal fisico, BigDecimal disponible, int cuarentena) {}
}
