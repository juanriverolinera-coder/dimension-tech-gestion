package ar.com.dimensiontech.gestion.inventory;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/inventario")
public class InventarioB2Controller {
    private final InventoryService inventory;
    private final InventarioB2Consultas consultas;
    private final InventarioQrService qr;
    private final AuthService auth;
    private final InventarioSalonService salon;
    private final ProductoFotos fotos;

    public InventarioB2Controller(InventoryService inventory, InventarioB2Consultas consultas,
                                  InventarioQrService qr, AuthService auth, InventarioSalonService salon, ProductoFotos fotos) {
        this.inventory = inventory;
        this.consultas = consultas;
        this.qr = qr;
        this.auth = auth;
        this.salon = salon;
        this.fotos = fotos;
    }

    public record CambioEstado(@NotNull UUID sucursalId, @NotNull Boolean discontinuar) {}

    @PostMapping("/{itemId}/estado")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cambiarEstado(@RequestHeader(value = "Authorization", required = false) String authorization,
                              @PathVariable UUID itemId, @Valid @RequestBody CambioEstado request) {
        consultas.cambiarEstado(actor(authorization), request.sucursalId(), itemId, request.discontinuar());
    }

    @PostMapping("/{itemId}/transferencias-internas")
    @ResponseStatus(HttpStatus.CREATED)
    public InventarioSalonService.Transferencia transferir(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID itemId, @Valid @RequestBody InventarioSalonService.Solicitud solicitud) {
        return salon.transferir(actor(authorization), itemId, solicitud);
    }

    @PostMapping("/repuestos")
    @ResponseStatus(HttpStatus.CREATED)
    public InventarioB2.Saldo altaRepuesto(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @Valid @RequestBody AltaRequest request) {
        var actor = actor(authorization);
        if (request.categoriaComercial() != null
                || request.rubroId() != null || request.marca() != null || request.modelo() != null || request.color() != null) {
            throw incorrecto("El rubro, la marca, el modelo y el color comerciales corresponden a productos");
        }
        return inventory.altaRepuesto(actor, new InventarioB2.AltaRepuesto(request.datos(),
                request.marcaDispositivo(), request.modeloCompatible(), request.calidadRepuesto(), request.ubicacionGaveta(), request.codigoBarrasFabricante()));
    }

    @PostMapping(path = "/productos", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public InventarioB2.Saldo altaProducto(@RequestHeader(value = "Authorization", required = false) String authorization,
                                          @Valid @RequestBody AltaRequest request) {
        var actor = actor(authorization);
        if (request.marcaDispositivo() != null || request.modeloCompatible() != null
                || request.calidadRepuesto() != null || request.ubicacionGaveta() != null) {
            throw incorrecto("Marca del dispositivo, modelo, calidad y gaveta corresponden a repuestos");
        }
        return inventory.altaProducto(actor,
                new InventarioB2.AltaProducto(request.datos(), request.categoriaComercial(), request.codigoBarrasFabricante(),
                        request.rubroId(), request.marca(), request.modelo(), request.color()));
    }

    @PostMapping(path = "/productos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @org.springframework.transaction.annotation.Transactional
    public InventarioB2.Saldo altaProductoConFoto(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestPart @Valid AltaRequest datos,
            @RequestPart org.springframework.web.multipart.MultipartFile foto) {
        var saldo = altaProducto(authorization, datos);
        fotos.guardar(actor(authorization), datos.sucursalId(), saldo.itemId(), foto);
        return saldo;
    }

    @PutMapping("/{itemId}/codigos")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void editarCodigos(@RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID itemId, @RequestParam UUID sucursalId, @RequestBody @Valid Codigos request) {
        inventory.editarCodigos(actor(authorization), sucursalId, itemId, request.sku(), request.codigoBarrasFabricante());
    }

    public record Codigos(@NotBlank @Size(max = 48) String sku, @Size(max = 100) String codigoBarrasFabricante) {}

    @PutMapping(path = "/{itemId}/foto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void guardarFoto(@RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID itemId, @RequestParam UUID sucursalId,
            @RequestPart org.springframework.web.multipart.MultipartFile foto) {
        fotos.guardar(actor(authorization), sucursalId, itemId, foto);
    }

    @GetMapping("/{itemId}/foto")
    public ResponseEntity<byte[]> foto(@RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID itemId, @RequestParam UUID sucursalId) {
        var imagen = fotos.obtener(actor(authorization), sucursalId, itemId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(imagen.tipo()))
                .cacheControl(CacheControl.noStore()).header("X-Content-Type-Options", "nosniff").body(imagen.bytes());
    }

    @GetMapping("/categorias")
    public List<InventarioB2Consultas.Categoria> categorias(
            @RequestHeader(value = "Authorization", required = false) String authorization, @RequestParam UUID sucursalId,
            @RequestParam(required = false) TipoItemInventario tipoItem) {
        return consultas.categorias(actor(authorization), sucursalId, tipoItem);
    }

    @PostMapping("/categorias/repuestos")
    @ResponseStatus(HttpStatus.CREATED)
    public InventarioB2Consultas.Categoria crearCategoriaRepuesto(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody NuevoRubro request) {
        return consultas.crearRubro(actor(authorization), request.sucursalId(), request.nombre(), TipoItemInventario.REPUESTO);
    }

    @PostMapping("/categorias/comerciales")
    @ResponseStatus(HttpStatus.CREATED)
    public InventarioB2Consultas.Categoria crearRubro(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @Valid @RequestBody NuevoRubro request) {
        return consultas.crearRubro(actor(authorization), request.sucursalId(), request.nombre());
    }

    public record NuevoRubro(@NotNull UUID sucursalId, @NotBlank @Size(max = 100) String nombre) {}

    @GetMapping
    public InventarioB2Consultas.Pagina<InventarioB2Consultas.Item> listar(
            @RequestHeader(value = "Authorization", required = false) String authorization, @RequestParam UUID sucursalId,
            @RequestParam(required = false) UUID depositoId, @RequestParam(required = false) TipoItemInventario tipoItem,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "false") boolean soloEnCuarentena,
            @RequestParam(defaultValue = "false") boolean discontinuados,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        var actor = actor(authorization);
        if (q != null && q.length() > 180) throw incorrecto("La búsqueda admite hasta 180 caracteres");
        return consultas.listar(actor, sucursalId, depositoId, tipoItem, q, soloEnCuarentena, page, size, discontinuados);
    }

    @PostMapping("/{itemId}/cuarentena")
    public InventarioB2.Saldo enviar(@RequestHeader(value = "Authorization", required = false) String authorization,
                                    @PathVariable UUID itemId, @Valid @RequestBody MovimientoRequest request) {
        var actor = actor(authorization);
        return request.depositoId() == null
                ? inventory.enviarACuarentena(actor, request.sucursalId(), itemId, request.cantidad(),
                        request.motivo(), request.referenciaExterna())
                : inventory.enviarACuarentena(actor, request.sucursalId(), request.depositoId(), itemId,
                        request.cantidad(), request.motivo(), request.referenciaExterna());
    }

    @PostMapping("/{itemId}/devoluciones")
    public InventarioB2.Saldo devolucion(@RequestHeader(value = "Authorization", required = false) String authorization,
                                        @PathVariable UUID itemId, @Valid @RequestBody MovimientoRequest request) {
        var actor = actor(authorization);
        return request.depositoId() == null
                ? inventory.registrarDevolucionCliente(actor, request.sucursalId(), itemId, request.cantidad(),
                        request.motivo(), request.referenciaExterna())
                : inventory.registrarDevolucionCliente(actor, request.sucursalId(), request.depositoId(), itemId,
                        request.cantidad(), request.motivo(), request.referenciaExterna());
    }

    @PostMapping("/{itemId}/cuarentena/resolver")
    public InventarioB2.Saldo resolver(@RequestHeader(value = "Authorization", required = false) String authorization,
                                      @PathVariable UUID itemId, @Valid @RequestBody ResolucionRequest request) {
        var actor = actor(authorization);
        return request.depositoId() == null
                ? inventory.resolverCuarentena(actor, request.sucursalId(), itemId,
                        request.cantidad(), request.aprobarReingreso(), request.motivo())
                : inventory.resolverCuarentena(actor, request.sucursalId(), request.depositoId(), itemId,
                        request.cantidad(), request.aprobarReingreso(), request.motivo());
    }

    @GetMapping("/cuarentena/movimientos")
    public InventarioB2Consultas.Pagina<InventarioB2Consultas.Movimiento> movimientos(
            @RequestHeader(value = "Authorization", required = false) String authorization, @RequestParam UUID sucursalId,
            @RequestParam(required = false) UUID depositoId, @RequestParam(required = false) UUID itemId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return consultas.movimientos(actor(authorization), sucursalId, depositoId, itemId, page, size);
    }

    @GetMapping("/{itemId}/etiqueta-qr")
    public InventarioQrService.Etiqueta etiqueta(@RequestHeader(value = "Authorization", required = false) String authorization,
                                                 @PathVariable UUID itemId, @RequestParam UUID sucursalId,
                                                 @RequestParam(required = false) UUID depositoId) {
        return qr.etiqueta(actor(authorization), sucursalId, depositoId, itemId);
    }

    @GetMapping(value = "/{itemId}/etiqueta-qr/png", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> png(@RequestHeader(value = "Authorization", required = false) String authorization,
                                       @PathVariable UUID itemId, @RequestParam UUID sucursalId,
                                       @RequestParam(required = false) UUID depositoId) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
                .body(qr.imagen(actor(authorization), sucursalId, depositoId, itemId));
    }

    @GetMapping("/escanear")
    public InventarioB2Consultas.Item escanear(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestParam UUID sucursalId, @RequestParam(required = false) UUID depositoId, @RequestParam String codigo) {
        return qr.escanear(actor(authorization), sucursalId, depositoId, codigo);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> statusError(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).headers(error.getHeaders()).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("message", error.getReason() == null ? "No se pudo completar la operación" : error.getReason()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentNotValidException.class,
            MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<Map<String, String>> validationError(Exception error) {
        String field = switch (error) {
            case MethodArgumentNotValidException invalid when invalid.getBindingResult().getFieldError() != null ->
                    invalid.getBindingResult().getFieldError().getField();
            case MethodArgumentTypeMismatchException mismatch -> mismatch.getName();
            case MissingServletRequestParameterException missing -> missing.getParameterName();
            default -> null;
        };
        return ResponseEntity.badRequest().contentType(MediaType.APPLICATION_JSON).body(Map.of("message", field == null
                ? "El cuerpo de la solicitud no tiene un formato válido"
                : "El dato «" + field + "» es obligatorio o tiene un valor inválido"));
    }

    private SessionUser actor(String authorization) {
        return auth.authenticate(authorization != null && authorization.startsWith("Bearer ")
                ? authorization.substring(7).trim() : null);
    }

    private ResponseStatusException incorrecto(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    public record AltaRequest(@NotNull UUID sucursalId, UUID depositoId, UUID categoriaId,
                              @Size(max = 48) String sku, @NotBlank @Size(max = 180) String nombre,
                              @NotNull @jakarta.validation.constraints.PositiveOrZero Integer stockInicial, @Size(max = 120) String referenciaExterna,
                              BigDecimal stockMinimo, BigDecimal costoUnitario, @Size(max = 3) String monedaCosto,
                              BigDecimal precioVentaArs, BigDecimal precioVentaUsd,
                              @Size(max = 100) String marcaDispositivo, @Size(max = 150) String modeloCompatible,
                              @Size(max = 80) String calidadRepuesto, @Size(max = 80) String ubicacionGaveta,
                              @Size(max = 100) String categoriaComercial, @Size(max = 100) String codigoBarrasFabricante,
                              @Size(max = 2000) String descripcion, UUID rubroId, @Size(max = 100) String marca,
                              @Size(max = 150) String modelo, @Size(max = 80) String color) {
        InventarioB2.Alta datos() {
            return new InventarioB2.Alta(sucursalId, depositoId, categoriaId, sku, nombre, stockInicial, referenciaExterna,
                    new InventarioB2.DatosComerciales(stockMinimo, costoUnitario, monedaCosto, precioVentaArs, precioVentaUsd), descripcion);
        }
    }

    public record MovimientoRequest(@NotNull UUID sucursalId, UUID depositoId, @Positive int cantidad,
                                    @NotBlank @Size(max = 2000) String motivo, @Size(max = 120) String referenciaExterna) {}

    public record ResolucionRequest(@NotNull UUID sucursalId, UUID depositoId, @Positive int cantidad,
                                    @NotNull Boolean aprobarReingreso, @NotBlank @Size(max = 2000) String motivo) {}
}
