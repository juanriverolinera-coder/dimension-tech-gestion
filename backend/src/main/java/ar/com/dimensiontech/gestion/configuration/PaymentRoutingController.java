package ar.com.dimensiontech.gestion.configuration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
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
@RequestMapping("/api/v1/configuration/commerce/branches/{branchId}/payment-routing")
public class PaymentRoutingController {
    private final ConfigurationAccess access;
    private final JdbcTemplate jdbc;

    public PaymentRoutingController(ConfigurationAccess access, JdbcTemplate jdbc) {
        this.access = access;
        this.jdbc = jdbc;
    }

    @GetMapping
    public Routing list(@RequestHeader(value = "Authorization", required = false) String authorization,
                        @PathVariable UUID branchId) {
        access.administrator(authorization, branchId);
        return load(branchId);
    }

    @PutMapping("/{methodId}")
    @Transactional
    public Routing update(@RequestHeader(value = "Authorization", required = false) String authorization,
                          @PathVariable UUID branchId, @PathVariable UUID methodId,
                          @RequestBody @Valid Assignment assignment) {
        var actor = access.administrator(authorization, branchId);
        if (jdbc.query("""
                SELECT id FROM dimension_tech.sucursales WHERE id = ? FOR UPDATE
                """, (rs, row) -> rs.getObject(1), branchId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La sucursal no existe");
        }
        var routing = load(branchId);
        if (routing.methods().stream().noneMatch(method -> method.id().equals(methodId))
                || routing.accounts().stream().noneMatch(account -> account.id().equals(assignment.accountId()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Elegí un medio no efectivo y una cuenta activa en ARS para la sucursal");
        }
        jdbc.update("""
                INSERT INTO dimension_tech.medios_pago_cuentas (medio_pago_id, sucursal_id, cuenta_tesoreria_id, moneda)
                VALUES (?, ?, ?, 'ARS')
                ON CONFLICT (medio_pago_id, sucursal_id, moneda) WHERE activo DO UPDATE
                    SET cuenta_tesoreria_id = excluded.cuenta_tesoreria_id
                """, methodId, branchId, assignment.accountId());
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, 'CUENTA_MEDIO_PAGO_ACTUALIZADA', 'TESORERIA', 'medios_pago', ?, 'EXITO', now())
                """, actor.userId(), methodId);
        return load(branchId);
    }

    private Routing load(UUID branchId) {
        var methods = jdbc.query("""
                SELECT m.id, m.nombre, mp.cuenta_tesoreria_id FROM dimension_tech.medios_pago m
                  LEFT JOIN dimension_tech.medios_pago_cuentas mp ON mp.medio_pago_id = m.id
                     AND mp.sucursal_id = ? AND mp.activo AND mp.moneda = 'ARS'
                 WHERE m.activo AND NOT m.afecta_caja_fisica ORDER BY m.nombre
                """, (rs, n) -> new Method(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class)), branchId);
        var accounts = jdbc.query("""
                SELECT id, nombre, codigo FROM dimension_tech.tesoreria_cuentas
                 WHERE activa AND moneda = 'ARS' AND upper(tipo) <> 'CAJA'
                   AND (sucursal_id IS NULL OR sucursal_id = ?) ORDER BY nombre, codigo
                """, (rs, n) -> new Account(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), branchId);
        return new Routing(methods, accounts);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException exception) {
        return ResponseEntity.status(exception.getStatusCode()).body(Map.of("message", exception.getReason()));
    }

    public record Assignment(@NotNull UUID accountId) {}
    public record Method(UUID id, String name, UUID accountId) {}
    public record Account(UUID id, String name, String code) {}
    public record Routing(List<Method> methods, List<Account> accounts) {}
}
