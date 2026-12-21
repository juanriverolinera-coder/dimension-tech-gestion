package ar.com.dimensiontech.gestion.rrhh;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.*;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public class RrhhController {
    private static final String AUTH = HttpHeaders.AUTHORIZATION;
    private final AuthService auth;
    private final RrhhService service;

    RrhhController(AuthService auth, RrhhService service) {
        this.auth = auth;
        this.service = service;
    }

    @PostMapping("/employees")
    public ResponseEntity<AltaResultado> alta(
            @RequestHeader(value = AUTH, required = false) String authorization, @Valid @RequestBody AltaEmpleado datos) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(service.alta(actor(authorization), datos));
    }

    @PutMapping("/rrhh/equipo")
    public ResponseEntity<Empleado> cambiarEquipo(
            @RequestHeader(value = AUTH, required = false) String authorization, @Valid @RequestBody CambioEquipo cambio) {
        var empleado = service.cambiarEquipo(actor(authorization), cambio);
        return empleado == null ? ResponseEntity.noContent().build()
                : ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(empleado);
    }

    @GetMapping("/rrhh/empleados")
    public List<Empleado> empleados(@RequestHeader(value = AUTH, required = false) String authorization,
                                    @RequestParam UUID sucursalId) {
        return service.listar(actor(authorization), sucursalId);
    }

    @GetMapping("/rrhh/mi-ficha")
    public ResponseEntity<Ficha> miFicha(@RequestHeader(value = AUTH, required = false) String authorization) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.miFicha(actor(authorization)));
    }

    @GetMapping({"/rrhh/empleados/{empleadoId}", "/rrhh/empleados/{empleadoId}/ficha", "/employees/{empleadoId}"})
    public ResponseEntity<Ficha> ficha(@RequestHeader(value = AUTH, required = false) String authorization,
                       @PathVariable UUID empleadoId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.ficha(actor(authorization), empleadoId));
    }

    @PutMapping({"/rrhh/empleados/{empleadoId}", "/employees/{empleadoId}"})
    public ResponseEntity<Ficha> editarEmpleado(@RequestHeader(value = AUTH, required = false) String authorization,
            @PathVariable UUID empleadoId, @Valid @RequestBody EditarEmpleado datos) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.editarEmpleado(actor(authorization), empleadoId, datos));
    }

    @GetMapping("/employees/{empleadoId}/position")
    public PuestoEmpleado puesto(@RequestHeader(value = AUTH, required = false) String authorization,
                                 @PathVariable UUID empleadoId) {
        var acceso = service.accesoLaboral(actor(authorization), empleadoId);
        return new PuestoEmpleado(acceso.puesto(), acceso.permisos());
    }

    @GetMapping("/employees/{empleadoId}/sessions")
    public List<Sesion> sesiones(@RequestHeader(value = AUTH, required = false) String authorization,
                                 @PathVariable UUID empleadoId) {
        return service.accesoLaboral(actor(authorization), empleadoId).sesiones();
    }

    @GetMapping("/employees/{empleadoId}/terminals")
    public List<Terminal> terminales(@RequestHeader(value = AUTH, required = false) String authorization,
                                     @PathVariable UUID empleadoId) {
        return service.accesoLaboral(actor(authorization), empleadoId).terminales();
    }

    public record PuestoEmpleado(String puesto, List<String> permisos) {}

    @PutMapping("/rrhh/empleados/{empleadoId}/ficha-base")
    public FichaBase guardarFichaBase(@RequestHeader(value = AUTH, required = false) String authorization,
                                     @PathVariable UUID empleadoId, @Valid @RequestBody FichaBase datos) {
        return service.guardarFichaBase(actor(authorization), empleadoId, datos);
    }

    @PutMapping("/rrhh/empleados/{empleadoId}/legajo")
    public Legajo guardar(@RequestHeader(value = AUTH, required = false) String authorization,
                          @PathVariable UUID empleadoId, @Valid @RequestBody DatosLegajo datos) {
        return service.guardarLegajo(actor(authorization), empleadoId, datos);
    }

    @PostMapping("/rrhh/empleados/{empleadoId}/historial")
    @ResponseStatus(HttpStatus.CREATED)
    public Evento historial(@RequestHeader(value = AUTH, required = false) String authorization,
                            @PathVariable UUID empleadoId, @Valid @RequestBody NuevoEvento datos) {
        return service.registrarEvento(actor(authorization), empleadoId, datos);
    }

    @PostMapping("/rrhh/empleados/{empleadoId}/licencias")
    @ResponseStatus(HttpStatus.CREATED)
    public Licencia licencia(@RequestHeader(value = AUTH, required = false) String authorization,
                             @PathVariable UUID empleadoId, @Valid @RequestBody NuevaLicencia datos) {
        return service.crearLicencia(actor(authorization), empleadoId, datos);
    }

    @PatchMapping("/rrhh/licencias/{licenciaId}/estado")
    public Licencia resolver(@RequestHeader(value = AUTH, required = false) String authorization,
                              @PathVariable UUID licenciaId, @Valid @RequestBody ResolverLicencia datos) {
        return service.resolverLicencia(actor(authorization), licenciaId, datos.estado());
    }

    @PostMapping(value = "/rrhh/empleados/{empleadoId}/adjuntos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public Adjunto subir(@RequestHeader(value = AUTH, required = false) String authorization,
                         @PathVariable UUID empleadoId, @RequestParam TipoDocumento tipoDocumento,
                         @RequestParam(required = false) String observacion, @RequestPart MultipartFile archivo,
                         @RequestParam(required = false) Carpeta carpeta, @RequestParam(required = false) String claseDocumental,
                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaDocumento) {
        SessionUser actor = actor(authorization);
        if (observacion != null && observacion.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La observación no puede superar 255 caracteres");
        }
        return service.subir(actor, empleadoId, tipoDocumento, observacion, archivo, carpeta, claseDocumental, fechaDocumento);
    }

    @GetMapping("/rrhh/adjuntos/{adjuntoId}/descargar")
    public ResponseEntity<byte[]> descargar(@RequestHeader(value = AUTH, required = false) String authorization,
                                            @PathVariable UUID adjuntoId) {
        var descarga = service.descargar(actor(authorization), adjuntoId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(descarga.adjunto().contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(descarga.adjunto().nombreArchivo(), StandardCharsets.UTF_8).build().toString())
                .header("X-Content-Type-Options", "nosniff").body(descarga.bytes());
    }

    @DeleteMapping("/rrhh/adjuntos/{adjuntoId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void eliminar(@RequestHeader(value = AUTH, required = false) String authorization, @PathVariable UUID adjuntoId) {
        service.eliminar(actor(authorization), adjuntoId);
    }

    @ModelAttribute
    public void noCache(jakarta.servlet.http.HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, CacheControl.noStore().getHeaderValue());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).headers(error.getHeaders()).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("message", error.getReason() == null ? "No se pudo completar la operación" : error.getReason()));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Map<String, String>> formato() {
        return error(new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "El formato de la solicitud no está admitido"));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> limite() {
        return error(RrhhStorage.demasiadoGrande());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class,
            MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class,
            MissingServletRequestPartException.class})
    public ResponseEntity<Map<String, String>> validacion(Exception error) {
        String field = switch (error) {
            case MethodArgumentNotValidException invalid when invalid.getBindingResult().getFieldError() != null ->
                    invalid.getBindingResult().getFieldError().getField();
            case MethodArgumentTypeMismatchException mismatch -> mismatch.getName();
            case MissingServletRequestParameterException missing -> missing.getParameterName();
            case MissingServletRequestPartException missing -> missing.getRequestPartName();
            default -> null;
        };
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON).body(Map.of("message", field == null
                ? "Los datos enviados no tienen un formato válido"
                : "El dato «" + field + "» es obligatorio o tiene un valor inválido"));
    }

    private SessionUser actor(String authorization) {
        return auth.authenticate(authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null);
    }
}
