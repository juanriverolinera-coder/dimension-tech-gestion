package ar.com.dimensiontech.gestion.rrhh;

import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(schema = "dimension_tech", name = "rrhh_historial_laboral")
class HistorialLaboral {
    @Id
    UUID id;
    @Column(name = "empleado_id")
    UUID empleadoId;
    @Column(name = "sucursal_id")
    UUID sucursalId;
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_evento")
    TipoEvento tipoEvento;
    String titulo;
    String detalle;
    @Column(name = "fecha_evento")
    LocalDate fechaEvento;
    @Column(name = "registrado_por")
    UUID registradoPor;
    @Column(name = "created_at")
    Instant createdAt;

    protected HistorialLaboral() {}

    Evento datos() {
        return new Evento(id, empleadoId, sucursalId, tipoEvento, titulo, detalle,
                fechaEvento, registradoPor, createdAt);
    }
}
