package ar.com.dimensiontech.gestion.rrhh;

import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.Empleado;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class RrhhAcceso {
    private static final String EMPLEADOS = """
            SELECT e.id, a.sucursal_id, p.nombres, p.apellidos, e.legajo, e.fecha_ingreso,
                   puesto.nombre AS puesto, e.estado_laboral
              FROM dimension_tech.empleados e
              JOIN dimension_tech.personas p ON p.id = e.persona_id
              LEFT JOIN LATERAL (
                  SELECT al.sucursal_id, al.puesto_id
                    FROM dimension_tech.asignaciones_laborales al
                   WHERE al.empleado_id = e.id
                     AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
                     AND (e.fecha_egreso IS NOT NULL OR upper(e.estado_laboral) = 'BAJA'
                          OR al.vigente_hasta IS NULL
                          OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
                   ORDER BY al.vigente_desde DESC, al.id
                   LIMIT 1
              ) a ON true
              LEFT JOIN dimension_tech.puestos puesto ON puesto.id = a.puesto_id
            """;

    private final JdbcTemplate jdbc;

    RrhhAcceso(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Empleado> listar(SessionUser actor, UUID sucursalId) {
        exigirGestion(actor, sucursalId);
        return empleados("WHERE a.sucursal_id = ? ORDER BY p.apellidos, p.nombres, e.id", sucursalId);
    }

    UUID propio(SessionUser actor) {
        exigirCredencial(actor);
        return jdbc.queryForObject("""
                SELECT empleado_id FROM dimension_tech.usuarios WHERE id = ?
                """, UUID.class, actor.userId());
    }

    Empleado empleado(SessionUser actor, UUID id, boolean escritura) {
        UUID propio = propio(actor);
        if (escritura) {
            Empleado actual = empleados("WHERE e.id = ?", id).stream().findFirst().orElseThrow(RrhhAcceso::denegado);
            exigirGestion(actor, actual.sucursalId());
            jdbc.queryForObject("SELECT id FROM dimension_tech.empleados WHERE id = ? FOR SHARE", UUID.class, id);
        }
        Empleado empleado = empleados("WHERE e.id = ?", id).stream().findFirst().orElseThrow(RrhhAcceso::denegado);
        if (escritura || !id.equals(propio)) {
            exigirGestion(actor, empleado.sucursalId());
        }
        return empleado;
    }

    void exigirGestion(SessionUser actor, UUID sucursalId) {
        exigirCredencial(actor);
        boolean autorizado = Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM dimension_tech.usuario_roles ur
                    JOIN dimension_tech.roles r ON r.id = ur.rol_id AND r.activo
                    WHERE ur.usuario_id = ? AND ur.revocado_en IS NULL
                      AND (
                        (upper(r.codigo) IN ('ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
                                             'ADMINISTRADOR_PRINCIPAL', 'ADMINISTRADOR_SECUNDARIO')
                         AND (ur.sucursal_id IS NULL OR ur.sucursal_id = ?))
                        OR (upper(r.codigo) = 'GERENCIA'
                            AND (ur.sucursal_id IS NULL OR ur.sucursal_id = ?)
                            AND EXISTS (
                                SELECT 1 FROM dimension_tech.usuario_sucursal_asignaciones a
                                 WHERE a.usuario_id = ur.usuario_id AND a.revocado_en IS NULL AND a.sucursal_id = ?
                            ))
                      )
                )
                """, Boolean.class, actor.userId(), sucursalId, sucursalId, sucursalId));
        if (!autorizado) throw denegado();
    }

    private static void exigirCredencial(SessionUser actor) {
        if (actor.mustChangeCredential()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Debés cambiar la credencial provisional antes de continuar");
        }
    }

    static ResponseStatusException denegado() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "No tenés permiso para acceder o modificar este legajo");
    }

    private List<Empleado> empleados(String filtro, UUID id) {
        return jdbc.query(EMPLEADOS + filtro, (rs, n) -> new Empleado(rs.getObject("id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getString("nombres"), rs.getString("apellidos"),
                rs.getString("legajo"), rs.getObject("fecha_ingreso", LocalDate.class), rs.getString("puesto"),
                rs.getString("estado_laboral")), id);
    }
}
