package ar.com.dimensiontech.gestion.equipment;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EquipmentService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public EquipmentService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional(readOnly = true)
    public Catalog catalog(SessionUser actor) {
        auth.requirePermission(actor, "equipos.ver", null);
        List<EquipmentType> types = jdbc.query("""
                SELECT id, codigo, nombre, requiere_imei
                  FROM dimension_tech.tipos_equipo
                 WHERE upper(estado) IN ('ACTIVO', 'ACTIVA') ORDER BY nombre
                """, (rs, row) -> new EquipmentType(rs.getObject("id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre"), rs.getBoolean("requiere_imei")));
        List<Brand> brands = jdbc.query("""
                SELECT id, nombre FROM dimension_tech.marcas
                 WHERE upper(estado) IN ('ACTIVO', 'ACTIVA') ORDER BY nombre
                """, (rs, row) -> new Brand(rs.getObject("id", UUID.class), rs.getString("nombre")));
        List<Model> models = jdbc.query("""
                SELECT id, marca_id, nombre, codigo_fabricante, variante
                  FROM dimension_tech.modelos
                 WHERE upper(estado) IN ('ACTIVO', 'ACTIVA') ORDER BY nombre
                """, (rs, row) -> new Model(rs.getObject("id", UUID.class),
                rs.getObject("marca_id", UUID.class), rs.getString("nombre"),
                rs.getString("codigo_fabricante"), rs.getString("variante")));
        return new Catalog(types, brands, models);
    }

    @Transactional(readOnly = true)
    public List<Equipment> list(SessionUser actor, String search, int limit) {
        auth.requirePermission(actor, "equipos.ver", null);
        int safeLimit = Math.max(1, Math.min(limit, 100));
        String term = search == null ? "" : search.trim();
        return jdbc.query("""
                SELECT e.id, e.tipo_equipo_id, t.nombre AS tipo_nombre,
                       e.marca_id, b.nombre AS marca_nombre, e.modelo_id, m.nombre AS modelo_nombre,
                       e.fabricante_modelo_texto, e.color, e.capacidad, e.numero_serie,
                       e.observaciones_tecnicas
                  FROM dimension_tech.equipos e
                  JOIN dimension_tech.tipos_equipo t ON t.id = e.tipo_equipo_id
                  JOIN dimension_tech.marcas b ON b.id = e.marca_id
                  LEFT JOIN dimension_tech.modelos m ON m.id = e.modelo_id
                 WHERE (? = '' OR b.nombre ILIKE '%' || ? || '%'
                        OR COALESCE(m.nombre, e.fabricante_modelo_texto, '') ILIKE '%' || ? || '%'
                        OR COALESCE(e.numero_serie, '') ILIKE '%' || ? || '%')
                 ORDER BY b.nombre, COALESCE(m.nombre, e.fabricante_modelo_texto, '')
                 LIMIT ?
                """, (rs, row) -> new Equipment(rs.getObject("id", UUID.class),
                rs.getObject("tipo_equipo_id", UUID.class), rs.getString("tipo_nombre"),
                rs.getObject("marca_id", UUID.class), rs.getString("marca_nombre"),
                rs.getObject("modelo_id", UUID.class), rs.getString("modelo_nombre"),
                rs.getString("fabricante_modelo_texto"), rs.getString("color"),
                rs.getString("capacidad"), rs.getString("numero_serie"),
                rs.getString("observaciones_tecnicas")), term, term, term, term, safeLimit);
    }

    @Transactional
    public Equipment create(SessionUser actor, CreateEquipment command) {
        auth.requirePermission(actor, "equipos.crear", null);
        if (command == null || command.typeId() == null || command.brandId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de equipo y marca son obligatorios");
        }
        Integer typeExists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.tipos_equipo
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                """, Integer.class, command.typeId());
        Integer brandExists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.marcas
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                """, Integer.class, command.brandId());
        if (typeExists == null || typeExists == 0 || brandExists == null || brandExists == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El tipo o la marca no existe o está inactivo");
        }
        if (command.modelId() != null) {
            Integer modelMatches = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.modelos
                     WHERE id = ? AND marca_id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                    """, Integer.class, command.modelId(), command.brandId());
            if (modelMatches == null || modelMatches == 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El modelo no corresponde a la marca seleccionada");
            }
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.equipos
                    (id, tipo_equipo_id, marca_id, modelo_id, fabricante_modelo_texto,
                     color, capacidad, numero_serie, observaciones_tecnicas, creado_en, actualizado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now())
                """, id, command.typeId(), command.brandId(), command.modelId(),
                blankToNull(command.manufacturerModel()), blankToNull(command.color()),
                blankToNull(command.capacity()), blankToNull(command.serialNumber()),
                blankToNull(command.notes()));
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'EQUIPO_CREADO', 'EQUIPOS', 'equipos', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor.userId(), id);
        return findById(id);
    }

    @Transactional
    public Equipment update(SessionUser actor, UUID id, CreateEquipment command) {
        auth.requirePermission(actor, "equipos.editar", null);
        if (command == null || command.typeId() == null || command.brandId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Tipo de equipo y marca son obligatorios");
        }
        Integer typeExists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.tipos_equipo
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                """, Integer.class, command.typeId());
        Integer brandExists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.marcas
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                """, Integer.class, command.brandId());
        if (typeExists == null || typeExists == 0 || brandExists == null || brandExists == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El tipo o la marca no existe o está inactivo");
        }
        if (command.modelId() != null) {
            Integer modelMatches = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.modelos
                     WHERE id = ? AND marca_id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                    """, Integer.class, command.modelId(), command.brandId());
            if (modelMatches == null || modelMatches == 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El modelo no corresponde a la marca seleccionada");
            }
        }
        int updated = jdbc.update("""
                UPDATE dimension_tech.equipos
                   SET tipo_equipo_id = ?, marca_id = ?, modelo_id = ?,
                       fabricante_modelo_texto = ?, color = ?, capacidad = ?,
                       numero_serie = ?, observaciones_tecnicas = ?, actualizado_en = now()
                 WHERE id = ?
                """, command.typeId(), command.brandId(), command.modelId(),
                blankToNull(command.manufacturerModel()), blankToNull(command.color()),
                blankToNull(command.capacity()), blankToNull(command.serialNumber()),
                blankToNull(command.notes()), id);
        if (updated == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Equipo no encontrado");
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'EQUIPO_ACTUALIZADO', 'EQUIPOS', 'equipos', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor.userId(), id);
        return findById(id);
    }

    @Transactional(readOnly = true)
    public Equipment get(SessionUser actor, UUID id) {
        auth.requirePermission(actor, "equipos.ver", null);
        return findById(id);
    }

    private Equipment findById(UUID id) {
        List<Equipment> rows = jdbc.query("""
                SELECT e.id, e.tipo_equipo_id, t.nombre AS tipo_nombre,
                       e.marca_id, b.nombre AS marca_nombre, e.modelo_id, m.nombre AS modelo_nombre,
                       e.fabricante_modelo_texto, e.color, e.capacidad, e.numero_serie,
                       e.observaciones_tecnicas
                  FROM dimension_tech.equipos e
                  JOIN dimension_tech.tipos_equipo t ON t.id = e.tipo_equipo_id
                  JOIN dimension_tech.marcas b ON b.id = e.marca_id
                  LEFT JOIN dimension_tech.modelos m ON m.id = e.modelo_id
                 WHERE e.id = ?
                """, (rs, row) -> new Equipment(rs.getObject("id", UUID.class),
                rs.getObject("tipo_equipo_id", UUID.class), rs.getString("tipo_nombre"),
                rs.getObject("marca_id", UUID.class), rs.getString("marca_nombre"),
                rs.getObject("modelo_id", UUID.class), rs.getString("modelo_nombre"),
                rs.getString("fabricante_modelo_texto"), rs.getString("color"),
                rs.getString("capacidad"), rs.getString("numero_serie"),
                rs.getString("observaciones_tecnicas")), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Equipo no encontrado");
        return rows.get(0);
    }

    private String blankToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }

    public record EquipmentType(UUID id, String code, String name, boolean requiresImei) {}
    public record Brand(UUID id, String name) {}
    public record Model(UUID id, UUID brandId, String name, String manufacturerCode, String variant) {}
    public record Catalog(List<EquipmentType> types, List<Brand> brands, List<Model> models) {}
    public record CreateEquipment(UUID typeId, UUID brandId, UUID modelId, String manufacturerModel,
                                  String color, String capacity, String serialNumber, String notes) {}
    public record Equipment(UUID id, UUID typeId, String typeName, UUID brandId, String brandName,
                            UUID modelId, String modelName, String manufacturerModel, String color,
                            String capacity, String serialNumber, String notes) {}
}
