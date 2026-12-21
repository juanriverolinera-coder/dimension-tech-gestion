package ar.com.dimensiontech.gestion.rrhh;

import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.admin.EmployeeRegistration;
import ar.com.dimensiontech.gestion.admin.AdministrationController.CreateEmployeeRequest;
import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import ar.com.dimensiontech.gestion.auth.AuthService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RrhhService {
    private final JdbcTemplate jdbc;
    private final RrhhAcceso acceso;
    private final LegajoRepository legajos;
    private final HistorialLaboralRepository historial;
    private final LicenciaLaboralRepository licencias;
    private final AdjuntoLaboralRepository adjuntos;
    private final RrhhStorage storage;
    private final ObjectMapper json;
    private final EmployeeRegistration registro;
    private final AuthService auth;

    RrhhService(JdbcTemplate jdbc, RrhhAcceso acceso, LegajoRepository legajos, HistorialLaboralRepository historial,
            LicenciaLaboralRepository licencias, AdjuntoLaboralRepository adjuntos, RrhhStorage storage, ObjectMapper json, EmployeeRegistration registro, AuthService auth) {
        this.jdbc = jdbc;
        this.acceso = acceso;
        this.legajos = legajos;
        this.historial = historial;
        this.licencias = licencias;
        this.adjuntos = adjuntos;
        this.storage = storage;
        this.json = json;
        this.registro = registro;
        this.auth = auth;
    }

    @Transactional
    public AltaResultado alta(SessionUser actor, AltaEmpleado datos) {
        String dni = datos.dni().replaceAll("[^0-9]", "");
        var base = datos.fichaBase();
        if (base.telefono() != null && base.telefono().length() > 32) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El teléfono no puede superar 32 caracteres");
        }
        String legajo = datos.numeroLegajo() == null || datos.numeroLegajo().isBlank() ? "DNI-" + dni : datos.numeroLegajo();
        var alta = registro.create(actor, new CreateEmployeeRequest(datos.nombres(), datos.apellidos(), dni,
                legajo, base.email(), base.telefono(), null, datos.sucursalId(), datos.puestoId()), datos.requiereAcceso() == null);
        var credencial = Boolean.TRUE.equals(datos.requiereAcceso()) ? auth.createEmployeeUser(actor,
                new AuthService.CreateUserCommand(alta.personId(), alta.employeeId(), base.email(), datos.puestoId(), datos.sucursalId())) : null;
        guardarFichaBase(actor, alta.employeeId(), new FichaBase(alta.name(), dni, base.cuil(), base.fechaNacimiento(),
                base.nacionalidad(), base.estadoCivil(), base.domicilioReal(), base.telefono(), base.email(),
                base.contactoEmergencia(), base.grupoFamiliar(), base.beneficiarios(), base.cbu(),
                base.banco(), base.estudios(), base.titulos(), base.matricula(), base.pluriempleo()));
        if (datos.puestosAdicionales() != null && !datos.puestosAdicionales().isEmpty()) {
            guardarPuestosAdicionales(actor, alta.employeeId(), datos.sucursalId(), datos.puestosAdicionales());
        }
        asignarEquipo(actor, alta.employeeId(), datos.sucursalId(), datos.equipo());
        return new AltaResultado(alta.employeeId(), alta.personId(), alta.employeeCode(), alta.name(), alta.status(), credencial);
    }

    @Transactional
    public Empleado cambiarEquipo(SessionUser actor, CambioEquipo cambio) {
        auth.requireAdministrator(actor);
        UUID destino = cambio.empleadoId();
        UUID anterior = cambio.titularAnteriorId();
        if ((destino == null && (cambio.terminalId() == null || anterior == null))
                || (cambio.terminalId() != null && cambio.vinculacionId() != null)
                || (anterior != null && cambio.terminalId() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seleccioná un empleado o una terminal válida");
        }
        // Bloquear ambos legajos en orden estable antes de mover la terminal.
        jdbc.query("""
                SELECT id FROM dimension_tech.empleados WHERE id IN (?, ?) ORDER BY id FOR UPDATE
                """, rs -> null, destino, anterior);
        if (destino != null) {
            var empleado = acceso.empleado(actor, destino, true);
            if (!cambio.sucursalId().equals(empleado.sucursalId()) || !"ACTIVO".equalsIgnoreCase(empleado.estadoLaboral())
                    || Boolean.TRUE.equals(jdbc.queryForObject(
                        "SELECT fecha_egreso IS NOT NULL FROM dimension_tech.empleados WHERE id = ?", Boolean.class, destino))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Elegí un empleado activo de la misma sucursal");
            }
        }
        if (anterior != null) {
            int liberadas = jdbc.update("""
                    UPDATE dimension_tech.dispositivos_terminales SET empleado_asignado_id = NULL
                     WHERE id = ? AND empleado_asignado_id = ? AND sucursal_id = ? AND revocado_en IS NULL
                    """, cambio.terminalId(), anterior, cambio.sucursalId());
            if (liberadas != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La asignación cambió. Actualizá la lista de equipos.");
            auditar(actor, "EQUIPO_DESASIGNADO", "empleados", anterior);
        }
        if (destino == null) return null;
        asignarEquipo(actor, destino, cambio.sucursalId(),
                new AsignacionEquipo(cambio.terminalId(), cambio.vinculacionId()));
        return acceso.empleado(actor, destino, false);
    }

    // Ausencia del campo conserva la asignación. Un objeto vacío la quita explícitamente.
    private void asignarEquipo(SessionUser actor, UUID empleado, UUID sucursal, AsignacionEquipo equipo) {
        if (equipo == null) return;
        auth.requireAdministrator(actor);
        if (equipo.terminalId() != null && equipo.vinculacionId() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Elegí una terminal o un código de vinculación");
        }
        auth.liberarEquipo(actor, empleado);
        if (equipo.terminalId() != null) {
            int rows = jdbc.update("""
                    UPDATE dimension_tech.dispositivos_terminales SET empleado_asignado_id = ?
                     WHERE id = ? AND sucursal_id = ? AND revocado_en IS NULL AND empleado_asignado_id IS NULL
                    """, empleado, equipo.terminalId(), sucursal);
            if (rows != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El equipo no está disponible en la sucursal o ya tiene otro empleado asignado");
        } else if (equipo.vinculacionId() != null) {
            int rows = jdbc.update("""
                    UPDATE dimension_tech.dispositivo_vinculaciones SET empleado_asignado_id = ?
                     WHERE id = ? AND sucursal_id = ? AND creado_por = ? AND tipo_equipo IS NOT NULL
                       AND empleado_asignado_id IS NULL AND revocado_en IS NULL AND consumido_en IS NULL AND vence_en > now()
                    """, empleado, equipo.vinculacionId(), sucursal, actor.userId());
            if (rows != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El código venció o no está disponible para esta sucursal. Generá uno nuevo.");
        }
        auditar(actor, equipo.terminalId() != null ? "EQUIPO_ASIGNADO" :
                equipo.vinculacionId() != null ? "EQUIPO_PENDIENTE" : "EQUIPO_DESASIGNADO", "empleados", empleado);
    }

    @Transactional(readOnly = true)
    public List<Empleado> listar(SessionUser actor, UUID sucursalId) {
        return acceso.listar(actor, sucursalId);
    }

    @Transactional(readOnly = true)
    public Ficha miFicha(SessionUser actor) {
        UUID empleadoId = acceso.propio(actor);
        if (empleadoId == null) throw RrhhAcceso.denegado();
        return ficha(actor, empleadoId);
    }

    @Transactional(readOnly = true)
    public Ficha ficha(SessionUser actor, UUID empleadoId) {
        return ficha(actor, empleadoId, null);
    }

    private Ficha ficha(SessionUser actor, UUID empleadoId, AuthService.CreatedUser credencial) {
        var empleado = acceso.empleado(actor, empleadoId, false);
        return new Ficha(empleado, legajos.findById(empleadoId).map(LegajoLaboral::datos).orElse(null),
                historial.findByEmpleadoIdOrderByFechaEventoDescCreatedAtDescId(empleadoId).stream()
                        .map(HistorialLaboral::datos).toList(),
                licencias.findByEmpleadoIdOrderByFechaInicioDescCreatedAtDescId(empleadoId).stream()
                        .map(LicenciaLaboral::datos).toList(),
                adjuntos.findByEmpleadoIdOrderByCreatedAtDescId(empleadoId).stream()
                        .map(AdjuntoLaboral::datos).toList(), acceso.accesoPuesto(empleado), leerFichaBase(empleadoId), acceso.puestoVigente(empleadoId), !cuentasActivas(empleadoId).isEmpty(), puestosAdicionales(empleadoId, empleado.sucursalId()), credencial);
    }

    private static final String ASIGNACION_VIGENTE = """
            FROM dimension_tech.asignaciones_laborales al
             WHERE al.empleado_id = ? AND al.sucursal_id = ?
               AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
               AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
            """;

    private List<UUID> puestosAdicionales(UUID empleadoId, UUID sucursalId) {
        return jdbc.query("""
                SELECT apa.puesto_id FROM dimension_tech.asignacion_puestos_adicionales apa
                 WHERE apa.asignacion_id IN (SELECT al.id
                """ + ASIGNACION_VIGENTE + ") ORDER BY apa.puesto_id",
                (rs, row) -> rs.getObject(1, UUID.class), empleadoId, sucursalId);
    }

    private void guardarPuestosAdicionales(SessionUser actor, UUID empleadoId, UUID sucursalId, List<UUID> adicionales) {
        var asignaciones = jdbc.query("SELECT al.id, al.puesto_id " + ASIGNACION_VIGENTE + " FOR UPDATE",
                (rs, row) -> new AsignacionPrincipal(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)),
                empleadoId, sucursalId);
        if (asignaciones.size() != 1) {
            if (adicionales.isEmpty()) return;
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Asigná un puesto principal vigente en la sucursal antes de agregar otros puestos");
        }
        var principal = asignaciones.getFirst();
        var puestos = new java.util.LinkedHashSet<>(adicionales);
        if (puestos.size() != adicionales.size() || puestos.contains(principal.puestoId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Los puestos adicionales deben ser distintos del puesto principal y entre sí");
        }
        for (UUID puestoId : puestos) {
            var validos = jdbc.query("""
                    SELECT p.id FROM dimension_tech.puestos p
                      JOIN dimension_tech.areas a ON a.id = p.area_id AND a.activa
                     WHERE p.id = ? AND p.activo AND NOT EXISTS (
                       SELECT 1 FROM dimension_tech.puesto_roles pr JOIN dimension_tech.roles r ON r.id = pr.rol_id
                        WHERE pr.puesto_id = p.id AND pr.activo
                          AND upper(btrim(r.codigo)) IN ('ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                                                       'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO')
                     ) FOR SHARE OF p
                    """, (rs, row) -> rs.getObject(1, UUID.class), puestoId);
            if (validos.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Seleccioná puestos adicionales operativos y activos");
        }
        jdbc.update("DELETE FROM dimension_tech.asignacion_puestos_adicionales WHERE asignacion_id = ?", principal.id());
        for (UUID puestoId : puestos) {
            jdbc.update("""
                    INSERT INTO dimension_tech.asignacion_puestos_adicionales (asignacion_id, puesto_id, asignado_por)
                    VALUES (?, ?, ?)
                    """, principal.id(), puestoId, actor.userId());
        }
        auditar(actor, "PUESTOS_ADICIONALES_ACTUALIZADOS", "empleados", empleadoId);
    }

    private record AsignacionPrincipal(UUID id, UUID puestoId) {}

    private List<UUID> cuentasActivas(UUID empleadoId) {
        return jdbc.query("""
                SELECT id FROM dimension_tech.usuarios WHERE empleado_id = ? AND upper(estado) = 'ACTIVO'
                """, (rs, row) -> rs.getObject(1, UUID.class), empleadoId);
    }

    private FichaBase leerFichaBase(UUID empleadoId) {
        return jdbc.<FichaBase>query("""
                SELECT (jsonb_build_object(
                    'nombreCompleto', concat_ws(' ', p.nombres, p.apellidos),
                    'dni', CASE WHEN upper(p.tipo_documento) = 'DNI' THEN p.numero_documento END,
                    'cuil', p.cuil, 'fechaNacimiento', p.fecha_nacimiento,
                    'email', p.email_principal, 'telefono', COALESCE(l.telefono, p.telefono_principal),
                    'domicilioReal', COALESCE(l.direccion, p.direccion_linea),
                    'contactoEmergencia', nullif(concat_ws(' · ', l.contacto_emergencia_nombre, l.contacto_emergencia_telefono), '')
                ) || COALESCE((
                     SELECT jsonb_object_agg(key, value)
                       FROM jsonb_each(CASE WHEN jsonb_typeof(f.datos) = 'object'
                                            THEN f.datos ELSE '{}'::jsonb END)
                      WHERE jsonb_typeof(value) = 'string'
                ), '{}'::jsonb))::text, p.fecha_nacimiento
                  FROM dimension_tech.empleados e JOIN dimension_tech.personas p ON p.id = e.persona_id
                  LEFT JOIN dimension_tech.rrhh_legajos l ON l.empleado_id = e.id
                  LEFT JOIN dimension_tech.rrhh_fichas_base f ON f.empleado_id = e.id
                 WHERE e.id = ?
                """, (rs, row) -> {
            try {
                ObjectNode datos = (ObjectNode) json.readTree(rs.getString(1));
                if (datos.hasNonNull("fechaNacimiento")) {
                    try {
                        LocalDate.parse(datos.path("fechaNacimiento").asText());
                    } catch (java.time.format.DateTimeParseException error) {
                        LocalDate fechaRegistrada = rs.getObject(2, LocalDate.class);
                        if (fechaRegistrada == null) datos.remove("fechaNacimiento");
                        else datos.put("fechaNacimiento", fechaRegistrada.toString());
                    }
                }
                return json.readerFor(FichaBase.class)
                        .without(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                        .readValue(datos.toString());
            } catch (JsonProcessingException error) {
                throw new IllegalStateException("Ficha base con formato inválido", error);
            }
        }, empleadoId).stream().findFirst().orElse(null);
    }

    @Transactional
    public Ficha editarEmpleado(SessionUser actor, UUID empleadoId, EditarEmpleado datos) {
        auth.requireAdministrator(actor);
        // Serializa ediciones y cambios de puesto del mismo empleado.
        jdbc.query("SELECT id FROM dimension_tech.empleados WHERE id = ? FOR UPDATE", rs -> null, empleadoId);
        var empleado = acceso.empleado(actor, empleadoId, true);
        String dniActual = jdbc.queryForObject("""
                SELECT CASE WHEN upper(p.tipo_documento) = 'DNI' THEN p.numero_documento END
                  FROM dimension_tech.empleados e JOIN dimension_tech.personas p ON p.id = e.persona_id
                 WHERE e.id = ?
                """, String.class, empleadoId);
        String dniIngresado = datos.dni() == null ? "" : datos.dni().strip();
        String dni = dniIngresado.isEmpty() || dniIngresado.equals(dniActual)
                ? null : dniIngresado.replaceAll("[ .-]", "");
        if (dni != null) {
            if (!dni.matches("[0-9]{7,9}")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El DNI debe contener entre 7 y 9 dígitos");
            }
            jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "empleado-dni:" + dni);
            if (Boolean.TRUE.equals(jdbc.queryForObject("""
                    SELECT EXISTS (
                        SELECT 1 FROM dimension_tech.personas p
                         WHERE upper(p.tipo_documento) = 'DNI' AND p.numero_documento = ? AND p.pais_documento = 'AR'
                           AND p.id <> (SELECT persona_id FROM dimension_tech.empleados WHERE id = ?)
                    )
                    """, Boolean.class, dni, empleadoId))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una persona con ese DNI");
            }
        }
        var cuentas = cuentasActivas(empleadoId);
        if (cuentas.size() > 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El empleado tiene más de una cuenta activa");
        }
        UUID cuenta = cuentas.isEmpty() ? null : cuentas.getFirst();
        if (Boolean.FALSE.equals(datos.requiereAcceso()) && cuenta != null) {
            auth.deshabilitarAccesoLaboral(actor, cuenta);
            cuenta = null;
        }
        if (datos.puestoId() != null && !datos.puestoId().equals(acceso.puestoVigente(empleadoId))) {
            if (cuenta == null) {
                auth.changePositionWithoutAccount(actor, empleadoId, empleado.sucursalId(), datos.puestoId());
            } else {
                auth.changeEmployeePosition(actor, cuenta, datos.puestoId(), "CAMBIO DESDE LEGAJO");
            }
        }
        AuthService.CreatedUser credencial = null;
        if (Boolean.TRUE.equals(datos.requiereAcceso()) && cuenta == null) {
            UUID persona = jdbc.queryForObject("SELECT persona_id FROM dimension_tech.empleados WHERE id = ?", UUID.class, empleadoId);
            credencial = auth.createEmployeeUser(actor, new AuthService.CreateUserCommand(persona, empleadoId,
                    datos.email(), acceso.puestoVigente(empleadoId), empleado.sucursalId()), true);
        }
        String nombres = datos.nombres().strip();
        String apellidos = datos.apellidos().strip();
        String telefono = datos.telefono() == null ? null : datos.telefono().strip();
        String email = datos.email() == null ? null : datos.email().strip();
        jdbc.update("""
                UPDATE dimension_tech.personas SET nombres = ?, apellidos = ?, telefono_principal = nullif(?, ''),
                   email_principal = nullif(?, ''), actualizado_en = now(), actualizado_por = ?
                 WHERE id = (SELECT persona_id FROM dimension_tech.empleados WHERE id = ?)
                """, nombres, apellidos, telefono, email, actor.userId(), empleadoId);
        if (dni != null) {
            jdbc.update("""
                    UPDATE dimension_tech.personas SET tipo_documento = 'DNI', numero_documento = ?, pais_documento = 'AR'
                     WHERE id = (SELECT persona_id FROM dimension_tech.empleados WHERE id = ?)
                    """, dni, empleadoId);
        }
        jdbc.update("UPDATE dimension_tech.empleados SET fecha_ingreso = ? WHERE id = ?", datos.fechaIngreso(), empleadoId);
        jdbc.update("""
                UPDATE dimension_tech.rrhh_legajos SET fecha_ingreso = ?, telefono = nullif(?, ''), updated_at = now()
                 WHERE empleado_id = ?
                """, datos.fechaIngreso(), telefono, empleadoId);
        jdbc.update("""
                UPDATE dimension_tech.rrhh_fichas_base
                   SET datos = (CASE WHEN jsonb_typeof(datos) = 'object' THEN datos ELSE '{}'::jsonb END)
                       || jsonb_build_object('nombreCompleto', ?::text, 'dni', ?::text,
                       'telefono', nullif(?::text, ''), 'email', nullif(?::text, '')), actualizado_en = now()
                 WHERE empleado_id = ?
                """, nombres + " " + apellidos, dni == null ? dniActual : dni, telefono, email, empleadoId);
        if (datos.puestosAdicionales() != null) {
            guardarPuestosAdicionales(actor, empleadoId, empleado.sucursalId(), datos.puestosAdicionales());
        }
        asignarEquipo(actor, empleadoId, empleado.sucursalId(), datos.equipo());
        auditar(actor, "DATOS_EMPLEADO_EDITADOS", "empleados", empleadoId);
        return ficha(actor, empleadoId, credencial);
    }

    @Transactional
    public FichaBase guardarFichaBase(SessionUser actor, UUID empleadoId, FichaBase ficha) {
        acceso.empleado(actor, empleadoId, true);
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.rrhh_fichas_base (empleado_id, datos) VALUES (?, ?::jsonb)
                    ON CONFLICT (empleado_id) DO UPDATE SET datos = excluded.datos, actualizado_en = now()
                    """, empleadoId, json.writeValueAsString(ficha));
            auditar(actor, "FICHA_BASE_EDITADA", "rrhh_fichas_base", empleadoId);
            return ficha;
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("No se pudo guardar la ficha base", error);
        }
    }

    @Transactional(readOnly = true)
    public AccesoLaboral accesoLaboral(SessionUser actor, UUID empleadoId) {
        return acceso.accesoLaboral(acceso.empleado(actor, empleadoId, false));
    }

    @Transactional
    public Legajo guardarLegajo(SessionUser actor, UUID empleadoId, DatosLegajo datos) {
        acceso.empleado(actor, empleadoId, true);
        // El UPSERT serializa dos altas o ediciones concurrentes para el mismo empleado.
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.rrhh_legajos
                        (empleado_id, numero_legajo, dni_cuil, telefono, direccion,
                         contacto_emergencia_nombre, contacto_emergencia_telefono, fecha_ingreso, puesto,
                         modalidad, estado_laboral, observaciones)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (empleado_id) DO UPDATE SET numero_legajo = excluded.numero_legajo,
                        dni_cuil = excluded.dni_cuil, telefono = excluded.telefono, direccion = excluded.direccion,
                        contacto_emergencia_nombre = excluded.contacto_emergencia_nombre,
                        contacto_emergencia_telefono = excluded.contacto_emergencia_telefono,
                        fecha_ingreso = excluded.fecha_ingreso, puesto = excluded.puesto, modalidad = excluded.modalidad,
                        estado_laboral = excluded.estado_laboral, observaciones = excluded.observaciones, updated_at = now()
                    """, empleadoId, datos.numeroLegajo().strip(), datos.dniCuil(), datos.telefono(), datos.direccion(),
                    datos.contactoEmergenciaNombre(), datos.contactoEmergenciaTelefono(), datos.fechaIngreso(),
                    datos.puesto(), datos.modalidad(), datos.estadoLaboral().name(), datos.observaciones());
        } catch (DataIntegrityViolationException error) {
            if (error.getMostSpecificCause() instanceof java.sql.SQLException pg
                    && "23505".equals(pg.getSQLState())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un empleado con ese número de legajo");
            }
            throw error;
        }
        auditar(actor, "LEGAJO_GUARDADO", "rrhh_legajos", empleadoId);
        return legajos.findById(empleadoId).orElseThrow().datos();
    }

    @Transactional
    public Evento registrarEvento(SessionUser actor, UUID empleadoId, NuevoEvento datos) {
        var empleado = acceso.empleado(actor, empleadoId, true);
        var evento = new HistorialLaboral();
        evento.id = UUID.randomUUID();
        evento.empleadoId = empleadoId;
        evento.sucursalId = sucursal(empleado, datos.sucursalId());
        evento.tipoEvento = datos.tipoEvento();
        evento.titulo = datos.titulo().strip();
        evento.detalle = datos.detalle();
        evento.fechaEvento = datos.fechaEvento();
        evento.registradoPor = actor.userId();
        evento.createdAt = Instant.now();
        historial.save(evento);
        auditar(actor, "EVENTO_LABORAL_REGISTRADO", "rrhh_historial_laboral", evento.id);
        return evento.datos();
    }

    @Transactional
    public Licencia crearLicencia(SessionUser actor, UUID empleadoId, NuevaLicencia datos) {
        var empleado = acceso.empleado(actor, empleadoId, true);
        long dias = ChronoUnit.DAYS.between(datos.fechaInicio(), datos.fechaFin()) + 1;
        if (dias <= 0 || dias > Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El período de la licencia no es válido. "
                    + "La fecha de fin debe ser igual o posterior a la fecha de inicio");
        }
        var licencia = new LicenciaLaboral();
        licencia.id = UUID.randomUUID();
        licencia.empleadoId = empleadoId;
        licencia.sucursalId = sucursal(empleado, datos.sucursalId());
        licencia.tipoLicencia = datos.tipoLicencia();
        licencia.fechaInicio = datos.fechaInicio();
        licencia.fechaFin = datos.fechaFin();
        licencia.diasTotales = (int) dias;
        licencia.motivo = datos.motivo();
        licencia.estado = EstadoLicencia.PENDIENTE;
        licencia.createdAt = Instant.now();
        licencias.save(licencia);
        auditar(actor, "LICENCIA_REGISTRADA", "rrhh_licencias", licencia.id);
        return licencia.datos();
    }

    @Transactional
    public Licencia resolverLicencia(SessionUser actor, UUID id, EstadoLicencia estado) {
        var licencia = licencias.findLockedById(id).orElseThrow(RrhhAcceso::denegado);
        acceso.empleado(actor, licencia.empleadoId, true);
        if (estado == EstadoLicencia.PENDIENTE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La licencia debe aprobarse o rechazarse");
        }
        if (licencia.estado != EstadoLicencia.PENDIENTE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La licencia ya fue resuelta");
        }
        licencia.estado = estado;
        licencia.aprobadoPor = actor.userId();
        auditar(actor, estado == EstadoLicencia.APROBADA ? "LICENCIA_APROBADA" : "LICENCIA_RECHAZADA",
                "rrhh_licencias", id);
        return licencia.datos();
    }

    @Transactional
    public Adjunto subir(SessionUser actor, UUID empleadoId, TipoDocumento tipo, String observacion, MultipartFile archivo,
                        Carpeta carpeta, String clase, LocalDate fechaDocumento) {
        acceso.empleado(actor, empleadoId, true);
        var adjunto = new AdjuntoLaboral();
        adjunto.id = UUID.randomUUID();
        adjunto.empleadoId = empleadoId;
        adjunto.tipoDocumento = tipo;
        if (carpeta != null || clase != null || fechaDocumento != null) {
            if (carpeta == null || clase == null || clase.isBlank() || clase.strip().length() > 100 || fechaDocumento == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indicá la carpeta, el tipo y la fecha del documento");
            }
            adjunto.carpeta = carpeta;
            adjunto.claseDocumental = clase.strip();
            adjunto.fechaDocumento = fechaDocumento;
        }
        adjunto.observacion = observacion;
        adjunto.subidoPor = actor.userId();
        adjunto.createdAt = Instant.now();
        storage.guardar(adjunto, archivo);
        adjuntos.save(adjunto);
        auditar(actor, "ADJUNTO_SUBIDO", "rrhh_adjuntos", adjunto.id);
        return adjunto.datos();
    }

    @Transactional
    public Descarga descargar(SessionUser actor, UUID id) {
        var adjunto = adjuntos.findForDownloadById(id).orElseThrow(RrhhAcceso::denegado);
        acceso.empleado(actor, adjunto.empleadoId, false);
        return new Descarga(adjunto.datos(), storage.leer(adjunto));
    }

    @Transactional
    public void eliminar(SessionUser actor, UUID id) {
        var adjunto = adjuntos.findLockedById(id).orElseThrow(RrhhAcceso::denegado);
        acceso.empleado(actor, adjunto.empleadoId, true);
        adjuntos.delete(adjunto);
        storage.eliminarAlConfirmar(adjunto);
        auditar(actor, "ADJUNTO_ELIMINADO", "rrhh_adjuntos", id);
    }

    private UUID sucursal(Empleado empleado, UUID solicitada) {
        if (solicitada != null && !solicitada.equals(empleado.sucursalId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "El empleado no pertenece a la sucursal indicada");
        }
        return empleado.sucursalId();
    }

    private void auditar(SessionUser actor, String accion, String entidad, UUID id) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'RRHH', ?, ?, 'EXITO', now())
                """, actor.userId(), accion, entidad, id);
    }

    public record Descarga(Adjunto adjunto, byte[] bytes) {}
}
