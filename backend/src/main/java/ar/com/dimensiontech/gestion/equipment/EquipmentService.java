package ar.com.dimensiontech.gestion.equipment;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EquipmentService {
    // Legacy IMEIs share the serial field. Ignore separators only for 15-digit IMEIs.
    private static final String IDENTIFIER_KEY_SQL = """
            CASE WHEN regexp_replace(trim(e.numero_serie), '[[:space:]-]', '', 'g') ~ '^[0-9]{15}$'
              THEN regexp_replace(trim(e.numero_serie), '[[:space:]-]', '', 'g')
              ELSE upper(trim(e.numero_serie)) END
            """;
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

    @Transactional
    public Brand brand(SessionUser actor, String name) {
        auth.requirePermission(actor, "equipos.crear", null);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(lower(?), 100))", rs -> null, name);
        var rows = jdbc.query("""
                INSERT INTO dimension_tech.marcas(nombre, estado, creado_en)
                SELECT ?, 'ACTIVO', now()
                 WHERE NOT EXISTS (SELECT 1 FROM dimension_tech.marcas WHERE lower(nombre) = lower(?))
                ON CONFLICT DO NOTHING RETURNING id
                """, (rs, n) -> new Brand(rs.getObject(1, UUID.class), name), name, name);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "La marca ya existe");
        return rows.getFirst();
    }

    @Transactional
    public Model model(SessionUser actor, UUID brandId, String name) {
        auth.requirePermission(actor, "equipos.crear", null);
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(lower(?), 101))", rs -> null, name);
        var rows = jdbc.query("""
                INSERT INTO dimension_tech.modelos(marca_id, nombre, estado, creado_en)
                SELECT id, ?, 'ACTIVO', now() FROM dimension_tech.marcas
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                   AND NOT EXISTS (SELECT 1 FROM dimension_tech.modelos WHERE marca_id = ? AND lower(nombre) = lower(?))
                ON CONFLICT DO NOTHING RETURNING id
                """, (rs, n) -> new Model(rs.getObject(1, UUID.class), brandId, name, null, null),
                name, brandId, brandId, name);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "El modelo ya existe o la marca está inactiva");
        return rows.getFirst();
    }

    @Transactional
    public EquipmentType createType(SessionUser actor, String name, boolean requiresImei) {
        auth.requirePermission(actor, "equipos.crear", null);
        if (name == null || name.isBlank() || name.strip().length() > 80) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresá un nombre de tipo de equipo");
        }
        String normalized = name.strip();
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(lower(?), 99))", rs -> null, normalized);
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.tipos_equipo WHERE lower(btrim(nombre)) = lower(?))
                """, Boolean.class, normalized))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un tipo de equipo con ese nombre");
        }
        UUID id = UUID.randomUUID();
        String code = "TIPO-" + id.toString().replace("-", "").substring(0, 18);
        jdbc.update("""
                INSERT INTO dimension_tech.tipos_equipo (id, codigo, nombre, requiere_imei, estado)
                VALUES (?, ?, ?, ?, 'ACTIVO')
                """, id, code, normalized, requiresImei);
        return new EquipmentType(id, code, normalized, requiresImei);
    }

    @Transactional
    public Equipment createForCustomer(SessionUser actor, UUID customerId, CreateEquipment command) {
        auth.requirePermission(actor, "clientes.ver", null);
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.clientes WHERE id = ? AND upper(estado) = 'ACTIVO')
                """, Boolean.class, customerId))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "El cliente no existe o está inactivo");
        }
        Equipment created = create(actor, command);
        jdbc.update("INSERT INTO dimension_tech.clientes_equipos (cliente_id, equipo_id) VALUES (?, ?)", customerId, created.id());
        return created;
    }

    @Transactional
    public Equipment create(SessionUser actor, CreateEquipment command) {
        auth.requirePermission(actor, "equipos.crear", null);
        validateCommand(command);
        validateUniqueIdentifier(command.serialNumber(), null);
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

    @Transactional(readOnly = true)
    public List<Equipment> list(SessionUser actor, String search, int requestedLimit) {
        auth.requirePermission(actor, "equipos.ver", null);
        int limit = Math.max(1, Math.min(requestedLimit, 100));
        String term = search == null || search.isBlank() ? "" : "%" + search.trim() + "%";
        return jdbc.query("""
                SELECT e.id, e.tipo_equipo_id, t.nombre AS tipo_nombre,
                       e.marca_id, b.nombre AS marca_nombre, e.modelo_id, m.nombre AS modelo_nombre,
                       e.fabricante_modelo_texto, e.color, e.capacidad, e.numero_serie,
                       e.observaciones_tecnicas
                  FROM dimension_tech.equipos e
                  JOIN dimension_tech.tipos_equipo t ON t.id = e.tipo_equipo_id
                  JOIN dimension_tech.marcas b ON b.id = e.marca_id
                  LEFT JOIN dimension_tech.modelos m ON m.id = e.modelo_id
                 WHERE (? = '' OR concat_ws(' ', b.nombre, m.nombre,
                        e.fabricante_modelo_texto, e.numero_serie) ILIKE ? OR (%s) = ?)
                 ORDER BY e.creado_en DESC, e.id
                 LIMIT ?
                """.formatted(IDENTIFIER_KEY_SQL), (rs, row) -> mapEquipment(rs), term, term, identifierKey(search), limit);
    }

    @Transactional
    public Equipment update(SessionUser actor, UUID id, CreateEquipment command) {
        auth.requirePermission(actor, "equipos.editar", null);
        validateCommand(command);
        validateUniqueIdentifier(command.serialNumber(), id);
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

    private void validateUniqueIdentifier(String identifier, UUID equipmentId) {
        String key = identifierKey(identifier);
        if (key == null) return;
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "equipment:" + key);
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.equipos e
                                 WHERE e.id IS DISTINCT FROM ?::uuid AND (%s) = ?)
                """.formatted(IDENTIFIER_KEY_SQL), Boolean.class, equipmentId, key);
        if (Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ya existe un equipo registrado con ese IMEI o número de serie.");
        }
    }

    private String identifierKey(String value) {
        String identifier = blankToNull(value);
        if (identifier == null) return null;
        String digits = identifier.replaceAll("[\\s-]", "");
        return digits.matches("[0-9]{15}") ? digits : identifier.toUpperCase(Locale.ROOT);
    }

    private void validateCommand(CreateEquipment command) {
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
    }

    @Transactional(readOnly = true)
    public Equipment get(SessionUser actor, UUID id) {
        auth.requirePermission(actor, "equipos.ver", null);
        return findById(id);
    }

    @Transactional(readOnly = true)
    public EquipmentDetail detail(SessionUser actor, UUID id) {
        Equipment item = get(actor, id);
        List<BranchAccess> branches = jdbc.query("""
                SELECT DISTINCT sucursal_id FROM dimension_tech.ordenes WHERE equipo_id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), id).stream()
                .filter(java.util.Objects::nonNull)
                .map(branch -> new BranchAccess(branch, branchPermissions(actor, branch)))
                .filter(branch -> branch.permissions().contains("ordenes.ver"))
                .toList();
        if (branches.isEmpty()) return new EquipmentDetail(item, List.of(), List.of());

        List<UUID> visibleBranches = branches.stream().map(BranchAccess::id).toList();
        var customerBranches = branches.stream().filter(branch -> branch.permissions().contains("clientes.ver"))
                .map(BranchAccess::id).collect(java.util.stream.Collectors.toUnmodifiableSet());
        List<EquipmentOrder> orders = new NamedParameterJdbcTemplate(jdbc).query("""
                SELECT o.id, o.numero_orden, o.fecha_recepcion, eo.nombre AS estado,
                       o.sucursal_id, s.nombre AS sucursal, c.id AS cliente_id, c.codigo_cliente,
                       COALESCE(NULLIF(trim(concat_ws(' ', p.nombres, p.apellidos)), ''), g.razon_social) AS cliente_nombre
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                  JOIN dimension_tech.sucursales s ON s.id = o.sucursal_id
                  JOIN dimension_tech.clientes c ON c.id = o.cliente_id
                  LEFT JOIN dimension_tech.personas p ON p.id = c.persona_id
                  LEFT JOIN dimension_tech.organizaciones g ON g.id = c.organizacion_id
                 WHERE o.equipo_id = :equipmentId AND o.sucursal_id IN (:branches)
                 ORDER BY o.fecha_recepcion DESC, o.id
                """, Map.of("equipmentId", id, "branches", visibleBranches), (rs, row) -> {
                    String name = customerBranches.contains(rs.getObject("sucursal_id", UUID.class))
                            ? rs.getString("cliente_nombre") : null;
                    return new EquipmentOrder(rs.getObject("id", UUID.class), rs.getString("numero_orden"),
                            rs.getTimestamp("fecha_recepcion").toInstant(), rs.getString("estado"),
                            rs.getString("sucursal"), new EquipmentCustomer(rs.getObject("cliente_id", UUID.class),
                                    rs.getString("codigo_cliente"), name));
                });
        Map<UUID, EquipmentCustomer> customers = new java.util.LinkedHashMap<>();
        for (EquipmentOrder order : orders) {
            EquipmentCustomer customer = order.customer();
            customers.merge(customer.id(), customer, (previous, next) -> previous.name() == null ? next : previous);
        }
        return new EquipmentDetail(item, List.copyOf(customers.values()), orders);
    }

    private List<String> branchPermissions(SessionUser actor, UUID branch) {
        try {
            return auth.effectivePermissions(actor, branch);
        } catch (ResponseStatusException error) {
            if (error.getStatusCode() == HttpStatus.FORBIDDEN) return List.of();
            throw error;
        }
    }

    private record BranchAccess(UUID id, List<String> permissions) {}
    public record EquipmentCustomer(UUID id, String code, String name) {}
    public record EquipmentOrder(UUID id, String number, Instant receivedAt, String status, String branch,
                                 EquipmentCustomer customer) {}
    public record EquipmentDetail(Equipment equipment, List<EquipmentCustomer> customers, List<EquipmentOrder> orders) {}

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
                """, (rs, row) -> mapEquipment(rs), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Equipo no encontrado");
        return rows.get(0);
    }

    private Equipment mapEquipment(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Equipment(rs.getObject("id", UUID.class),
                rs.getObject("tipo_equipo_id", UUID.class), rs.getString("tipo_nombre"),
                rs.getObject("marca_id", UUID.class), rs.getString("marca_nombre"),
                rs.getObject("modelo_id", UUID.class), rs.getString("modelo_nombre"),
                rs.getString("fabricante_modelo_texto"), rs.getString("color"),
                rs.getString("capacidad"), rs.getString("numero_serie"),
                rs.getString("observaciones_tecnicas"));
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
