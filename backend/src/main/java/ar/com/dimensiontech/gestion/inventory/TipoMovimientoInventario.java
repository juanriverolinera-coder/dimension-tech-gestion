package ar.com.dimensiontech.gestion.inventory;

public enum TipoMovimientoInventario {
    INGRESO("apertura", "entrada"),
    EGRESO("ajuste", "salida"),
    ENVIO_CUARENTENA("ajuste", "salida"),
    DEVOLUCION_CLIENTE("ajuste", "entrada"),
    BAJA_RMA("baja", "salida"),
    REINGRESO_APROBADO("ajuste", "entrada");

    final String tipoHistorico;
    final String sentido;

    TipoMovimientoInventario(String tipoHistorico, String sentido) {
        this.tipoHistorico = tipoHistorico;
        this.sentido = sentido;
    }
}
