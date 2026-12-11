package ar.com.dimensiontech.gestion.inventory;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

final class DepositoOperativo {
    private DepositoOperativo() {}

    static UUID resolver(JdbcTemplate jdbc, UUID sucursal, UUID deposito) {
        if (deposito != null) return deposito;
        var opciones = jdbc.query("""
                SELECT d.id FROM dimension_tech.depositos d
                  JOIN dimension_tech.sucursales s ON s.id = d.sucursal_id
                 WHERE d.sucursal_id = ? AND d.activo AND upper(d.tipo) <> 'CUARENTENA'
                   AND upper(s.estado) IN ('ACTIVO', 'ACTIVA')
                """, (rs, row) -> rs.getObject(1, UUID.class), sucursal);
        if (opciones.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La sucursal no tiene un depósito operativo activo");
        }
        if (opciones.size() > 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indicá el depósito operativo de la sucursal");
        }
        return opciones.getFirst();
    }
}
