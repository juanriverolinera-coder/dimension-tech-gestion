package ar.com.dimensiontech.gestion.inventory;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional(readOnly = true)
public class InventarioB2Consultas {
    private static final String CATALOGO = """
            WITH saldos AS (
                SELECT e.producto_id, sum(e.cantidad_disponible) AS disponible,
                       sum(e.stock_cuarentena) AS cuarentena, sum(coalesce(s.cantidad, 0)) AS salon
                  FROM dimension_tech.inventario_existencias e
                  JOIN dimension_tech.depositos d ON d.id = e.deposito_id
                  LEFT JOIN dimension_tech.inventario_salon_saldos s USING (producto_id, deposito_id)
                 WHERE d.sucursal_id = :sucursalId AND d.activo
                   AND (CAST(:depositoId AS uuid) IS NULL OR d.id = :depositoId)
                 GROUP BY e.producto_id
            )
            SELECT p.id, p.foto_version, p.sku, p.nombre, p.descripcion, p.tipo_item, p.categoria_id, p.unidad_medida,
                   p.marca_dispositivo, p.modelo_compatible, p.calidad_repuesto, p.ubicacion_gaveta,
                   p.categoria_comercial, m.nombre AS marca_producto, p.modelo_producto, p.color_producto, COALESCE(p.codigo_barras_fabricante, p.codigo_barras_principal) AS codigo_barras,
                   p.stock_minimo,
                   CASE WHEN :administrador THEN p.costo_referencia_actual END AS costo_unitario,
                   CASE WHEN :administrador THEN p.moneda_costo_referencia END AS moneda_costo,
                   COALESCE(p.precio_venta_ars, CASE WHEN p.moneda_precio_venta = 'ARS' THEN p.precio_venta_actual END) AS precio_ars,
                   COALESCE(p.precio_venta_usd, CASE WHEN p.moneda_precio_venta = 'USD' THEN p.precio_venta_actual END) AS precio_usd,
                   COALESCE(s.disponible, 0) AS disponible, COALESCE(s.cuarentena, 0) AS cuarentena, COALESCE(s.salon, 0) AS salon
              FROM dimension_tech.productos p
              LEFT JOIN dimension_tech.marcas_productos m ON m.id = p.marca_producto_id
              LEFT JOIN saldos s ON s.producto_id = p.id
             WHERE p.controla_stock AND upper(p.estado) = :estado
               AND (p.sucursal_id IS NULL OR p.sucursal_id = :sucursalId)
               AND (CAST(:depositoId AS uuid) IS NULL OR s.producto_id IS NOT NULL)
               AND (NOT :soloRepuestos OR p.tipo_item = 'REPUESTO')
            """;
    private static final String FILTROS = """
               AND (CAST(:tipo AS varchar) IS NULL OR p.tipo_item = :tipo)
               AND (NOT :soloEnCuarentena OR s.cuarentena > 0)
               AND strpos(lower(concat_ws(' ', p.nombre, p.sku, p.modelo_compatible, p.codigo_barras_fabricante,
                                          p.codigo_barras_principal, m.nombre, p.modelo_producto, p.color_producto)), lower(:q)) > 0
            """;

    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final AuthService auth;

    public InventarioB2Consultas(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.auth = auth;
    }

    public List<Categoria> categorias(SessionUser actor, UUID sucursalId, TipoItemInventario tipo) {
        auth.requireAdministrator(actor);
        scope(actor, sucursalId, null);
        return jdbc.query("""
                SELECT id, codigo, nombre FROM dimension_tech.categorias_productos
                 WHERE activa AND (?::varchar IS NULL OR tipo_item = ?) ORDER BY nombre, codigo
                """, (rs, row) -> new Categoria(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("nombre")),
                tipo == null ? null : tipo.name(), tipo == null ? null : tipo.name());
    }

    @Transactional
    public Categoria crearRubro(SessionUser actor, UUID sucursalId, String nombre) {
        return crearRubro(actor, sucursalId, nombre, TipoItemInventario.PRODUCTO);
    }

    @Transactional
    public Categoria crearRubro(SessionUser actor, UUID sucursalId, String nombre, TipoItemInventario tipo) {
        auth.requireAdministrator(actor);
        scope(actor, sucursalId, null);
        String limpio = nombre.strip();
        var creadas = jdbc.query("""
                INSERT INTO dimension_tech.categorias_productos
                    (codigo, nombre, tipo_item, orden_visual, activa, creado_en)
                VALUES (?, ?, ?, 0, true, now())
                ON CONFLICT DO NOTHING RETURNING id, codigo, nombre
                """, (rs, row) -> new Categoria(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)),
                (tipo == TipoItemInventario.PRODUCTO ? "COM-" : "REP-") + UUID.randomUUID().toString().replace("-", "").substring(0, 28), limpio, tipo.name());
        if (creadas.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una categoría con ese nombre");
        var rubro = creadas.getFirst();
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                   (actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, 'RUBRO_COMERCIAL_CREADO', 'INVENTARIO', 'categorias_productos', ?, 'EXITO', now())
                """, actor.userId(), rubro.id());
        return rubro;
    }

    public record Categoria(UUID id, String codigo, String nombre) {}

    public Pagina<Item> listar(SessionUser actor, UUID sucursalId, UUID depositoId, TipoItemInventario tipo,
                               String q, boolean soloEnCuarentena, int page, int size) {
        return listar(actor, sucursalId, depositoId, tipo, q, soloEnCuarentena, page, size, false);
    }

    @Transactional
    public void cambiarEstado(SessionUser actor, UUID sucursalId, UUID itemId, boolean discontinuar) {
        auth.requireAdministrator(actor);
        scope(actor, sucursalId, null);
        int changed = jdbc.update("""
                UPDATE dimension_tech.productos SET estado = ?, actualizado_en = now()
                 WHERE id = ? AND controla_stock AND (sucursal_id IS NULL OR sucursal_id = ?)
                   AND upper(estado) = ?
                """, discontinuar ? "discontinuado" : "activo", itemId, sucursalId,
                discontinuar ? "ACTIVO" : "DISCONTINUADO");
        if (changed != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El ítem no pertenece al catálogo o cambió de estado. Actualizá el listado.");
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                   (actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, 'INVENTARIO', 'productos', ?, 'EXITO', now())
                """, actor.userId(), discontinuar ? "PRODUCTO_DISCONTINUADO" : "PRODUCTO_REACTIVADO", itemId);
    }

    public Pagina<Item> listar(SessionUser actor, UUID sucursalId, UUID depositoId, TipoItemInventario tipo,
                               String q, boolean soloEnCuarentena, int page, int size, boolean discontinuados) {
        if (discontinuados) auth.requireAdministrator(actor);
        var scope = scope(actor, sucursalId, depositoId);
        var params = parametros(scope).addValue("tipo", tipo == null ? null : tipo.name())
                .addValue("soloEnCuarentena", soloEnCuarentena).addValue("q", q == null ? "" : q.trim());
        if (discontinuados) params.addValue("estado", "DISCONTINUADO");
        return paginar(CATALOGO + FILTROS, "nombre, sku, id", params, page, size,
                (rs, row) -> item(rs, scope));
    }

    public Pagina<Movimiento> movimientos(SessionUser actor, UUID sucursalId, UUID depositoId, UUID itemId,
                                          int page, int size) {
        var scope = scope(actor, sucursalId, depositoId);
        return paginar("""
                SELECT m.id, m.producto_id, p.sku, m.sucursal_id, m.deposito_id, m.confirmado_por,
                       m.confirmado_en, m.tipo_movimiento_b2, m.cantidad, m.motivo_ajuste, m.referencia_externa
                  FROM dimension_tech.inventario_movimientos m
                  JOIN dimension_tech.productos p ON p.id = m.producto_id
                 WHERE m.sucursal_id = :sucursalId
                   AND (CAST(:depositoId AS uuid) IS NULL OR m.deposito_id = :depositoId)
                   AND (CAST(:itemId AS uuid) IS NULL OR m.producto_id = :itemId)
                   AND (NOT :soloRepuestos OR p.tipo_item = 'REPUESTO')
                   AND m.tipo_movimiento_b2 IN ('ENVIO_CUARENTENA', 'DEVOLUCION_CLIENTE', 'REINGRESO_APROBADO', 'BAJA_RMA')
                """, "confirmado_en DESC, id DESC", parametros(scope).addValue("itemId", itemId), page, size,
                (rs, row) -> new Movimiento(rs.getObject("id", UUID.class), rs.getObject("producto_id", UUID.class),
                        rs.getString("sku"), sucursalId, rs.getObject("deposito_id", UUID.class),
                        rs.getObject("confirmado_por", UUID.class), rs.getTimestamp("confirmado_en").toInstant(),
                        TipoMovimientoInventario.valueOf(rs.getString("tipo_movimiento_b2")), rs.getInt("cantidad"),
                        rs.getString("motivo_ajuste"), rs.getString("referencia_externa")));
    }

    Item porId(SessionUser actor, UUID sucursalId, UUID depositoId, UUID itemId) {
        var scope = scope(actor, sucursalId, depositoId);
        return unico(CATALOGO + " AND p.id = :itemId", parametros(scope).addValue("itemId", itemId), scope);
    }

    Item porCodigo(SessionUser actor, UUID sucursalId, UUID depositoId, String codigo, boolean soloSku) {
        var scope = scope(actor, sucursalId, depositoId);
        String filtro = soloSku ? " AND (p.sku = :codigo OR p.sku_anterior = :codigo)"
                : """
                  AND (upper(p.sku) = upper(:codigo) OR upper(p.sku_anterior) = upper(:codigo) OR p.codigo_barras_fabricante = :codigo OR p.codigo_barras_principal = :codigo)
                  """;
        return unico(CATALOGO + filtro, parametros(scope).addValue("codigo", codigo), scope);
    }

    void verificarSucursal(SessionUser actor, UUID sucursalId) {
        auth.requirePermission(actor, "inventario.ver", sucursalId);
    }

    private Scope scope(SessionUser actor, UUID sucursalId, UUID depositoId) {
        verificarSucursal(actor, sucursalId);
        var branch = jdbc.query("""
                SELECT nombre FROM dimension_tech.sucursales
                 WHERE id = ? AND upper(estado) IN ('ACTIVO', 'ACTIVA')
                """, (rs, row) -> rs.getString(1), sucursalId);
        if (branch.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La sucursal no existe o está inactiva");
        if (depositoId != null && !Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.depositos WHERE id = ? AND sucursal_id = ? AND activo)
                """, Boolean.class, depositoId, sucursalId))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El depósito no está activo en la sucursal indicada");
        }
        var contexto = auth.workContext(actor);
        String role = contexto.roleCode() == null ? "" : contexto.roleCode().toUpperCase(Locale.ROOT);
        boolean soloRepuestos = !contexto.isAdministrator() && List.of("TALLER", "TECNICO", "TALLER_TECNICO").contains(role);
        return new Scope(sucursalId, branch.getFirst(), depositoId, contexto.isAdministrator(), soloRepuestos);
    }

    private MapSqlParameterSource parametros(Scope scope) {
        return new MapSqlParameterSource("sucursalId", scope.sucursalId()).addValue("depositoId", scope.depositoId())
                .addValue("estado", "ACTIVO").addValue("administrador", scope.administrador()).addValue("soloRepuestos", scope.soloRepuestos());
    }

    private Item unico(String sql, MapSqlParameterSource params, Scope scope) {
        var rows = named.query(sql + " LIMIT 2", params, (rs, row) -> item(rs, scope));
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No se encontró el ítem en esta sucursal o depósito");
        if (rows.size() > 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "El código es ambiguo. Escaneá la etiqueta QR del ítem");
        return rows.getFirst();
    }

    private <T> Pagina<T> paginar(String sql, String order, MapSqlParameterSource params, int page, int size,
                                  org.springframework.jdbc.core.RowMapper<T> mapper) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La página debe ser no negativa y el tamaño debe estar entre 1 y 100");
        }
        long total = named.queryForObject("SELECT count(*) FROM (" + sql + ") resultados", params, Long.class);
        params.addValue("limite", size).addValue("inicio", (long) page * size);
        return new Pagina<>(named.query(sql + " ORDER BY " + order + " LIMIT :limite OFFSET :inicio", params, mapper),
                page, size, total);
    }

    private Item item(ResultSet rs, Scope scope) throws SQLException {
        return new Item(rs.getObject("id", UUID.class), rs.getString("sku"), rs.getString("nombre"),
                rs.getString("descripcion"), TipoItemInventario.valueOf(rs.getString("tipo_item")),
                rs.getObject("categoria_id", UUID.class), rs.getString("unidad_medida"),
                scope.sucursalId(), scope.sucursalNombre(), scope.depositoId(),
                rs.getString("marca_dispositivo"), rs.getString("modelo_compatible"), rs.getString("calidad_repuesto"),
                rs.getString("ubicacion_gaveta"), rs.getString("categoria_comercial"), rs.getString("codigo_barras"),
                rs.getBigDecimal("stock_minimo"), rs.getBigDecimal("disponible"), rs.getLong("cuarentena"),
                rs.getBigDecimal("costo_unitario"), rs.getString("moneda_costo"),
                rs.getBigDecimal("precio_ars"), rs.getBigDecimal("precio_usd"),
                rs.getBigDecimal("salon"), rs.getBigDecimal("disponible").subtract(rs.getBigDecimal("salon")),
                rs.getString("marca_producto"), rs.getString("modelo_producto"), rs.getString("color_producto"),
                rs.getObject("foto_version", UUID.class));
    }

    private record Scope(UUID sucursalId, String sucursalNombre, UUID depositoId, boolean administrador,
                         boolean soloRepuestos) {}
    public record Pagina<T>(List<T> items, int page, int size, long total) {}
    public record Item(UUID itemId, String sku, String nombre, String descripcion, TipoItemInventario tipoItem,
                       UUID categoriaId, String unidadMedida, UUID sucursalId, String sucursalNombre, UUID depositoId,
                       String marcaDispositivo, String modeloCompatible, String calidadRepuesto, String ubicacionGaveta,
                       String categoriaComercial, String codigoBarrasFabricante, BigDecimal stockMinimo,
                       BigDecimal stockDisponible, long stockCuarentena, BigDecimal costoUnitario, String monedaCosto,
                       BigDecimal precioVentaArs, BigDecimal precioVentaUsd, BigDecimal stockSalon, BigDecimal stockDeposito,
                       String marca, String modelo, String color, UUID fotoVersion) {}
    public record Movimiento(UUID id, UUID itemId, String sku, UUID sucursalId, UUID depositoId, UUID usuarioId,
                             Instant creadoEn, TipoMovimientoInventario tipoMovimiento, int cantidad, String motivo,
                             String referenciaExterna) {}
}
