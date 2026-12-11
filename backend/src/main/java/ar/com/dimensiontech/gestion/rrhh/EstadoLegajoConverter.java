package ar.com.dimensiontech.gestion.rrhh;

import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.EstadoLaboral;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Locale;

@Converter
public class EstadoLegajoConverter implements AttributeConverter<EstadoLaboral, String> {
    @Override
    public String convertToDatabaseColumn(EstadoLaboral estado) {
        return estado == null ? null : estado.name();
    }

    @Override
    public EstadoLaboral convertToEntityAttribute(String valor) {
        if (valor == null) return null;
        return switch (valor.strip().toUpperCase(Locale.ROOT)) {
            case "ACTIVO", "ACTIVA" -> EstadoLaboral.ACTIVO;
            case "LICENCIA" -> EstadoLaboral.LICENCIA;
            case "SUSPENDIDO", "SUSPENDIDA" -> EstadoLaboral.SUSPENDIDO;
            case "BAJA", "EGRESADO", "EGRESADA" -> EstadoLaboral.BAJA;
            default -> null;
        };
    }
}
