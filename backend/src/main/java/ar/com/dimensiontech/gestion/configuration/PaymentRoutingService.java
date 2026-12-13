package ar.com.dimensiontech.gestion.configuration;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PaymentRoutingService {
    private final JdbcTemplate jdbc;

    public PaymentRoutingService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public Routing assign(UUID actorId, UUID branchId, UUID methodId, UUID accountId, boolean pointOnly) {
        if (jdbc.query("""
                SELECT id FROM dimension_tech.sucursales WHERE id = ? FOR NO KEY UPDATE
                """, (rs, row) -> rs.getObject(1), branchId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La sucursal no existe");
        }
        var routing = load(branchId);
        if (routing.methods().stream().noneMatch(method -> method.id().equals(methodId) && (!pointOnly || method.point()))
                || routing.accounts().stream().noneMatch(account -> account.id().equals(accountId))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Elegí un medio no efectivo y una cuenta activa en ARS para la sucursal");
        }
        jdbc.update("""
                INSERT INTO dimension_tech.medios_pago_cuentas (medio_pago_id, sucursal_id, cuenta_tesoreria_id, moneda)
                VALUES (?, ?, ?, 'ARS')
                ON CONFLICT (medio_pago_id, sucursal_id, moneda) WHERE activo DO UPDATE
                    SET cuenta_tesoreria_id = excluded.cuenta_tesoreria_id
                """, methodId, branchId, accountId);
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, 'CUENTA_MEDIO_PAGO_ACTUALIZADA', 'TESORERIA', 'medios_pago', ?, 'EXITO', now())
                """, actorId, methodId);
        return load(branchId);
    }

    public Routing load(UUID branchId) {
        var methods = jdbc.query("""
                SELECT m.id, m.nombre,
                       (upper(m.proveedor) = 'MERCADO_PAGO' AND m.requiere_confirmacion) AS point,
                       mp.cuenta_tesoreria_id
                  FROM dimension_tech.medios_pago m
                  LEFT JOIN dimension_tech.medios_pago_cuentas mp ON mp.medio_pago_id = m.id
                     AND mp.sucursal_id = ? AND mp.activo AND mp.moneda = 'ARS'
                 WHERE m.activo AND NOT m.afecta_caja_fisica ORDER BY m.nombre
                """, (rs, n) -> new Method(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(4, UUID.class), rs.getBoolean("point")), branchId);
        var accounts = jdbc.query("""
                SELECT id, nombre, codigo FROM dimension_tech.tesoreria_cuentas
                 WHERE activa AND moneda = 'ARS' AND upper(tipo) <> 'CAJA'
                   AND (sucursal_id IS NULL OR sucursal_id = ?) ORDER BY nombre, codigo
                """, (rs, n) -> new Account(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), branchId);
        return new Routing(methods, accounts);
    }

    public record Method(UUID id, String name, UUID accountId, boolean point) {}
    public record Account(UUID id, String name, String code) {}
    public record Routing(List<Method> methods, List<Account> accounts) {}
}
