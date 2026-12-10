package ar.com.dimensiontech.gestion.rrhh;

import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(schema = "dimension_tech", name = "rrhh_licencias")
class LicenciaLaboral {
    @Id
    UUID id;
    @Column(name = "empleado_id")
    UUID empleadoId;
    @Column(name = "sucursal_id")
    UUID sucursalId;
    @Enumerated(EnumType.STRING)
    @Column(name = "tipo_licencia")
    TipoLicencia tipoLicencia;
    @Column(name = "fecha_inicio")
    LocalDate fechaInicio;
    @Column(name = "fecha_fin")
    LocalDate fechaFin;
    @Column(name = "dias_totales")
    int diasTotales;
    @Enumerated(EnumType.STRING)
    EstadoLicencia estado;
    String motivo;
    @Column(name = "aprobado_por")
    UUID aprobadoPor;
    @Column(name = "created_at")
    Instant createdAt;

    protected LicenciaLaboral() {}

    Licencia datos() {
        return new Licencia(id, empleadoId, sucursalId, tipoLicencia, fechaInicio, fechaFin,
                diasTotales, estado, motivo, aprobadoPor, createdAt);
    }
}
