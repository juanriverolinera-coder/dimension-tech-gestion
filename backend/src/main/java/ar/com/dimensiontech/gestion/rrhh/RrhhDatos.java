package ar.com.dimensiontech.gestion.rrhh;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class RrhhDatos {
    private RrhhDatos() {}

    public enum EstadoLaboral { ACTIVO, LICENCIA, SUSPENDIDO, BAJA }
    public enum TipoEvento { INGRESO, CAMBIO_PUESTO, CAMBIO_SUCURSAL, RECONOCIMIENTO, APERCIBIMIENTO, EGRESO }
    public enum TipoLicencia { VACACIONES, MEDICA, PERSONAL, ESTUDIO, OTRA }
    public enum EstadoLicencia { PENDIENTE, APROBADA, RECHAZADA }
    public enum TipoDocumento { DNI, ALTA_TEMPRANA, CONTRATO, CERTIFICADO_MEDICO, OTRO }

    public record DatosLegajo(@NotBlank @Size(max = 40) String numeroLegajo, @Size(max = 30) String dniCuil,
            @Size(max = 50) String telefono, @Size(max = 200) String direccion,
            @Size(max = 120) String contactoEmergenciaNombre, @Size(max = 50) String contactoEmergenciaTelefono,
            @NotNull LocalDate fechaIngreso, @Size(max = 80) String puesto, @Size(max = 50) String modalidad,
            @NotNull EstadoLaboral estadoLaboral, String observaciones) {}

    public record NuevoEvento(UUID sucursalId, @NotNull TipoEvento tipoEvento, @NotBlank @Size(max = 150) String titulo,
            String detalle, @NotNull LocalDate fechaEvento) {}
    public record NuevaLicencia(UUID sucursalId, @NotNull TipoLicencia tipoLicencia, @NotNull LocalDate fechaInicio,
            @NotNull LocalDate fechaFin, String motivo) {}
    public record ResolverLicencia(@NotNull EstadoLicencia estado) {}

    public record CambioEquipo(@NotNull UUID sucursalId, UUID empleadoId, UUID terminalId,
                               UUID titularAnteriorId, UUID vinculacionId) {}
    public record AsignacionEquipo(UUID terminalId, UUID vinculacionId) {}
    public record Equipo(UUID terminalId, String nombre, String tipo, String puestoFisico, boolean pendiente) {}
    public record Empleado(UUID empleadoId, UUID sucursalId, String nombres, String apellidos, String legajo,
            LocalDate fechaIngreso, String puesto, String estadoLaboral, Equipo equipo) {}
    public record Ficha(Empleado empleado, Legajo legajo, List<Evento> historial, List<Licencia> licencias,
            List<Adjunto> adjuntos, AccesoLaboral acceso, FichaBase fichaBase, UUID puestoId,
            boolean requiereAcceso, List<UUID> puestosAdicionales, ar.com.dimensiontech.gestion.auth.AuthService.CreatedUser credencial) {}
    public record AltaResultado(UUID employeeId, UUID personId, String employeeCode, String name, String status,
            ar.com.dimensiontech.gestion.auth.AuthService.CreatedUser credencial) {}
    public record EditarEmpleado(@NotBlank @Size(max = 120) String nombres, @NotBlank @Size(max = 120) String apellidos,
            @Size(max = 16) String dni, @Size(max = 32) String telefono,
            @jakarta.validation.constraints.Email @Size(max = 254) String email, @NotNull LocalDate fechaIngreso,
            UUID puestoId, Boolean requiereAcceso, @Size(max = 30) List<@NotNull UUID> puestosAdicionales, AsignacionEquipo equipo) {}
    public record AltaEmpleado(@NotBlank @Size(max = 120) String nombres, @NotBlank @Size(max = 120) String apellidos,
            @NotBlank @Size(max = 16) String dni, @NotNull UUID sucursalId, @NotNull UUID puestoId,
            @jakarta.validation.Valid @NotNull FichaBase fichaBase, Boolean requiereAcceso,
            @Size(max = 24) String numeroLegajo, @Size(max = 30) List<@NotNull UUID> puestosAdicionales, AsignacionEquipo equipo) {}
    public enum Carpeta { INGRESO, DESARROLLO, EGRESO }
    public record FichaBase(@Size(max = 180) String nombreCompleto, @Size(max = 16) String dni,
            @jakarta.validation.constraints.Pattern(regexp = "[0-9]{11}") String cuil,
            @jakarta.validation.constraints.Past LocalDate fechaNacimiento,
            @Size(max = 100) String nacionalidad, @Size(max = 80) String estadoCivil,
            @Size(max = 200) String domicilioReal, @Size(max = 50) String telefono,
            @jakarta.validation.constraints.Email @Size(max = 254) String email,
            @Size(max = 180) String contactoEmergencia, @Size(max = 1000) String grupoFamiliar,
            @Size(max = 1000) String beneficiarios, @jakarta.validation.constraints.Pattern(regexp = "[0-9]{22}") String cbu,
            @Size(max = 100) String banco, @Size(max = 100) String estudios, @Size(max = 500) String titulos,
            @Size(max = 150) String matricula, @Size(max = 1000) String pluriempleo) {}
    public record AccesoLaboral(String puesto, List<String> permisos, List<Sesion> sesiones, List<Terminal> terminales) {}
    public record Sesion(UUID id, UUID terminalId, Instant creadaEn, Instant expiraEn, Instant revocadaEn) {}
    public record Terminal(UUID id, String nombre, String plataforma, Instant revocadaEn) {}
    public record Legajo(UUID empleadoId, String numeroLegajo, String dniCuil, String telefono, String direccion,
            String contactoEmergenciaNombre, String contactoEmergenciaTelefono, LocalDate fechaIngreso,
            String puesto, String modalidad, EstadoLaboral estadoLaboral, String observaciones,
            Instant createdAt, Instant updatedAt) {}
    public record Evento(UUID id, UUID empleadoId, UUID sucursalId, TipoEvento tipoEvento, String titulo,
            String detalle, LocalDate fechaEvento, UUID registradoPor, Instant createdAt) {}
    public record Licencia(UUID id, UUID empleadoId, UUID sucursalId, TipoLicencia tipoLicencia,
            LocalDate fechaInicio, LocalDate fechaFin, int diasTotales, EstadoLicencia estado, String motivo,
            UUID aprobadoPor, Instant createdAt) {}
    public record Adjunto(UUID id, UUID empleadoId, TipoDocumento tipoDocumento, String nombreArchivo,
            String contentType, long tamanoBytes, String observacion, UUID subidoPor, Instant createdAt,
            Carpeta carpeta, String claseDocumental, LocalDate fechaDocumento) {}
}
