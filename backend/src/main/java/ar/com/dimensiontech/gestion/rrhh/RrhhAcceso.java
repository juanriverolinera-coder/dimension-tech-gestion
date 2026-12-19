package ar.com.dimensiontech.gestion.rrhh;

import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.Empleado;
import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.AccesoLaboral;
import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.Sesion;
import ar.com.dimensiontech.gestion.rrhh.RrhhDatos.Terminal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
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
            SELECT e.id, coalesce(a.sucursal_id, cuenta.sucursal_id) AS sucursal_id, p.nombres, p.apellidos, e.legajo, e.fecha_ingreso,
                   puesto.nombre AS puesto, e.estado_laboral,
                   d.id AS terminal_id, coalesce(d.nombre, v.nombre_equipo) AS terminal_nombre,
                   coalesce(d.tipo_equipo, v.tipo_equipo, CASE WHEN d.plataforma = 'ANDROID' THEN 'CELULAR' ELSE 'PC / Notebook' END) AS tipo_equipo,
                   coalesce(d.puesto_codigo, v.puesto_codigo) AS puesto_fisico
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
              LEFT JOIN LATERAL (
                  SELECT (array_agg(DISTINCT us.sucursal_id))[1] AS sucursal_id
                    FROM dimension_tech.usuarios u
                    JOIN dimension_tech.usuario_sucursal_asignaciones us ON us.usuario_id = u.id
                   WHERE u.empleado_id = e.id AND us.revocado_en IS NULL
                  HAVING count(DISTINCT us.sucursal_id) = 1
              ) cuenta ON a.sucursal_id IS NULL
              LEFT JOIN dimension_tech.puestos puesto ON puesto.id = a.puesto_id
              LEFT JOIN dimension_tech.dispositivos_terminales d ON d.empleado_asignado_id = e.id
                   AND d.revocado_en IS NULL AND d.sucursal_id = coalesce(a.sucursal_id, cuenta.sucursal_id)
              LEFT JOIN dimension_tech.dispositivo_vinculaciones v ON v.empleado_asignado_id = e.id
                   AND v.consumido_en IS NULL AND v.revocado_en IS NULL AND v.vence_en > now()
                   AND v.sucursal_id = coalesce(a.sucursal_id, cuenta.sucursal_id)
            """;

    private final JdbcTemplate jdbc;

    RrhhAcceso(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Empleado> listar(SessionUser actor, UUID sucursalId) {
        exigirGestion(actor, sucursalId);
        return empleados("WHERE coalesce(a.sucursal_id, cuenta.sucursal_id) = ? ORDER BY p.apellidos, p.nombres, e.id", sucursalId);
    }

    UUID propio(SessionUser actor) {
        exigirCredencial(actor);
        return jdbc.query("""
                SELECT empleado_id FROM dimension_tech.usuarios WHERE id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), actor.userId())
                .stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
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

    UUID puestoVigente(UUID empleadoId) {
        return jdbc.query("""
                SELECT puesto_id FROM dimension_tech.asignaciones_laborales
                 WHERE empleado_id = ? AND vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
                   AND (vigente_hasta IS NULL OR vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
                 ORDER BY vigente_desde DESC, id LIMIT 1
                """, (rs, row) -> rs.getObject(1, UUID.class), empleadoId).stream().findFirst().orElse(null);
    }

    AccesoLaboral accesoPuesto(Empleado empleado) {
        if (empleado.sucursalId() == null) {
            return new AccesoLaboral(empleado.puesto(), List.of(), List.of(), List.of());
        }
        UUID id = empleado.empleadoId();
        UUID sucursal = empleado.sucursalId();
        List<String> permisos = jdbc.query("""
                SELECT DISTINCT permiso.codigo
                  FROM dimension_tech.asignaciones_laborales al
                  JOIN LATERAL (
                      SELECT al.puesto_id
                      UNION
                      SELECT apa.puesto_id FROM dimension_tech.asignacion_puestos_adicionales apa
                       WHERE apa.asignacion_id = al.id
                  ) asignado ON true
                  JOIN dimension_tech.puestos puesto ON puesto.id = asignado.puesto_id AND puesto.activo
                  JOIN dimension_tech.areas area ON area.id = puesto.area_id AND area.activa
                  JOIN dimension_tech.puesto_roles pr ON pr.puesto_id = puesto.id AND pr.activo
                  JOIN dimension_tech.roles rol ON rol.id = pr.rol_id AND rol.activo
                  JOIN dimension_tech.rol_permisos rp ON rp.rol_id = rol.id
                  JOIN dimension_tech.permisos permiso ON permiso.id = rp.permiso_id
                 WHERE al.empleado_id = ? AND al.sucursal_id = ?
                   AND al.vigente_desde <= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date
                   AND (al.vigente_hasta IS NULL OR al.vigente_hasta >= (now() AT TIME ZONE 'America/Argentina/Buenos_Aires')::date)
                   AND (rp.alcance <> 'PUESTO_SUPERVISION' OR (
                       permiso.codigo LIKE 'configuracion.%' AND lower(btrim(puesto.nombre))
                           IN ('administración y supervisión', 'administracion y supervision')))
                 ORDER BY permiso.codigo
                """, (rs, row) -> rs.getString(1), id, sucursal);
        return new AccesoLaboral(empleado.puesto(), permisos, List.of(), List.of());
    }

    AccesoLaboral accesoLaboral(Empleado empleado) {
        var puesto = accesoPuesto(empleado);
        if (empleado.sucursalId() == null) return puesto;
        UUID id = empleado.empleadoId();
        UUID sucursal = empleado.sucursalId();
        List<Sesion> sesiones = jdbc.query("""
                SELECT s.id, s.dispositivo_id, s.creada_en, s.expira_en, s.revocada_en
                  FROM dimension_tech.usuarios u
                  JOIN dimension_tech.sesiones s ON s.usuario_id = u.id
                  JOIN dimension_tech.dispositivos_terminales t ON t.id = s.dispositivo_id
                 WHERE u.empleado_id = ? AND t.sucursal_id = ?
                 ORDER BY s.creada_en DESC, s.id
                 LIMIT 20
                """, (rs, row) -> new Sesion(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                instant(rs, 3), instant(rs, 4), instant(rs, 5)), id, sucursal);
        List<Terminal> terminales = jdbc.query("""
                SELECT DISTINCT t.id, t.nombre, t.plataforma, t.revocado_en
                  FROM dimension_tech.usuarios u
                  JOIN dimension_tech.dispositivos_acceso d ON d.usuario_id = u.id
                  JOIN dimension_tech.dispositivos_terminales t ON t.id = d.terminal_id
                 WHERE u.empleado_id = ? AND t.sucursal_id = ?
                 ORDER BY t.nombre, t.id
                """, (rs, row) -> new Terminal(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                instant(rs, 4)), id, sucursal);
        return new AccesoLaboral(puesto.puesto(), puesto.permisos(), sesiones, terminales);
    }

    private static Instant instant(ResultSet rs, int column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    void exigirGestion(SessionUser actor, UUID sucursalId) {
        exigirCredencial(actor);
        boolean autorizado = Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM dimension_tech.usuario_roles ur
                    JOIN dimension_tech.roles r ON r.id = ur.rol_id AND r.activo
                    WHERE ur.usuario_id = ? AND ur.revocado_en IS NULL
                      AND (
                        (upper(btrim(r.codigo)) IN ('ADMIN', 'ADMIN_PRINCIPAL', 'ADMIN_SECUNDARIO',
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
                rs.getString("estado_laboral"), rs.getString("puesto_fisico") == null ? null :
                new RrhhDatos.Equipo(rs.getObject("terminal_id", UUID.class), rs.getString("terminal_nombre"),
                        rs.getString("tipo_equipo"), rs.getString("puesto_fisico"), rs.getObject("terminal_id") == null)), id);
    }
}
