package ar.com.dimensiontech.gestion.inventory;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventoryLocationService {
    private static final String QR_PREFIX = "DTLOC:";
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public InventoryLocationService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional(readOnly = true)
    public List<LocationView> list(SessionUser actor, UUID branchId) {
        auth.requirePermission(actor, "inventario.ver", branchId);
        return jdbc.query(locationSelect() + """
                 WHERE d.sucursal_id = ?
                 ORDER BY d.codigo, l.codigo
                """, this::mapLocation, branchId);
    }

    @Transactional
    public LocationView create(SessionUser actor, CreateLocation command) {
        validate(command);
        UUID branchId = warehouseBranch(command.warehouseId(), command.productId());
        auth.requirePermission(actor, "inventario.ajustar", branchId);
        lockInventoryPosition(command.productId(), command.warehouseId());
        UUID id = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_ubicaciones
                        (id, deposito_id, codigo, nombre, producto_id, qr_token, estado,
                         creada_por, creada_en, actualizada_en)
                    VALUES (?, ?, ?, ?, ?, ?, 'ACTIVA', ?, now(), now())
                    """, id, command.warehouseId(), command.code().trim(),
                    command.name().trim(), command.productId(), token, actor.userId());
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ya existe esa ubicación o el repuesto ya tiene una ubicación activa en este depósito");
        }
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicacion_existencias
                    (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                     cantidad_disponible, actualizado_en)
                SELECT ?, GREATEST(COALESCE(s.cantidad_fisica, 0) - COALESCE(sum(le.cantidad_fisica), 0), 0),
                       GREATEST(COALESCE(s.cantidad_reservada, 0) - COALESCE(sum(le.cantidad_reservada), 0), 0),
                       GREATEST(COALESCE(s.cantidad_bloqueada, 0) - COALESCE(sum(le.cantidad_bloqueada), 0), 0),
                       GREATEST(COALESCE(s.cantidad_disponible, 0) - COALESCE(sum(le.cantidad_disponible), 0), 0),
                       now()
                  FROM (SELECT 1) seed
                  LEFT JOIN dimension_tech.inventario_existencias s
                    ON s.producto_id = ? AND s.deposito_id = ?
                  LEFT JOIN dimension_tech.inventario_ubicaciones other
                    ON other.producto_id = ? AND other.deposito_id = ?
                   AND other.estado = 'ACTIVA' AND other.id <> ?
                  LEFT JOIN dimension_tech.inventario_ubicacion_existencias le
                    ON le.ubicacion_id = other.id
                 GROUP BY s.cantidad_fisica, s.cantidad_reservada,
                          s.cantidad_bloqueada, s.cantidad_disponible
                ON CONFLICT (ubicacion_id) DO NOTHING
                """, id, command.productId(), command.warehouseId(), command.productId(),
                command.warehouseId(), id);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicaciones_historial
                    (ubicacion_id, producto_anterior_id, producto_nuevo_id, actor_usuario_id, motivo, ocurrido_en)
                VALUES (?, NULL, ?, ?, 'Asignación inicial de ubicación', now())
                """, id, command.productId(), actor.userId());
        return findByToken(actor, token);
    }

    @Transactional
    public LocationView assignProduct(SessionUser actor, UUID locationId, AssignProduct command) {
        if (command == null || command.productId() == null || blank(command.reason())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El repuesto y el motivo del cambio son obligatorios");
        }
        LocationRow snapshot = loadLocation(locationId);
        if (!"ALMACENAMIENTO".equals(snapshot.zone())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Una ubicación de cuarentena no puede reasignarse a otro repuesto");
        }
        UUID branchId = warehouseBranch(snapshot.warehouseId(), command.productId());
        auth.requirePermission(actor, "inventario.ajustar", branchId);
        if (!snapshot.branchId().equals(branchId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El nuevo repuesto no pertenece al ámbito de la sucursal de la ubicación");
        }
        List<String> positionKeys = new java.util.ArrayList<>(List.of(
                inventoryPositionKey(snapshot.productId(), snapshot.warehouseId()),
                inventoryPositionKey(command.productId(), snapshot.warehouseId())));
        positionKeys.stream().distinct().sorted().forEach(this::lockPositionKey);
        LocationRow current = loadLocationForUpdate(locationId);
        if (!current.productId().equals(snapshot.productId())
                || !current.qrToken().equals(snapshot.qrToken())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La ubicación cambió mientras se intentaba reemplazarla. Volvé a consultar e intentá nuevamente");
        }
        if (current.productId().equals(command.productId())) {
            return findByToken(actor, current.qrToken());
        }
        Integer nonZeroBalance = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.inventario_ubicacion_existencias
                 WHERE ubicacion_id = ?
                   AND (cantidad_fisica <> 0 OR cantidad_reservada <> 0
                        OR cantidad_bloqueada <> 0 OR cantidad_disponible <> 0)
                """, Integer.class, locationId);
        if (nonZeroBalance != null && nonZeroBalance > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede reemplazar el SKU de un compartimiento con existencias, reservas o bloqueos");
        }
        Integer pendingCustodies = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.inventario_custodias
                 WHERE ubicacion_origen_id = ? AND cantidad_pendiente > 0
                """, Integer.class, locationId);
        if (pendingCustodies != null && pendingCustodies > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede reemplazar el compartimiento mientras haya unidades bajo custodia del taller");
        }
        Integer activeReservations = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.inventario_reservas
                 WHERE ubicacion_id = ? AND lower(estado) = 'activa'
                """, Integer.class, locationId);
        if (activeReservations != null && activeReservations > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede reemplazar el compartimiento mientras existan reservas activas");
        }
        Integer activeReturns = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.inventario_devoluciones
                 WHERE ubicacion_cuarentena_id = ? AND estado IN ('cuarentena', 'evaluacion')
                """, Integer.class, locationId);
        if (activeReturns != null && activeReturns > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede reemplazar una ubicación vinculada a una devolución pendiente");
        }

        int retired = jdbc.update("""
                UPDATE dimension_tech.inventario_ubicaciones
                   SET estado = 'INACTIVA', actualizada_en = now()
                 WHERE id = ? AND estado = 'ACTIVA'
                """, locationId);
        if (retired != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La ubicación ya no está activa; volvé a consultar");
        }

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
        String codePrefix = current.code().substring(0, Math.min(current.code().length(), 31));
        String newCode = codePrefix + "-R" + suffix;
        String newName = current.name().length() > 91
                ? current.name().substring(0, 91) + " (nuevo)"
                : current.name() + " (nuevo)";
        UUID newLocationId = UUID.randomUUID();
        UUID newQrToken = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_ubicaciones
                        (id, deposito_id, codigo, nombre, producto_id, qr_token, estado, zona,
                         creada_por, creada_en, actualizada_en)
                    VALUES (?, ?, ?, ?, ?, ?, 'ACTIVA', 'ALMACENAMIENTO', ?, now(), now())
                    """, newLocationId, current.warehouseId(), newCode, newName,
                    command.productId(), newQrToken, actor.userId());
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se pudo crear el nuevo compartimiento; el SKU ya tiene una ubicación activa o el código está ocupado");
        }
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicacion_existencias
                    (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                     cantidad_disponible, actualizado_en)
                SELECT ?, GREATEST(COALESCE(s.cantidad_fisica, 0) - COALESCE(sum(le.cantidad_fisica), 0), 0),
                       GREATEST(COALESCE(s.cantidad_reservada, 0) - COALESCE(sum(le.cantidad_reservada), 0), 0),
                       GREATEST(COALESCE(s.cantidad_bloqueada, 0) - COALESCE(sum(le.cantidad_bloqueada), 0), 0),
                       GREATEST(COALESCE(s.cantidad_disponible, 0) - COALESCE(sum(le.cantidad_disponible), 0), 0),
                       now()
                  FROM (SELECT 1) seed
                  LEFT JOIN dimension_tech.inventario_existencias s
                    ON s.producto_id = ? AND s.deposito_id = ?
                  LEFT JOIN dimension_tech.inventario_ubicaciones other
                    ON other.producto_id = ? AND other.deposito_id = ?
                   AND other.estado = 'ACTIVA' AND other.id <> ?
                  LEFT JOIN dimension_tech.inventario_ubicacion_existencias le
                    ON le.ubicacion_id = other.id
                 GROUP BY s.cantidad_fisica, s.cantidad_reservada,
                          s.cantidad_bloqueada, s.cantidad_disponible
                ON CONFLICT (ubicacion_id) DO NOTHING
                """, newLocationId, command.productId(), current.warehouseId(),
                command.productId(), current.warehouseId(), newLocationId);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_ubicaciones_historial
                    (ubicacion_id, producto_anterior_id, producto_nuevo_id, actor_usuario_id, motivo, ocurrido_en)
                VALUES (?, ?, ?, ?, ?, now())
                """, newLocationId, current.productId(), command.productId(),
                actor.userId(), command.reason().trim());
        return findByToken(actor, newQrToken);
    }

    @Transactional(readOnly = true)
    public LocationView resolveQr(SessionUser actor, String qrPayload) {
        if (blank(qrPayload) || !qrPayload.trim().startsWith(QR_PREFIX)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El QR no corresponde a una ubicación de inventario Dimensión Tech");
        }
        String[] qrParts = qrPayload.trim().substring(QR_PREFIX.length()).split(":", 3);
        final UUID token;
        final String expectedBranchCode;
        final String expectedSku;
        try {
            if (qrParts.length == 1) {
                expectedBranchCode = null;
                expectedSku = null;
                token = UUID.fromString(qrParts[0]);
            } else if (qrParts.length == 3) {
                expectedBranchCode = qrParts[0];
                expectedSku = qrParts[1];
                token = UUID.fromString(qrParts[2]);
                if (blank(expectedBranchCode) || blank(expectedSku)) {
                    throw new IllegalArgumentException("QR identity is incomplete");
                }
            } else {
                throw new IllegalArgumentException("QR identity format is invalid");
            }
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El identificador del QR no es válido");
        }
        LocationView location = findByToken(actor, token);
        if (expectedBranchCode != null && (!expectedBranchCode.equalsIgnoreCase(location.branchCode())
                || !expectedSku.equalsIgnoreCase(location.sku()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El QR no coincide con la sucursal y el SKU vinculados a la ubicación");
        }
        return location;
    }

    private LocationView findByToken(SessionUser actor, UUID token) {
        List<LocationView> rows = jdbc.query(locationSelect() + " WHERE l.qr_token = ? AND l.estado = 'ACTIVA'",
                this::mapLocation, token);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La ubicación QR no existe o fue dada de baja");
        }
        LocationView location = rows.get(0);
        auth.requirePermission(actor, "inventario.ver", location.branchId());
        return location;
    }

    private String locationSelect() {
        return """
                SELECT l.id, l.qr_token, l.codigo AS location_code, l.nombre AS location_name,
                       l.estado, l.zona AS zone, l.producto_id, p.sku, p.nombre AS product_name,
                       d.id AS warehouse_id, d.codigo AS warehouse_code, d.nombre AS warehouse_name,
                       b.id AS branch_id, b.codigo AS branch_code, b.nombre AS branch_name,
                       COALESCE(le.cantidad_fisica, 0) AS physical,
                       COALESCE(le.cantidad_reservada, 0) AS reserved,
                       COALESCE(le.cantidad_bloqueada, 0) AS blocked,
                       COALESCE(le.cantidad_disponible, 0) AS available
                  FROM dimension_tech.inventario_ubicaciones l
                  JOIN dimension_tech.depositos d ON d.id = l.deposito_id
                  JOIN dimension_tech.sucursales b ON b.id = d.sucursal_id
                  JOIN dimension_tech.productos p ON p.id = l.producto_id
                  LEFT JOIN dimension_tech.inventario_ubicacion_existencias le
                    ON le.ubicacion_id = l.id
                """;
    }

    private LocationView mapLocation(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        UUID token = rs.getObject("qr_token", UUID.class);
        String branchCode = rs.getString("branch_code");
        String sku = rs.getString("sku");
        String qrPayload = QR_PREFIX + branchCode + ":" + sku + ":" + token;
        return new LocationView(rs.getObject("id", UUID.class), qrPayload,
                rs.getString("location_code"), rs.getString("location_name"), rs.getString("estado"),
                rs.getString("zone"), rs.getObject("branch_id", UUID.class), branchCode, rs.getString("branch_name"),
                rs.getObject("warehouse_id", UUID.class), rs.getString("warehouse_code"),
                rs.getString("warehouse_name"), rs.getObject("producto_id", UUID.class),
                sku, rs.getString("product_name"), rs.getBigDecimal("physical"),
                rs.getBigDecimal("reserved"), rs.getBigDecimal("blocked"), rs.getBigDecimal("available"));
    }

    private LocationRow loadLocation(UUID id) {
        List<LocationRow> rows = jdbc.query("""
                SELECT l.id, l.deposito_id, l.producto_id, l.qr_token, d.sucursal_id, l.codigo, l.nombre, l.zona
                  FROM dimension_tech.inventario_ubicaciones l
                  JOIN dimension_tech.depositos d ON d.id = l.deposito_id
                 WHERE l.id = ? AND l.estado = 'ACTIVA'
                """, (rs, n) -> new LocationRow(rs.getObject("id", UUID.class),
                rs.getObject("deposito_id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getObject("qr_token", UUID.class), rs.getObject("sucursal_id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre"), rs.getString("zona")), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ubicación inexistente o inactiva");
        return rows.get(0);
    }

    private String inventoryPositionKey(UUID productId, UUID warehouseId) {
        return "inventory-position:" + warehouseId + ":" + productId;
    }

    private void lockInventoryPosition(UUID productId, UUID warehouseId) {
        lockPositionKey(inventoryPositionKey(productId, warehouseId));
    }

    private void lockPositionKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key);
    }

    private LocationRow loadLocationForUpdate(UUID id) {
        List<LocationRow> rows = jdbc.query("""
                SELECT l.id, l.deposito_id, l.producto_id, l.qr_token, d.sucursal_id, l.codigo, l.nombre, l.zona
                  FROM dimension_tech.inventario_ubicaciones l
                  JOIN dimension_tech.depositos d ON d.id = l.deposito_id
                 WHERE l.id = ? AND l.estado = 'ACTIVA'
                 FOR UPDATE OF l
                """, (rs, n) -> new LocationRow(rs.getObject("id", UUID.class),
                rs.getObject("deposito_id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getObject("qr_token", UUID.class), rs.getObject("sucursal_id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre"), rs.getString("zona")), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ubicación inexistente o inactiva");
        return rows.get(0);
    }

    private UUID warehouseBranch(UUID warehouseId, UUID productId) {
        List<UUID> rows = jdbc.query("""
                SELECT d.sucursal_id
                  FROM dimension_tech.depositos d
                  JOIN dimension_tech.productos p ON p.id = ?
                 WHERE d.id = ? AND d.activo = true AND upper(d.tipo) <> 'CUARENTENA'
                   AND upper(p.estado) = 'ACTIVO' AND p.controla_stock = true
                """, (rs, n) -> rs.getObject(1, UUID.class), productId, warehouseId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "El producto o depósito no existe, está inactivo o no controla stock");
        return rows.get(0);
    }

    private void validate(CreateLocation command) {
        if (command == null || command.warehouseId() == null || command.productId() == null
                || blank(command.code()) || blank(command.name())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Depósito, repuesto, código y nombre de ubicación son obligatorios");
        }
        if (command.code().trim().length() > 40 || command.name().trim().length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El código o nombre de ubicación supera el largo permitido");
        }
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }

    private record LocationRow(UUID id, UUID warehouseId, UUID productId, UUID qrToken, UUID branchId, String code, String name, String zone) {}

    public record CreateLocation(UUID warehouseId, UUID productId, String code, String name) {}
    public record AssignProduct(UUID productId, String reason) {}
    public record LocationView(UUID id, String qrPayload, String locationCode, String locationName,
            String state, String zone, UUID branchId, String branchCode, String branchName, UUID warehouseId,
            String warehouseCode, String warehouseName, UUID productId, String sku, String productName,
            java.math.BigDecimal physical, java.math.BigDecimal reserved, java.math.BigDecimal blocked,
            java.math.BigDecimal available) {}
}
