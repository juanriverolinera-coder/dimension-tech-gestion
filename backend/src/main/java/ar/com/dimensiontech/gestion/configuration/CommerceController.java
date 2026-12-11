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
        String cuit = trim(details.cuit()).replace("-", "").replace(" ", "");
        if (name.isEmpty() || name.length() > 150 || !validCuit(cuit)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresá una razón social y un CUIT válido de 11 dígitos.");
        }
        jdbc.update("UPDATE dimension_tech.company_branding SET legal_name = ?, company_cuit = ? WHERE id = 1", name, cuit);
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
        int updated = jdbc.update("""
                UPDATE dimension_tech.sucursales SET direccion_linea = nullif(?, ''), telefono = nullif(?, ''),
                       horarios_atencion = nullif(coalesce(?, horarios_atencion), ''), actualizada_en = now()
                 WHERE id = ?
                """, address, phone, hours, branchId);
        if (updated == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sucursal no encontrada.");
        audit(actor.userId(), "CONTACTO_SUCURSAL_EDITADO", "sucursales", branchId);
        return commerce();
    }

    private Commerce commerce() {
        var company = jdbc.queryForObject("SELECT legal_name, company_cuit FROM dimension_tech.company_branding WHERE id = 1",
                (rs, row) -> new Company(rs.getString(1), rs.getString(2)));
        var branches = jdbc.query("""
                SELECT id, nombre, direccion_linea, telefono, horarios_atencion FROM dimension_tech.sucursales ORDER BY nombre, id
                """, (rs, row) -> new Branch(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)));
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

    public record Company(String legalName, String cuit) {}
    public record Contact(String address, String phone, String hours) {}
    public record Branch(UUID id, String name, String address, String phone, String hours) {}
    public record Commerce(Company company, List<Branch> branches) {}
}
