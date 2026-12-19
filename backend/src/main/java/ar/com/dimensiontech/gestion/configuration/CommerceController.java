package ar.com.dimensiontech.gestion.configuration;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/configuration/commerce")
public class CommerceController {
    private final ConfigurationAccess access;
    private final JdbcTemplate jdbc;

    public CommerceController(ConfigurationAccess access, JdbcTemplate jdbc) {
        this.access = access;
        this.jdbc = jdbc;
    }

    @GetMapping
    public Commerce get(@RequestHeader(value = "Authorization", required = false) String authorization) {
        access.administrator(authorization);
        return commerce();
    }

    @PutMapping
    @Transactional
    public Commerce update(@RequestHeader(value = "Authorization", required = false) String authorization,
                           @RequestBody Company details) {
        var actor = access.administrator(authorization);
        String name = trim(details.legalName());
        String commercialName = details.commercialName() == null ? null : trim(details.commercialName());
        String cuit = trim(details.cuit()).replace("-", "").replace(" ", "");
        if (name.isEmpty() || name.length() > 150 || !validCuit(cuit)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresá una razón social y un CUIT válido de 11 dígitos.");
        }
        if (commercialName != null && (commercialName.isEmpty() || commercialName.length() > 120)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresá un nombre comercial de hasta 120 caracteres.");
        }
        jdbc.update("""
                UPDATE dimension_tech.company_branding
                   SET legal_name = ?, company_cuit = ?, commercial_name = coalesce(?, commercial_name)
                 WHERE id = 1
                """, name, cuit, commercialName);
        audit(actor.userId(), "COMERCIO_EDITADO", "company_branding", null);
        return commerce();
    }

    @PutMapping("/branches/{branchId}")
    @Transactional
    public Commerce updateBranch(@RequestHeader(value = "Authorization", required = false) String authorization,
                                 @PathVariable UUID branchId, @RequestBody Contact details) {
        var actor = access.administrator(authorization);
        String address = trim(details.address());
        String phone = trim(details.phone());
        String hours = details.hours() == null ? null : trim(details.hours());
        if (address.length() > 180 || phone.length() > 32 || (hours != null && hours.length() > 500)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La dirección, el teléfono o los horarios superan el largo permitido.");
        }
        String name = details.name() == null ? null : trim(details.name());
        String city = details.city() == null ? null : trim(details.city());
        String province = details.province() == null ? null : trim(details.province());
        if ((name != null && (name.isEmpty() || name.length() > 100))
                || (city != null && city.length() > 100) || (province != null && province.length() > 100)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Revisá el nombre, la localidad y la provincia de la sucursal.");
        }
        int updated = jdbc.update("""
                UPDATE dimension_tech.sucursales SET direccion_linea = nullif(?, ''), telefono = nullif(?, ''),
                       horarios_atencion = nullif(coalesce(?, horarios_atencion), ''), nombre = coalesce(?, nombre),
                       localidad = nullif(coalesce(?, localidad), ''), provincia = nullif(coalesce(?, provincia), ''),
                       actualizada_en = now()
                 WHERE id = ?
                """, address, phone, hours, name, city, province, branchId);
        if (updated == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sucursal no encontrada.");
        audit(actor.userId(), "CONTACTO_SUCURSAL_EDITADO", "sucursales", branchId);
        return commerce();
    }

    @GetMapping("/branches/{branchId}/cash")
    public CashSetup cashSetup(@RequestHeader(value = "Authorization", required = false) String authorization,
                               @PathVariable UUID branchId) {
        access.administrator(authorization);
        return cashSetup(branchId, null);
    }

    @PostMapping("/branches/{branchId}/cash/boxes")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public CashSetup addBox(@RequestHeader(value = "Authorization", required = false) String authorization,
                            @PathVariable UUID branchId, @RequestBody NamedResource request) {
        var actor = access.administrator(authorization);
        String name = cashName(request);
        requireActiveBranch(branchId);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.cajas (id, sucursal_id, codigo, nombre, moneda_base, estado, requiere_apertura, creado_en)
                VALUES (?, ?, ?, ?, 'ARS', 'ACTIVA', true, now())
                """, id, branchId, cashCode("CJ-", id), name);
        audit(actor.userId(), "CAJA_CREADA", "cajas", id);
        return cashSetup(branchId, id);
    }

    @PostMapping("/branches/{branchId}/cash/boxes/{boxId}/positions")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public CashSetup addPosition(@RequestHeader(value = "Authorization", required = false) String authorization,
            @PathVariable UUID branchId, @PathVariable UUID boxId, @RequestBody NamedResource request) {
        var actor = access.administrator(authorization);
        String name = cashName(request);
        requireActiveBranch(branchId);
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.cajas WHERE id = ? AND sucursal_id = ? AND upper(estado) = 'ACTIVA')
                """, Boolean.class, boxId, branchId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La caja no está activa en esta sucursal");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.puestos_pos (id, sucursal_id, caja_id, codigo, nombre, activo)
                VALUES (?, ?, ?, ?, ?, true)
                """, id, branchId, boxId, cashCode("POS-", id), name);
        audit(actor.userId(), "PUESTO_POS_CREADO", "puestos_pos", id);
        return cashSetup(branchId, id);
    }

    private CashSetup cashSetup(UUID branchId, UUID createdId) {
        var boxes = jdbc.query("""
                SELECT id, nombre, codigo FROM dimension_tech.cajas WHERE sucursal_id = ? AND upper(estado) = 'ACTIVA'
                 ORDER BY (codigo LIKE 'PRINCIPAL-%') DESC, nombre
                """, (rs, row) -> new ConfigBox(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), branchId);
        var positions = jdbc.query("""
                SELECT p.id, p.caja_id, p.nombre FROM dimension_tech.puestos_pos p
                  JOIN dimension_tech.cajas c ON c.id = p.caja_id AND c.sucursal_id = p.sucursal_id
                 WHERE p.sucursal_id = ? AND p.activo AND upper(c.estado) = 'ACTIVA' ORDER BY p.nombre
                """, (rs, row) -> new ConfigPos(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3)), branchId);
        return new CashSetup(boxes, positions, createdId);
    }

    private void requireActiveBranch(UUID id) {
        var rows = jdbc.query("""
                SELECT id FROM dimension_tech.sucursales WHERE id = ? AND upper(estado) IN ('ACTIVA', 'ACTIVO') FOR SHARE
                """, (rs, row) -> rs.getObject(1, UUID.class), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La sucursal no existe o está inactiva");
    }

    private static String cashName(NamedResource request) {
        String name = trim(request.name());
        if (name.isEmpty() || name.length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresá un nombre de hasta 80 caracteres");
        }
        return name;
    }

    private static String cashCode(String prefix, UUID id) {
        return prefix + id.toString().replace("-", "").substring(0, 18);
    }

    public record NamedResource(String name) {}
    public record ConfigBox(UUID id, String name, String code) {}
    public record ConfigPos(UUID id, UUID boxId, String name) {}
    public record CashSetup(List<ConfigBox> boxes, List<ConfigPos> positions, UUID createdId) {}

    private Commerce commerce() {
        var company = jdbc.queryForObject("SELECT legal_name, company_cuit, commercial_name FROM dimension_tech.company_branding WHERE id = 1",
                (rs, row) -> new Company(rs.getString(1), rs.getString(2), rs.getString(3)));
        var branches = jdbc.query("""
                SELECT id, nombre, direccion_linea, telefono, horarios_atencion, codigo, localidad, provincia, estado
                  FROM dimension_tech.sucursales ORDER BY nombre, id
                """, (rs, row) -> new Branch(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9)));
        return new Commerce(company, branches);
    }

    private void audit(UUID user, String action, String entity, UUID id) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos (actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'ADMINISTRACION', ?, ?, 'EXITO', now())
                """, user, action, entity, id);
    }

    static boolean validCuit(String cuit) {
        if (!cuit.matches("[0-9]{11}") || cuit.matches("([0-9])\\1{10}")) return false;
        int[] weights = {5, 4, 3, 2, 7, 6, 5, 4, 3, 2};
        int sum = 0;
        for (int i = 0; i < weights.length; i++) sum += weights[i] * (cuit.charAt(i) - '0');
        return (11 - sum % 11) % 11 == cuit.charAt(10) - '0';
    }

    private static String trim(String value) { return value == null ? "" : value.strip(); }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    public record Company(String legalName, String cuit, String commercialName) {}
    public record Contact(String address, String phone, String hours, String name, String city, String province) {}
    public record Branch(UUID id, String name, String address, String phone, String hours,
                         String code, String city, String province, String status) {}
    public record Commerce(Company company, List<Branch> branches) {}
}
