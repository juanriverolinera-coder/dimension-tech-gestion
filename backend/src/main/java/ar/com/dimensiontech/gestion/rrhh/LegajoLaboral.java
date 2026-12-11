package ar.com.dimensiontech.gestion.rrhh;

import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.*;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(schema = "dimension_tech", name = "rrhh_legajos")
class LegajoLaboral {
    @Id
    @Column(name = "empleado_id")
    UUID empleadoId;
    @Column(name = "numero_legajo")
    String numeroLegajo;
    @Column(name = "dni_cuil")
    String dniCuil;
    String telefono;
    String direccion;
    @Column(name = "contacto_emergencia_nombre")
    String contactoEmergenciaNombre;
    @Column(name = "contacto_emergencia_telefono")
    String contactoEmergenciaTelefono;
    @Column(name = "fecha_ingreso")
    LocalDate fechaIngreso;
    String puesto;
    String modalidad;
    @Convert(converter = EstadoLegajoConverter.class)
    @Column(name = "estado_laboral")
    EstadoLaboral estadoLaboral;
    String observaciones;
    @Column(name = "created_at")
    Instant createdAt;
    @Column(name = "updated_at")
    Instant updatedAt;

    protected LegajoLaboral() {}

    Legajo datos() {
        return new Legajo(empleadoId, numeroLegajo, dniCuil, telefono, direccion, contactoEmergenciaNombre,
                contactoEmergenciaTelefono, fechaIngreso, puesto, modalidad, estadoLaboral, observaciones,
                createdAt, updatedAt);
    }
}
