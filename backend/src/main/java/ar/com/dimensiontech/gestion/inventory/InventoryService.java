package ar.com.dimensiontech.gestion.inventory;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class InventoryService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public InventoryService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional
    public InventarioB2.Saldo altaRepuesto(SessionUser actor, InventarioB2.AltaRepuesto command) {
        if (command == null) throw badInventoryRequest("Los datos del repuesto son obligatorios");
        return altaItem(actor, command.datos(), TipoItemInventario.REPUESTO,
                optionalText(command.marcaDispositivo(), 100), optionalText(command.modeloCompatible(), 150),
                optionalText(command.calidadRepuesto(), 80), optionalText(command.ubicacionGaveta(), 80), null, command.codigoBarrasFabricante());
    }

    @Transactional
    public InventarioB2.Saldo altaProducto(SessionUser actor, InventarioB2.AltaProducto command) {
        if (command == null) throw badInventoryRequest("Los datos del producto son obligatorios");
        return altaItem(actor, command.datos(), TipoItemInventario.PRODUCTO, null, null, null, null, command, command.codigoBarrasFabricante());
    }

    private InventarioB2.Saldo altaItem(SessionUser actor, InventarioB2.Alta datos, TipoItemInventario tipo,
                                      String marca, String modelo, String calidad, String gaveta,
                                      InventarioB2.AltaProducto producto, String fabricante) {
        if (datos == null || blank(datos.nombre())) {
            throw badInventoryRequest("El nombre del ítem es obligatorio");
        }
        auth.requireAdministrator(actor);
        UUID deposito = DepositoOperativo.resolver(jdbc, datos.sucursalId(), datos.depositoId());
        validatePosition(datos.sucursalId(), deposito);
        if (datos.cantidadInicial() < 0) throw badInventoryRequest("La cantidad inicial no puede ser negativa");
        String nombre = optionalText(datos.nombre(), 180);
        String referencia = optionalText(datos.referencia(), 120);
        var comercial = datos.comercial() == null
                ? new InventarioB2.DatosComerciales(null, null, null, null, null) : datos.comercial();
        validarComercialB2(comercial);
        BigDecimal precioPrincipal = comercial.precioVentaArs() != null
                ? comercial.precioVentaArs() : comercial.precioVentaUsd();
        String monedaPrincipal = comercial.precioVentaArs() != null ? "ARS"
                : comercial.precioVentaUsd() != null ? "USD" : null;
        UUID categoriaId = datos.categoriaId();
        String categoriaComercial = producto == null ? null : optionalText(producto.categoriaComercial(), 100);
        if (producto != null && producto.rubroId() != null) {
            categoriaId = producto.rubroId();
            categoriaComercial = jdbc.query("""
                    SELECT nombre FROM dimension_tech.categorias_productos
                     WHERE id = ? AND activa AND tipo_item = 'PRODUCTO'
                    """, (rs, row) -> rs.getString(1), categoriaId).stream().findFirst()
                    .orElseThrow(() -> badInventoryRequest("El rubro comercial no existe o está inactivo"));
        }
        if (categoriaId == null) throw badInventoryRequest(tipo == TipoItemInventario.REPUESTO
                ? "Seleccioná una categoría de repuestos" : "Seleccioná un rubro comercial");
        boolean activeCategory = Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.categorias_productos
                    WHERE id = ? AND activa AND (? = 'PRODUCTO' OR tipo_item IS DISTINCT FROM 'PRODUCTO'))
                """, Boolean.class, categoriaId, tipo.name()));
        if (!activeCategory) throw badInventoryRequest("La categoría no corresponde a la rama o está inactiva");

        String nombreMarca = producto == null ? null : optionalText(producto.marca(), 100);
        UUID marcaId = nombreMarca == null ? null : jdbc.queryForObject("""
                INSERT INTO dimension_tech.marcas_productos (nombre, activa, creado_en)
                VALUES (?, true, now()) ON CONFLICT (nombre) DO UPDATE SET nombre = EXCLUDED.nombre
                RETURNING id
                """, UUID.class, nombreMarca);
        String modeloProducto = producto == null ? null : optionalText(producto.modelo(), 150);
        String colorProducto = producto == null ? null : optionalText(producto.color(), 80);
        String codigoBarras = optionalText(fabricante, 100);

        UUID itemId = UUID.randomUUID();
        String sku = codigoComercial(datos.sku());
        if (sku == null) {
            String etiqueta = categoriaComercial;
            if (etiqueta == null) {
                String categoria = jdbc.queryForObject("SELECT nombre FROM dimension_tech.categorias_productos WHERE id = ?",
                        String.class, categoriaId);
                etiqueta = tipo == TipoItemInventario.REPUESTO || !"Productos".equalsIgnoreCase(categoria)
                        ? categoria : nombre;
            }
            sku = jdbc.queryForObject("SELECT dimension_tech.siguiente_sku(?, ?)", String.class, etiqueta,
                    tipo == TipoItemInventario.REPUESTO ? "REP" : "PRD");
        }
        int inserted = jdbc.update("""
                INSERT INTO dimension_tech.productos
                    (id, sucursal_id, sku, nombre, categoria_id, tipo_producto, tipo_item,
                     unidad_medida, controla_stock, permite_stock_negativo, requiere_numero_serie,
                     stock_minimo, estado, creado_en, actualizado_en, marca_dispositivo, modelo_compatible,
                     calidad_repuesto, ubicacion_gaveta, categoria_comercial, codigo_barras_fabricante, descripcion,
                     costo_referencia_actual, moneda_costo_referencia, precio_venta_actual, moneda_precio_venta,
                     precio_venta_ars, precio_venta_usd, marca_producto_id, modelo_producto, color_producto)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'unidad', true, false, false, ?, 'activo', now(), now(), ?, ?, ?, ?, ?, ?, ?,
                        ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (sku) DO NOTHING
                """, itemId, datos.sucursalId(), sku, nombre, categoriaId,
                tipo == TipoItemInventario.REPUESTO ? "repuesto" : "accesorio", tipo.name(),
                comercial.stockMinimo() == null ? BigDecimal.ZERO : comercial.stockMinimo(),
                marca, modelo, calidad, gaveta, categoriaComercial, codigoBarras, optionalText(datos.descripcion(), 2000),
                comercial.costoUnitario(), comercial.monedaCosto(), precioPrincipal, monedaPrincipal,
                comercial.precioVentaArs(), comercial.precioVentaUsd(), marcaId, modeloProducto, colorProducto);
        if (inserted == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un ítem con ese SKU");

        // Una solicitud de compra o de taller no acredita unidades en el depósito.
        if (datos.cantidadInicial() == 0) {
            auth.requirePermission(actor, "inventario.ajustar", datos.sucursalId());
            ensureStockRow(itemId, deposito);
            audit(actor.userId(), "ALTA_SIN_EXISTENCIAS", itemId);
            return new InventarioB2.Saldo(itemId, datos.sucursalId(), deposito, sku, BigDecimal.ZERO, 0, null);
        }
        return moverStockB2(actor, datos.sucursalId(), deposito, itemId, datos.cantidadInicial(),
                TipoMovimientoInventario.INGRESO, "Alta inicial de inventario", referencia);
    }

    private String codigoComercial(String valor) {
        if (blank(valor)) return null;
        String codigo = valor.strip().toUpperCase(java.util.Locale.ROOT);
        if (codigo.length() > 48) throw badInventoryRequest("El código comercial supera los 48 caracteres");
        if (codigo.matches("(PROD|REP)-[0-9A-F]{32}")) {
            throw badInventoryRequest("Ingresá un código comercial sin identificadores UUID");
        }
        return codigo;
    }

    @Transactional
    public void editarCodigos(SessionUser actor, UUID sucursalId, UUID itemId, String codigo, String fabricante) {
        auth.requireAdministrator(actor);
        auth.requirePermission(actor, "inventario.ajustar", sucursalId);
        String sku = codigoComercial(codigo);
        if (sku == null) throw badInventoryRequest("Ingresá un código comercial");
        try {
            int updated = jdbc.update("""
                    UPDATE dimension_tech.productos p
                       SET sku = ?, codigo_barras_fabricante = ?, actualizado_en = now()
                     WHERE p.id = ? AND (p.sucursal_id = ? OR (p.sucursal_id IS NULL AND EXISTS (
                        SELECT 1 FROM dimension_tech.inventario_existencias e
                        JOIN dimension_tech.depositos d ON d.id = e.deposito_id
                        WHERE e.producto_id = p.id AND d.sucursal_id = ?)))
                    """, sku, optionalText(fabricante, 100), itemId, sucursalId, sucursalId);
            if (updated == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ítem no encontrado en la sucursal");
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe un ítem con ese código comercial");
        }
    }

    private void validarComercialB2(InventarioB2.DatosComerciales comercial) {
        validarImporteB2(comercial.stockMinimo(), 4, "El stock mínimo");
        validarImporteB2(comercial.costoUnitario(), 2, "El costo unitario");
        validarImporteB2(comercial.precioVentaArs(), 2, "El precio en ARS");
        validarImporteB2(comercial.precioVentaUsd(), 2, "El precio en USD");
        if ((comercial.costoUnitario() == null) != (comercial.monedaCosto() == null)
                || (comercial.monedaCosto() != null && !List.of("ARS", "USD").contains(comercial.monedaCosto()))) {
            throw badInventoryRequest("El costo unitario y su moneda deben indicarse juntos. Usá ARS o USD");
        }
    }

    private void validarImporteB2(BigDecimal importe, int escala, String campo) {
        if (importe == null) return;
        BigDecimal reducido = importe.stripTrailingZeros();
        if (importe.signum() < 0 || reducido.scale() > escala
                || reducido.precision() - reducido.scale() > 18 - escala) {
            throw badInventoryRequest(campo + " debe ser no negativo y respetar el máximo de " + escala + " decimales");
        }
    }

    @Transactional
    public InventarioB2.Saldo enviarACuarentena(SessionUser actor, UUID sucursalId, UUID itemId,
                                               int cantidad, String motivo, String referencia) {
        return enviarACuarentena(actor, sucursalId, resolverDepositoB2(actor, sucursalId, itemId),
                itemId, cantidad, motivo, referencia);
    }

    @Transactional
    public InventarioB2.Saldo registrarDevolucionCliente(SessionUser actor, UUID sucursalId, UUID itemId,
                                                        int cantidad, String motivo, String referencia) {
        return registrarDevolucionCliente(actor, sucursalId, resolverDepositoB2(actor, sucursalId, itemId),
                itemId, cantidad, motivo, referencia);
    }

    @Transactional
    public InventarioB2.Saldo resolverCuarentena(SessionUser actor, UUID sucursalId, UUID itemId,
                                                int cantidad, boolean aprobarReingreso, String motivo) {
        return resolverCuarentena(actor, sucursalId, resolverDepositoB2(actor, sucursalId, itemId),
                itemId, cantidad, aprobarReingreso, motivo);
    }

    private UUID resolverDepositoB2(SessionUser actor, UUID sucursalId, UUID itemId) {
        if (sucursalId == null || itemId == null) throw badInventoryRequest("La sucursal y el ítem son obligatorios");
        auth.requirePermission(actor, "inventario.ajustar", sucursalId);
        return DepositoOperativo.resolver(jdbc, sucursalId, null);
    }

    @Transactional
    public InventarioB2.Saldo enviarACuarentena(SessionUser actor, UUID sucursalId, UUID depositoId,
                                               UUID itemId, int cantidad, String motivo, String referencia) {
        return moverStockB2(actor, sucursalId, depositoId, itemId, cantidad,
                TipoMovimientoInventario.ENVIO_CUARENTENA, motivo, referencia);
    }

    @Transactional
    public InventarioB2.Saldo registrarDevolucionCliente(SessionUser actor, UUID sucursalId, UUID depositoId,
                                                        UUID itemId, int cantidad, String motivo, String referencia) {
        return moverStockB2(actor, sucursalId, depositoId, itemId, cantidad,
                TipoMovimientoInventario.DEVOLUCION_CLIENTE, motivo, referencia);
    }

    @Transactional
    public InventarioB2.Saldo resolverCuarentena(SessionUser actor, UUID sucursalId, UUID depositoId,
                                                UUID itemId, int cantidad, boolean aprobarReingreso, String motivo) {
        return moverStockB2(actor, sucursalId, depositoId, itemId, cantidad,
                aprobarReingreso ? TipoMovimientoInventario.REINGRESO_APROBADO : TipoMovimientoInventario.BAJA_RMA,
                motivo, null);
    }

    private InventarioB2.Saldo moverStockB2(SessionUser actor, UUID sucursalId, UUID depositoId, UUID itemId,
                                           int cantidad, TipoMovimientoInventario tipo, String motivo, String referencia) {
        if (cantidad <= 0 || blank(motivo)) {
            throw badInventoryRequest("La cantidad debe ser mayor que cero y el motivo es obligatorio");
        }
        validatePosition(sucursalId, depositoId);
        auth.requirePermission(actor, "inventario.ajustar", sucursalId);
        referencia = optionalText(referencia, 120);
        String sku = jdbc.query("""
                SELECT sku FROM dimension_tech.productos WHERE id = ? AND controla_stock
                    AND upper(estado) = 'ACTIVO' AND (sucursal_id IS NULL OR sucursal_id = ?)
                """, (rs, row) -> rs.getString(1), itemId, sucursalId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "El ítem no existe o no está habilitado en esta sucursal"));

        lockInventoryPosition(itemId, depositoId);
        ensureStockRow(itemId, depositoId);
        Stock stock = loadStock(itemId, depositoId, true);
        int cuarentena = jdbc.queryForObject("""
                SELECT stock_cuarentena FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ?
                """, Integer.class, itemId, depositoId);
        var delta = InventarioB2.calcularMovimiento(tipo, cantidad, stock.available(), cuarentena);

        UUID ubicacion = actualizarUbicacionesB2(actor, itemId, depositoId, cantidad, tipo);
        int newQuarantine = cuarentena + delta.cuarentena();
        BigDecimal newAvailable = stock.available().add(delta.disponible());
        jdbc.update("""
                UPDATE dimension_tech.inventario_existencias
                   SET cantidad_fisica = ?, cantidad_bloqueada = ?, cantidad_disponible = ?,
                       stock_cuarentena = ?, actualizado_en = now(), version = version + 1
                 WHERE producto_id = ? AND deposito_id = ?
                """, stock.physical().add(delta.fisico()), stock.blocked().add(BigDecimal.valueOf(delta.cuarentena())),
                newAvailable, newQuarantine, itemId, depositoId);
        UUID movimiento = UUID.randomUUID();
        Cost costoInicial = tipo == TipoMovimientoInventario.INGRESO ? loadProductCost(itemId) : new Cost(null, null);
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_movimientos
                    (id, producto_id, sucursal_id, deposito_id, ubicacion_id, tipo_movimiento,
                     tipo_movimiento_b2, sentido, cantidad, motivo_ajuste, referencia_externa, confirmado_por,
                     confirmado_en, costo_unitario_snapshot, moneda_costo)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), ?, ?)
                """, movimiento, itemId, sucursalId, depositoId, ubicacion, tipo.tipoHistorico,
                tipo.name(), tipo.sentido, cantidad, motivo.trim(), referencia, actor.userId(),
                costoInicial.amount(), costoInicial.currency());
        audit(actor.userId(), "INVENTARIO_" + tipo.name(), movimiento);
        return new InventarioB2.Saldo(itemId, sucursalId, depositoId, sku, newAvailable, newQuarantine, movimiento);
    }

    private UUID actualizarUbicacionesB2(SessionUser actor, UUID itemId, UUID depositoId, int cantidad,
                                         TipoMovimientoInventario tipo) {
        BigDecimal units = BigDecimal.valueOf(cantidad);
        UUID storage = switch (tipo) {
            case INGRESO, EGRESO, ENVIO_CUARENTENA, REINGRESO_APROBADO ->
                ensureInventoryLocation(actor.userId(), itemId, depositoId, "ALMACENAMIENTO");
            default -> null;
        };
        UUID quarantine = switch (tipo) {
            case ENVIO_CUARENTENA, DEVOLUCION_CLIENTE, REINGRESO_APROBADO, BAJA_RMA ->
                ensureInventoryLocation(actor.userId(), itemId, depositoId, "CUARENTENA");
            default -> null;
        };
        if (tipo == TipoMovimientoInventario.INGRESO || tipo == TipoMovimientoInventario.REINGRESO_APROBADO) {
            updateLocationBalance(storage, units, BigDecimal.ZERO, BigDecimal.ZERO, units);
        }
        if (tipo == TipoMovimientoInventario.ENVIO_CUARENTENA || tipo == TipoMovimientoInventario.EGRESO) {
            updateLocationBalance(storage, units.negate(), BigDecimal.ZERO, BigDecimal.ZERO, units.negate());
        }
        if (quarantine != null) {
            BigDecimal delta = tipo == TipoMovimientoInventario.ENVIO_CUARENTENA
                    || tipo == TipoMovimientoInventario.DEVOLUCION_CLIENTE ? units : units.negate();
            updateLocationBalance(quarantine, delta, BigDecimal.ZERO, delta, BigDecimal.ZERO);
        }
        return quarantine != null ? quarantine : storage;
    }

    private void validatePosition(UUID sucursalId, UUID depositoId) {
        if (sucursalId == null || depositoId == null || !Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.depositos d JOIN dimension_tech.sucursales s ON s.id = d.sucursal_id
                    WHERE d.id = ? AND s.id = ? AND d.activo AND upper(d.tipo) <> 'CUARENTENA'
                      AND upper(s.estado) IN ('ACTIVO', 'ACTIVA'))
                """, Boolean.class, depositoId, sucursalId))) {
            throw badInventoryRequest("El depósito debe estar activo y pertenecer a la sucursal indicada");
        }
    }

    private String optionalText(String value, int maxLength) {
        if (blank(value)) return null;
        String normalized = value.trim();
        if (normalized.length() > maxLength) throw badInventoryRequest("Un dato excede el máximo de " + maxLength + " caracteres");
        return normalized;
    }

    private ResponseStatusException badInventoryRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    @Transactional(readOnly = true)
    public Stock getStock(SessionUser actor, UUID productId, UUID warehouseId) {
        UUID branchId = requireWarehouse(productId, warehouseId);
        auth.requirePermission(actor, "inventario.ver", branchId);
        return loadStock(productId, warehouseId, false);
    }

    @Transactional(readOnly = true)
    public List<BranchOption> branches(SessionUser actor) {
        AuthService.WorkContext context = auth.workContext(actor);
        List<BranchOption> candidates = jdbc.query("""
                SELECT id, codigo, nombre
                  FROM dimension_tech.sucursales
                 WHERE upper(estado) IN ('ACTIVO', 'ACTIVA')
                 ORDER BY (upper(btrim(codigo)) = 'CASEROS') DESC, nombre, codigo
                """, (rs, row) -> new BranchOption(rs.getObject("id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre")));
        if (!context.isAdministrator()) {
            candidates = candidates.stream().filter(branch -> branch.id().equals(context.branchId())).toList();
        }
        return candidates.stream().filter(branch -> {
            List<String> permissions = auth.effectivePermissions(actor, branch.id());
            return List.of("inventario.ver", "inventario.ajustar", "inventario.reservar",
                    "inventario.consumir", "inventario.liberar", "ventas.ver", "ventas.crear",
                    "caja.ver", "caja.abrir", "caja.cerrar", "caja.movimiento",
                    "compras.ver", "compras.crear", "compras.aprobar", "compras.recibir")
                    .stream().anyMatch(permissions::contains);
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<WarehouseOption> warehouses(SessionUser actor, UUID branchId) {
        if (branchId == null) {
            branchId = branches(actor).stream().findFirst().map(BranchOption::id)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "No hay sucursales autorizadas para inventario"));
        }
        List<String> permissions = auth.effectivePermissions(actor, branchId);
        boolean canReadOperationalCatalog = List.of("inventario.ver", "ventas.ver", "ventas.crear",
                "compras.ver", "compras.crear").stream().anyMatch(permissions::contains);
        if (!canReadOperationalCatalog) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tenés permiso para consultar el catálogo operativo de esta sucursal");
        }
        return jdbc.query("""
                SELECT d.id, d.codigo, d.nombre, d.tipo
                  FROM dimension_tech.depositos d
                  JOIN dimension_tech.sucursales b ON b.id = d.sucursal_id
                 WHERE d.sucursal_id = ? AND d.activo AND upper(d.tipo) <> 'CUARENTENA'
                   AND upper(b.estado) IN ('ACTIVO', 'ACTIVA')
                 ORDER BY (upper(d.tipo) = 'PRINCIPAL') DESC, d.nombre, d.codigo
                """, (rs, row) -> new WarehouseOption(rs.getObject("id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre"), rs.getString("tipo")), branchId);
    }

    @Transactional(readOnly = true)
    public InventoryCatalog catalog(SessionUser actor, UUID branchId) {
        var warehouses = warehouses(actor, branchId);
        var context = auth.workContext(actor);
        return new InventoryCatalog(branchId, warehouses,
                catalogProducts(jdbc, branchId, context != null && context.isAdministrator()));
    }

    // Callers authorize the branch through the inventory permissions or the repair order.
    public static List<ProductOption> catalogProducts(JdbcTemplate jdbc, UUID branchId, boolean includeCost) {
        Map<UUID, Map<UUID, BigDecimal>> balances = new HashMap<>();
        jdbc.query("""
                SELECT s.producto_id, s.deposito_id, s.cantidad_disponible
                  FROM dimension_tech.inventario_existencias s
                  JOIN dimension_tech.depositos d ON d.id = s.deposito_id
                 WHERE d.sucursal_id = ? AND d.activo AND upper(d.tipo) <> 'CUARENTENA'
                """, rs -> {
            balances.computeIfAbsent(rs.getObject("producto_id", UUID.class), key -> new HashMap<>())
                    .put(rs.getObject("deposito_id", UUID.class), rs.getBigDecimal("cantidad_disponible"));
        }, branchId);
        return jdbc.query("""
                SELECT p.id, p.sku, p.nombre, p.tipo_producto, p.unidad_medida,
                       p.precio_venta_actual, p.moneda_precio_venta, p.stock_minimo,
                       concat_ws(' ', p.marca_dispositivo, m.nombre) AS marca,
                       concat_ws(' ', p.modelo_compatible, p.modelo_producto) AS modelo,
                       concat_ws(' ', c.nombre, p.categoria_comercial) AS categoria,
                       CASE WHEN ? THEN p.costo_referencia_actual END AS costo,
                       CASE WHEN ? THEN p.moneda_costo_referencia END AS moneda_costo
                  FROM dimension_tech.productos p
                  LEFT JOIN dimension_tech.marcas_productos m ON m.id = p.marca_producto_id
                  LEFT JOIN dimension_tech.categorias_productos c ON c.id = p.categoria_id
                 WHERE p.controla_stock AND upper(p.estado) = 'ACTIVO'
                   AND (p.sucursal_id IS NULL OR p.sucursal_id = ?)
                 ORDER BY p.nombre, p.sku
                """, (rs, row) -> new ProductOption(rs.getObject("id", UUID.class),
                rs.getString("sku"), rs.getString("nombre"), rs.getString("tipo_producto"),
                rs.getString("unidad_medida"), rs.getBigDecimal("precio_venta_actual"),
                rs.getString("moneda_precio_venta"), rs.getBigDecimal("stock_minimo"),
                rs.getString("marca"), rs.getString("modelo"), rs.getString("categoria"),
                rs.getBigDecimal("costo"), rs.getString("moneda_costo"),
                balances.getOrDefault(rs.getObject("id", UUID.class), Map.of())), includeCost, includeCost, branchId);
    }

    @Transactional(readOnly = true)
    public List<ReservationSummary> reservationsForOrder(SessionUser actor, UUID orderId) {
        List<UUID> branches = jdbc.query("""
                SELECT sucursal_id FROM dimension_tech.ordenes WHERE id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), orderId);
        if (branches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        auth.requirePermission(actor, "inventario.ver", branches.get(0));
        return jdbc.query("""
                SELECT r.id, r.producto_id, r.deposito_id, r.orden_id, r.intervencion_id,
                       r.cantidad, r.estado, r.idempotencia,
                       COALESCE((SELECT sum(m.cantidad)
                                   FROM dimension_tech.inventario_movimientos m
                                  WHERE m.reserva_id = r.id
                                    AND m.tipo_movimiento IN ('consumo_reparacion', 'venta')), 0) AS consumo_directo,
                       COALESCE((SELECT sum(c.cantidad_consumida)
                                   FROM dimension_tech.inventario_custodias c
                                  WHERE c.reserva_id = r.id), 0) AS consumo_custodia,
                       COALESCE((SELECT sum(c.cantidad_retirada)
                                   FROM dimension_tech.inventario_custodias c
                                  WHERE c.reserva_id = r.id), 0) AS retirada,
                       COALESCE((SELECT sum(c.cantidad_pendiente)
                                   FROM dimension_tech.inventario_custodias c
                                  WHERE c.reserva_id = r.id), 0) AS custodia_pendiente,
                       COALESCE((SELECT sum(c.cantidad_devuelta)
                                   FROM dimension_tech.inventario_custodias c
                                  WHERE c.reserva_id = r.id), 0) AS devuelta,
                       COALESCE((SELECT sum(c.cantidad_cuarentena)
                                   FROM dimension_tech.inventario_custodias c
                                  WHERE c.reserva_id = r.id), 0) AS cuarentena
                  FROM dimension_tech.inventario_reservas r
                 WHERE r.orden_id = ?
                 ORDER BY r.reservada_en, r.id
                """, (rs, row) -> {
                    BigDecimal quantity = rs.getBigDecimal("cantidad");
                    BigDecimal directConsumed = rs.getBigDecimal("consumo_directo");
                    BigDecimal custodyConsumed = rs.getBigDecimal("consumo_custodia");
                    BigDecimal consumed = directConsumed.add(custodyConsumed);
                    BigDecimal withdrawn = rs.getBigDecimal("retirada");
                    BigDecimal pendingCustody = rs.getBigDecimal("custodia_pendiente");
                    String state = rs.getString("estado");
                    BigDecimal unwithdrawn = quantity.subtract(withdrawn).subtract(directConsumed).max(BigDecimal.ZERO);
                    BigDecimal pendingReserved = "activa".equalsIgnoreCase(state)
                            ? unwithdrawn : BigDecimal.ZERO.setScale(4);
                    BigDecimal released = "liberada".equalsIgnoreCase(state)
                            ? unwithdrawn : BigDecimal.ZERO.setScale(4);
                    return new ReservationSummary(rs.getObject("id", UUID.class),
                            rs.getObject("producto_id", UUID.class), rs.getObject("deposito_id", UUID.class),
                            rs.getObject("orden_id", UUID.class), rs.getObject("intervencion_id", UUID.class),
                            quantity, consumed, withdrawn, pendingCustody, rs.getBigDecimal("devuelta"),
                            rs.getBigDecimal("cuarentena"), pendingReserved, released, state,
                            rs.getString("idempotencia"));
                }, orderId);
    }

    @Transactional
    public Reservation reserve(SessionUser actor, ReserveCommand command) {
        validateQuantity(command == null ? null : command.quantity());
        if (command.orderId() == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La reserva debe estar vinculada a una orden");
        String key = normalizeKey(command.idempotencyKey());
        UUID branchId = requireWarehouse(command.productId(), command.warehouseId());
        auth.requirePermission(actor, "inventario.reservar", branchId);
        ensureOrderBranch(command.orderId(), branchId);
        lockIdempotencyKey(key);
        lockInventoryPosition(command.productId(), command.warehouseId());

        List<Reservation> existing = findReservationByKey(key);
        if (!existing.isEmpty()) {
            Reservation prior = existing.get(0);
            if (!prior.productId().equals(command.productId()) || !prior.warehouseId().equals(command.warehouseId())
                    || !prior.orderId().equals(command.orderId()) || !java.util.Objects.equals(prior.interventionId(), command.interventionId()) || prior.quantity().compareTo(command.quantity()) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave de idempotencia ya fue usada con otros datos");
            }
            return prior;
        }

        if (command.interventionId() != null) ensureInterventionOrder(command.interventionId(), command.orderId());
        Stock stock = loadStock(command.productId(), command.warehouseId(), true);
        if (stock.available().compareTo(command.quantity()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Stock disponible insuficiente");
        }
        BigDecimal reserved = stock.reserved().add(command.quantity());
        BigDecimal available = stock.available().subtract(command.quantity());
        updateStock(command.productId(), command.warehouseId(), stock.physical(), reserved,
                stock.blocked(), available, stock.version());

        UUID reservationId = UUID.randomUUID();
        UUID locationId = findActiveLocationId(command.productId(), command.warehouseId());
        if (locationId == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El repuesto no tiene un compartimiento activo de almacenamiento asignado en este depósito");
        }
        updateLocationBalance(locationId, BigDecimal.ZERO, command.quantity(),
                BigDecimal.ZERO, command.quantity().negate());
        Instant now = Instant.now();
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_reservas
                        (id, producto_id, deposito_id, ubicacion_id, cantidad, orden_id, intervencion_id, estado,
                         reservada_por, reservada_en, vence_en, idempotencia)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'activa', ?, ?, ?, ?)
                    """, reservationId, command.productId(), command.warehouseId(), locationId, command.quantity(),
                    command.orderId(), command.interventionId(), actor.userId(), Timestamp.from(now),
                    command.expiresAt() == null ? null : Timestamp.from(command.expiresAt()), key);
        } catch (DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La reserva ya fue registrada con esa clave");
        }
        audit(actor.userId(), "STOCK_RESERVADO", reservationId);
        return new Reservation(reservationId, command.productId(), command.warehouseId(),
                command.orderId(), command.interventionId(), command.quantity(), "activa", key);
    }

    @Transactional
    public CustodySummary withdrawReservation(SessionUser actor, UUID reservationId,
                                                WithdrawalCommand command) {
        validateQuantity(command == null ? null : command.quantity());
        if (reservationId == null || command == null || command.interventionId() == null
                || blank(command.idempotencyKey()) || blank(command.reason())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Reserva, intervención, cantidad, motivo y clave de idempotencia son obligatorios");
        }
        String key = normalizeKey(command.idempotencyKey());
        ReservationRow reservation = loadReservationForUpdate(reservationId);
        if (reservation.orderId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El retiro físico debe estar vinculado a una orden de reparación");
        }
        UUID branchId = requireWarehouse(reservation.productId(), reservation.warehouseId());
        auth.requirePermission(actor, "inventario.consumir", branchId);
        ensureOrderBranch(reservation.orderId(), branchId);
        lockSparePartNeedForReservation(reservationId);
        if (loadSparePartNeedForReservation(reservationId) == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La reserva no está vinculada a un requerimiento de repuestos de la orden; regularizá el requerimiento antes del retiro");
        }
        lockIdempotencyKey(key);

        List<UUID> priorIds = jdbc.query("""
                SELECT id FROM dimension_tech.inventario_custodias WHERE idempotencia = ?
                """, (rs, n) -> rs.getObject(1, UUID.class), key);
        if (!priorIds.isEmpty()) {
            CustodyRow prior = loadCustodyForUpdate(priorIds.get(0));
            if (!prior.reservationId().equals(reservationId)
                    || prior.quantityWithdrawn().compareTo(command.quantity()) != 0
                    || !prior.interventionId().equals(command.interventionId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La clave de idempotencia ya fue utilizada con otros datos");
            }
            return custodySummary(prior.id());
        }

        if (!"activa".equalsIgnoreCase(reservation.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se puede retirar una reserva activa");
        }
        ensureCount("""
                SELECT count(*) FROM dimension_tech.orden_intervenciones
                 WHERE id = ? AND orden_id = ?
                   AND upper(estado) NOT IN ('COMPLETADA', 'CANCELADA')
                """, command.interventionId(), reservation.orderId(),
                "La intervención no pertenece a la orden o ya está finalizada");
        if (reservation.interventionId() != null
                && !reservation.interventionId().equals(command.interventionId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La intervención no coincide con la asignación original de la reserva");
        }

        BigDecimal alreadyWithdrawn = withdrawnReservationQuantity(reservationId);
        BigDecimal remainingReserved = reservation.quantity().subtract(alreadyWithdrawn)
                .subtract(legacyConsumedReservationQuantity(reservationId));
        if (command.quantity().compareTo(remainingReserved) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El retiro supera la cantidad todavía reservada y no retirada");
        }
        if (reservation.locationId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La reserva no tiene compartimiento de almacenamiento asignado");
        }
        ensureCount("""
                SELECT count(*) FROM dimension_tech.inventario_ubicaciones
                 WHERE id = ? AND producto_id = ? AND deposito_id = ?
                   AND estado = 'ACTIVA' AND zona = 'ALMACENAMIENTO'
                """, reservation.locationId(), reservation.productId(), reservation.warehouseId(),
                "El compartimiento de origen no está activo en almacenamiento");

        lockInventoryPosition(reservation.productId(), reservation.warehouseId());
        Stock stock = loadStock(reservation.productId(), reservation.warehouseId(), true);
        if (stock.physical().compareTo(command.quantity()) < 0
                || stock.reserved().compareTo(command.quantity()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El saldo físico reservado no alcanza para registrar el retiro");
        }

        Instant now = Instant.now();
        UUID custodyId = UUID.randomUUID();
        updateStock(reservation.productId(), reservation.warehouseId(),
                stock.physical().subtract(command.quantity()),
                stock.reserved().subtract(command.quantity()), stock.blocked(),
                stock.available(), stock.version());
        updateLocationBalance(reservation.locationId(), command.quantity().negate(),
                command.quantity().negate(), BigDecimal.ZERO, BigDecimal.ZERO);

        jdbc.update("""
                INSERT INTO dimension_tech.inventario_custodias
                    (id, reserva_id, orden_id, intervencion_id, producto_id, deposito_id,
                     ubicacion_origen_id, cantidad_retirada, cantidad_pendiente,
                     cantidad_consumida, cantidad_devuelta, cantidad_cuarentena,
                     estado, idempotencia, motivo_retiro, retirado_por, retirado_en, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, 0, 'PENDIENTE', ?, ?, ?, ?, 0)
                """, custodyId, reservationId, reservation.orderId(), command.interventionId(),
                reservation.productId(), reservation.warehouseId(), reservation.locationId(),
                command.quantity(), command.quantity(), key, command.reason().trim(),
                actor.userId(), Timestamp.from(now));

        UUID movementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_movimientos
                    (id, producto_id, deposito_id, ubicacion_id, custodia_id,
                     tipo_movimiento, cantidad, sentido, orden_id, intervencion_id,
                     motivo_ajuste, referencia, confirmado_por, confirmado_en, idempotencia)
                VALUES (?, ?, ?, ?, ?, 'retiro_taller', ?, 'salida', ?, ?, ?, ?, ?, ?, ?)
                """, movementId, reservation.productId(), reservation.warehouseId(),
                reservation.locationId(), custodyId, command.quantity(), reservation.orderId(),
                command.interventionId(), command.reason().trim(), custodyId.toString(),
                actor.userId(), Timestamp.from(now), key);

        if (reservation.interventionId() == null) {
            jdbc.update("""
                    UPDATE dimension_tech.inventario_reservas
                       SET intervencion_id = ?
                     WHERE id = ? AND intervencion_id IS NULL
                    """, command.interventionId(), reservationId);
        }
        updateSparePartNeedAfterWithdrawal(reservationId, command.quantity(), actor.userId(),
                command.interventionId());
        audit(actor.userId(), "REPUESTO_RETIRADO_A_CUSTODIA", custodyId);
        return custodySummary(custodyId);
    }

    @Transactional
    public CustodySummary resolveCustody(SessionUser actor, UUID custodyId,
                                          CustodyResolutionCommand command) {
        validateQuantity(command == null ? null : command.quantity());
        if (custodyId == null || command == null || blank(command.action())
                || blank(command.reason()) || blank(command.idempotencyKey())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Custodia, acción, cantidad, motivo y clave de idempotencia son obligatorios");
        }
        String action = command.action().trim().toUpperCase(java.util.Locale.ROOT);
        if (!List.of("CONSUMIR", "DEVOLVER", "CUARENTENA").contains(action)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La acción debe ser CONSUMIR, DEVOLVER o CUARENTENA");
        }
        String key = normalizeKey(command.idempotencyKey());
        UUID reservationId = jdbc.query("""
                SELECT reserva_id FROM dimension_tech.inventario_custodias WHERE id = ?
                """, (rs, n) -> rs.getObject(1, UUID.class), custodyId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Custodia no encontrada"));
        ReservationRow reservation = loadReservationForUpdate(reservationId);
        UUID branchId = requireWarehouse(reservation.productId(), reservation.warehouseId());
        auth.requirePermission(actor, "inventario.consumir", branchId);
        lockSparePartNeedForReservation(reservationId);
        lockIdempotencyKey(key);

        List<UUID> priorMovements = jdbc.query("""
                SELECT id FROM dimension_tech.inventario_movimientos WHERE idempotencia = ?
                """, (rs, n) -> rs.getObject(1, UUID.class), key);
        if (!priorMovements.isEmpty()) {
            Integer same = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.inventario_movimientos
                     WHERE idempotencia = ? AND custodia_id = ? AND tipo_movimiento = ?
                       AND cantidad = ?
                    """, Integer.class, key, custodyId, custodyMovementType(action), command.quantity());
            if (same == null || same == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La clave de idempotencia ya fue utilizada con otra resolución");
            }
            return custodySummary(custodyId);
        }

        lockInventoryPosition(reservation.productId(), reservation.warehouseId());
        CustodyRow custody = loadCustodyForUpdate(custodyId);
        if (!custody.reservationId().equals(reservationId)
                || custody.pendingQuantity().compareTo(command.quantity()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cantidad supera el saldo pendiente de esta custodia");
        }
        Stock stock = loadStock(custody.productId(), custody.warehouseId(), true);
        UUID movementLocationId;
        UUID inventoryReturnId = null;
        String movementType = custodyMovementType(action);
        String movementDirection;
        Instant now = Instant.now();

        if ("CONSUMIR".equals(action)) {
            movementLocationId = custody.originLocationId();
            movementDirection = "consumo";
            updateSparePartNeedAfterCustodyConsumption(reservationId, command.quantity(), actor.userId());
        } else if ("DEVOLVER".equals(action)) {
            movementLocationId = custody.originLocationId();
            ensureCount("""
                    SELECT count(*) FROM dimension_tech.inventario_ubicaciones
                     WHERE id = ? AND producto_id = ? AND deposito_id = ?
                       AND estado = 'ACTIVA' AND zona = 'ALMACENAMIENTO'
                    """, movementLocationId, custody.productId(), custody.warehouseId(),
                    "El compartimiento original ya no está activo en almacenamiento");
            updateStock(custody.productId(), custody.warehouseId(),
                    stock.physical().add(command.quantity()), stock.reserved(), stock.blocked(),
                    stock.available().add(command.quantity()), stock.version());
            updateLocationBalance(movementLocationId, command.quantity(), BigDecimal.ZERO,
                    BigDecimal.ZERO, command.quantity());
            movementDirection = "entrada";
            updateSparePartNeedAfterCustodyReturn(reservationId, command.quantity(),
                    actor.userId(), command.reason().trim());
        } else {
            movementLocationId = ensureInventoryLocation(actor.userId(), custody.productId(),
                    custody.warehouseId(), "CUARENTENA");
            updateStock(custody.productId(), custody.warehouseId(),
                    stock.physical().add(command.quantity()), stock.reserved(),
                    stock.blocked().add(command.quantity()), stock.available(), stock.version());
            updateLocationBalance(movementLocationId, command.quantity(), BigDecimal.ZERO,
                    command.quantity(), BigDecimal.ZERO);
            inventoryReturnId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_devoluciones
                        (id, tipo_devolucion, venta_detalle_id, recepcion_compra_detalle_id,
                         producto_id, cantidad, motivo, estado, resolucion,
                         deposito_cuarentena_id, ubicacion_cuarentena_id, creado_por, creado_en)
                    VALUES (?, 'taller', NULL, NULL, ?, ?, ?, 'cuarentena', NULL, ?, ?, ?, ?)
                    """, inventoryReturnId, custody.productId(), command.quantity(),
                    command.reason().trim(), custody.warehouseId(), movementLocationId,
                    actor.userId(), Timestamp.from(now));
            movementDirection = "entrada";
            updateSparePartNeedAfterCustodyDefect(actor, reservationId, custody.warehouseId(),
                    custody.interventionId(), custodyId, command.quantity(), command.reason().trim(), key);
        }

        BigDecimal pending = custody.pendingQuantity().subtract(command.quantity());
        BigDecimal consumed = custody.consumedQuantity();
        BigDecimal returned = custody.returnedQuantity();
        BigDecimal quarantined = custody.quarantineQuantity();
        if ("CONSUMIR".equals(action)) consumed = consumed.add(command.quantity());
        else if ("DEVOLVER".equals(action)) returned = returned.add(command.quantity());
        else quarantined = quarantined.add(command.quantity());
        String nextState = pending.signum() == 0 ? "RESUELTA" : "PENDIENTE";
        jdbc.update("""
                UPDATE dimension_tech.inventario_custodias
                   SET cantidad_pendiente = ?, cantidad_consumida = ?, cantidad_devuelta = ?,
                       cantidad_cuarentena = ?, estado = ?, resuelto_en = ?,
                       version = version + 1
                 WHERE id = ? AND version = ?
                """, pending, consumed, returned, quarantined, nextState,
                pending.signum() == 0 ? Timestamp.from(now) : null, custodyId, custody.version());

        UUID movementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_movimientos
                    (id, producto_id, deposito_id, ubicacion_id, custodia_id, inventario_devolucion_id,
                     tipo_movimiento, cantidad, sentido, orden_id, intervencion_id,
                     motivo_ajuste, referencia, confirmado_por, confirmado_en, idempotencia)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, movementId, custody.productId(), custody.warehouseId(), movementLocationId,
                custodyId, inventoryReturnId, movementType, command.quantity(), movementDirection,
                custody.orderId(), custody.interventionId(), command.reason().trim(),
                custodyId.toString(), actor.userId(), Timestamp.from(now), key);
        if (inventoryReturnId != null) {
            jdbc.update("""
                    UPDATE dimension_tech.inventario_devoluciones
                       SET movimiento_stock_id = ?
                     WHERE id = ?
                    """, movementId, inventoryReturnId);
        }

        updateReservationTerminalState(reservationId, actor.userId());
        audit(actor.userId(), "CUSTODIA_REPUESTO_RESUELTA_" + action, custodyId);
        return custodySummary(custodyId);
    }

    @Transactional(readOnly = true)
    public List<CustodySummary> custodiesForOrder(SessionUser actor, UUID orderId) {
        List<UUID> branches = jdbc.query("""
                SELECT sucursal_id FROM dimension_tech.ordenes WHERE id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), orderId);
        if (branches.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada");
        auth.requirePermission(actor, "inventario.ver", branches.get(0));
        return jdbc.query("""
                SELECT c.id, c.reserva_id, c.orden_id, c.intervencion_id, c.producto_id,
                       p.sku, p.nombre AS product_name, c.deposito_id, c.ubicacion_origen_id,
                       c.cantidad_retirada, c.cantidad_pendiente, c.cantidad_consumida,
                       c.cantidad_devuelta, c.cantidad_cuarentena, c.estado,
                       c.retirado_por, c.retirado_en, c.motivo_retiro
                  FROM dimension_tech.inventario_custodias c
                  JOIN dimension_tech.productos p ON p.id = c.producto_id
                 WHERE c.orden_id = ?
                 ORDER BY c.retirado_en, c.id
                """, (rs, n) -> mapCustodySummary(rs), orderId);
    }

    private CustodySummary custodySummary(UUID custodyId) {
        return jdbc.query("""
                SELECT c.id, c.reserva_id, c.orden_id, c.intervencion_id, c.producto_id,
                       p.sku, p.nombre AS product_name, c.deposito_id, c.ubicacion_origen_id,
                       c.cantidad_retirada, c.cantidad_pendiente, c.cantidad_consumida,
                       c.cantidad_devuelta, c.cantidad_cuarentena, c.estado,
                       c.retirado_por, c.retirado_en, c.motivo_retiro
                  FROM dimension_tech.inventario_custodias c
                  JOIN dimension_tech.productos p ON p.id = c.producto_id
                 WHERE c.id = ?
                """, (rs, n) -> mapCustodySummary(rs), custodyId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "Custodia no encontrada"));
    }

    private CustodySummary mapCustodySummary(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new CustodySummary(rs.getObject("id", UUID.class),
                rs.getObject("reserva_id", UUID.class), rs.getObject("orden_id", UUID.class),
                rs.getObject("intervencion_id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getString("sku"), rs.getString("product_name"),
                rs.getObject("deposito_id", UUID.class), rs.getObject("ubicacion_origen_id", UUID.class),
                rs.getBigDecimal("cantidad_retirada"), rs.getBigDecimal("cantidad_pendiente"),
                rs.getBigDecimal("cantidad_consumida"), rs.getBigDecimal("cantidad_devuelta"),
                rs.getBigDecimal("cantidad_cuarentena"), rs.getString("estado"),
                rs.getObject("retirado_por", UUID.class), rs.getTimestamp("retirado_en").toInstant(),
                rs.getString("motivo_retiro"));
    }

    private CustodyRow loadCustodyForUpdate(UUID custodyId) {
        List<CustodyRow> rows = jdbc.query("""
                SELECT id, reserva_id, orden_id, intervencion_id, producto_id, deposito_id,
                       ubicacion_origen_id, cantidad_retirada, cantidad_pendiente,
                       cantidad_consumida, cantidad_devuelta, cantidad_cuarentena,
                       estado, version
                  FROM dimension_tech.inventario_custodias
                 WHERE id = ? FOR UPDATE
                """, (rs, n) -> new CustodyRow(rs.getObject("id", UUID.class),
                rs.getObject("reserva_id", UUID.class), rs.getObject("orden_id", UUID.class),
                rs.getObject("intervencion_id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getObject("deposito_id", UUID.class), rs.getObject("ubicacion_origen_id", UUID.class),
                rs.getBigDecimal("cantidad_retirada"), rs.getBigDecimal("cantidad_pendiente"),
                rs.getBigDecimal("cantidad_consumida"), rs.getBigDecimal("cantidad_devuelta"),
                rs.getBigDecimal("cantidad_cuarentena"), rs.getString("estado"), rs.getLong("version")), custodyId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Custodia no encontrada");
        return rows.get(0);
    }

    private String custodyMovementType(String action) {
        return switch (action) {
            case "CONSUMIR" -> "consumo_custodia";
            case "DEVOLVER" -> "devolucion_taller";
            case "CUARENTENA" -> "cuarentena_taller";
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Acción de custodia inválida");
        };
    }

    @Transactional
    public Movement consumeReservation(SessionUser actor, UUID reservationId,
                                        BigDecimal quantity, String idempotencyKey) {
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El consumo directo está cerrado: primero debe registrarse el retiro físico al taller y luego resolverse desde la custodia");
    }

    @Transactional
    public void releaseReservation(SessionUser actor, UUID reservationId, String reason) {
        ReservationRow reservation = loadReservationForUpdate(reservationId);
        UUID branchId = requireWarehouse(reservation.productId(), reservation.warehouseId());
        auth.requirePermission(actor, "inventario.liberar", branchId);
        if ("liberada".equalsIgnoreCase(reservation.state())) return;
        lockSparePartNeedForReservation(reservationId);
        if (!"activa".equalsIgnoreCase(reservation.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se puede liberar una reserva activa");
        }
        if (blank(reason)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El motivo de liberación es obligatorio");
        }

        BigDecimal withdrawn = withdrawnReservationQuantity(reservationId);
        BigDecimal remaining = reservation.quantity().subtract(withdrawn)
                .subtract(legacyConsumedReservationQuantity(reservationId));
        if (remaining.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cantidad retirada y consumida supera el total de la reserva; requiere conciliación");
        }
        if (remaining.signum() == 0) {
            if (pendingCustodyReservationQuantity(reservationId).signum() > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La reserva no tiene saldo sin retirar; todavía hay unidades pendientes de resolución en custodia");
            }
            updateReservationTerminalState(reservationId, actor.userId());
            return;
        }
        lockInventoryPosition(reservation.productId(), reservation.warehouseId());
        Stock stock = loadStock(reservation.productId(), reservation.warehouseId(), true);
        if (stock.reserved().compareTo(remaining) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cantidad reservada no coincide con el remanente de la reserva");
        }
        BigDecimal reserved = stock.reserved().subtract(remaining);
        BigDecimal available = stock.physical().subtract(reserved).subtract(stock.blocked());
        updateStock(reservation.productId(), reservation.warehouseId(), stock.physical(), reserved,
                stock.blocked(), available, stock.version());
        if (reservation.locationId() != null) {
            updateLocationBalance(reservation.locationId(), BigDecimal.ZERO, remaining.negate(),
                    BigDecimal.ZERO, remaining);
        }
        jdbc.update("""
                UPDATE dimension_tech.inventario_reservas
                   SET estado = 'liberada', liberada_en = now(), motivo_liberacion = ?
                 WHERE id = ?
                """, reason.trim(), reservationId);
        updateSparePartNeedAfterRelease(reservationId, remaining, actor.userId(), reason.trim());
        audit(actor.userId(), "STOCK_LIBERADO", reservationId);
    }

    @Transactional
    public Movement adjust(SessionUser actor, AdjustmentCommand command) {
        validateQuantity(command == null ? null : command.quantity());
        if (!"entrada".equals(command.direction()) && !"salida".equals(command.direction())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El sentido debe ser entrada o salida");
        }
        if (blank(command.reason())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El motivo del ajuste es obligatorio");
        String key = normalizeKey(command.idempotencyKey());
        UUID branchId = requireWarehouse(command.productId(), command.warehouseId());
        auth.requirePermission(actor, "inventario.ajustar", branchId);
        lockIdempotencyKey(key);

        List<Movement> prior = findMovementByKey(key);
        if (!prior.isEmpty()) {
            Movement movement = prior.get(0);
            if (!movement.productId().equals(command.productId())
                    || !movement.warehouseId().equals(command.warehouseId())
                    || movement.quantity().compareTo(command.quantity()) != 0
                    || !movement.direction().equals(command.direction())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave de idempotencia ya fue usada con otros datos");
            }
            return movement;
        }

        lockInventoryPosition(command.productId(), command.warehouseId());
        ensureStockRow(command.productId(), command.warehouseId());
        Stock stock = loadStock(command.productId(), command.warehouseId(), true);
        BigDecimal physical;
        BigDecimal available;
        if ("entrada".equals(command.direction())) {
            physical = stock.physical().add(command.quantity());
            available = stock.available().add(command.quantity());
        } else {
            if (stock.available().compareTo(command.quantity()) < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "No se puede ajustar una salida superior al stock disponible");
            }
            physical = stock.physical().subtract(command.quantity());
            available = stock.available().subtract(command.quantity());
        }
        updateStock(command.productId(), command.warehouseId(), physical, stock.reserved(),
                stock.blocked(), available, stock.version());
        UUID storageLocationId = findActiveLocationId(command.productId(), command.warehouseId(), "ALMACENAMIENTO");
        if (storageLocationId != null) {
            BigDecimal delta = "entrada".equals(command.direction()) ? command.quantity() : command.quantity().negate();
            updateLocationBalance(storageLocationId, delta, BigDecimal.ZERO, BigDecimal.ZERO, delta);
        }
        Cost cost = loadProductCost(command.productId());
        UUID movementId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_movimientos
                    (id, producto_id, deposito_id, ubicacion_id, tipo_movimiento, cantidad, sentido,
                     costo_unitario_snapshot, moneda_costo, motivo_ajuste, confirmado_por,
                     confirmado_en, idempotencia)
                VALUES (?, ?, ?, ?, 'ajuste', ?, ?, ?, ?, ?, ?, ?, ?)
                """, movementId, command.productId(), command.warehouseId(), storageLocationId, command.quantity(),
                command.direction(), cost.amount(), cost.currency(), command.reason().trim(),
                actor.userId(), Timestamp.from(now), key);
        audit(actor.userId(), "STOCK_AJUSTADO", movementId);
        return new Movement(movementId, command.productId(), command.warehouseId(),
                null, null, command.quantity(), command.direction(), key);
    }

    @Transactional(readOnly = true)
    public List<SupplierReceiptOriginOption> supplierReceiptOrigins(SessionUser actor, UUID branchId) {
        auth.requirePermission(actor, "inventario.ver", branchId);
        return jdbc.query("""
                SELECT rd.id AS receipt_detail_id, od.producto_id, p.sku, p.nombre,
                       oc.proveedor_id, pr.codigo_proveedor, oc.sucursal_id,
                       r.numero_recepcion, rd.cantidad_aceptada,
                       COALESCE((SELECT sum(d.cantidad)
                                   FROM dimension_tech.inventario_devoluciones d
                                  WHERE d.tipo_devolucion = 'proveedor'
                                    AND d.recepcion_compra_detalle_id = rd.id
                                    AND d.estado IN ('cuarentena', 'evaluacion', 'aprobada', 'resuelta')), 0) AS committed_quantity
                  FROM dimension_tech.compras_recepciones_detalles rd
                  JOIN dimension_tech.compras_recepciones r ON r.id = rd.recepcion_id
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = r.orden_compra_id
                  JOIN dimension_tech.ordenes_compra_detalles od ON od.id = rd.orden_compra_detalle_id
                  JOIN dimension_tech.productos p ON p.id = od.producto_id
                  JOIN dimension_tech.proveedores pr ON pr.id = oc.proveedor_id
                 WHERE oc.sucursal_id = ? AND upper(r.estado) = 'CONFIRMADA'
                   AND rd.cantidad_aceptada > 0
                 ORDER BY r.recibida_en DESC, r.numero_recepcion, p.nombre
                 LIMIT 500
                """, (rs, row) -> {
                    BigDecimal accepted = rs.getBigDecimal("cantidad_aceptada");
                    BigDecimal committed = rs.getBigDecimal("committed_quantity");
                    BigDecimal remaining = accepted.subtract(committed);
                    return new SupplierReceiptOriginOption(
                            rs.getObject("receipt_detail_id", UUID.class),
                            rs.getObject("producto_id", UUID.class), rs.getString("sku"),
                            rs.getString("nombre"), rs.getObject("proveedor_id", UUID.class),
                            rs.getString("codigo_proveedor"), rs.getObject("sucursal_id", UUID.class),
                            rs.getString("numero_recepcion"), accepted, committed, remaining);
                }, branchId).stream().filter(item -> item.remainingQuantity().signum() > 0).toList();
    }

    @Transactional
    public QuarantineItem linkWorkshopQuarantineToSupplierReceipt(SessionUser actor, UUID returnId,
                                                                   LinkWorkshopQuarantineCommand command) {
        auth.requireAdministrator(actor);
        if (returnId == null || command == null || command.receiptDetailId() == null
                || blank(command.reason()) || command.reason().trim().length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Unidad en cuarentena, renglón de recepción y motivo de vinculación son obligatorios");
        }
        // Lock the receipt first, matching the supplier-return workflow lock order.
        SupplierReceiptOriginOption receipt = jdbc.query("""
                SELECT rd.id AS receipt_detail_id, od.producto_id, p.sku, p.nombre,
                       oc.proveedor_id, pr.codigo_proveedor, oc.sucursal_id,
                       r.numero_recepcion, rd.cantidad_aceptada
                  FROM dimension_tech.compras_recepciones_detalles rd
                  JOIN dimension_tech.compras_recepciones r ON r.id = rd.recepcion_id
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = r.orden_compra_id
                  JOIN dimension_tech.ordenes_compra_detalles od ON od.id = rd.orden_compra_detalle_id
                  JOIN dimension_tech.productos p ON p.id = od.producto_id
                  JOIN dimension_tech.proveedores pr ON pr.id = oc.proveedor_id
                 WHERE rd.id = ?
                 FOR UPDATE OF rd, r, oc, od
                """, (rs, n) -> new SupplierReceiptOriginOption(
                rs.getObject("receipt_detail_id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getString("sku"), rs.getString("nombre"), rs.getObject("proveedor_id", UUID.class),
                rs.getString("codigo_proveedor"), rs.getObject("sucursal_id", UUID.class),
                rs.getString("numero_recepcion"), rs.getBigDecimal("cantidad_aceptada"),
                BigDecimal.ZERO, BigDecimal.ZERO), command.receiptDetailId()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Renglón de recepción de proveedor no encontrado"));
        String receiptState = jdbc.queryForObject("""
                SELECT upper(estado) FROM dimension_tech.compras_recepciones
                 WHERE id = (SELECT recepcion_id FROM dimension_tech.compras_recepciones_detalles WHERE id = ?)
                """, String.class, command.receiptDetailId());
        if (!"CONFIRMADA".equals(receiptState)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Solo se puede vincular a una recepción de proveedor confirmada");
        }
        lockIdempotencyKey("workshop-quarantine-link:" + returnId + ":" + command.receiptDetailId());

        SupplierWorkshopQuarantineRow item = jdbc.query("""
                SELECT d.id, d.producto_id, d.cantidad, d.estado, d.tipo_devolucion,
                       d.recepcion_compra_detalle_id, d.deposito_cuarentena_id,
                       d.ubicacion_cuarentena_id, q.sucursal_id
                  FROM dimension_tech.inventario_devoluciones d
                  JOIN dimension_tech.depositos q ON q.id = d.deposito_cuarentena_id
                 WHERE d.id = ?
                 FOR UPDATE OF d
                """, (rs, n) -> new SupplierWorkshopQuarantineRow(
                rs.getObject("id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getBigDecimal("cantidad"), rs.getString("estado"), rs.getString("tipo_devolucion"),
                rs.getObject("recepcion_compra_detalle_id", UUID.class),
                rs.getObject("deposito_cuarentena_id", UUID.class),
                rs.getObject("ubicacion_cuarentena_id", UUID.class),
                rs.getObject("sucursal_id", UUID.class)), returnId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Unidad en cuarentena no encontrada"));
        auth.requirePermission(actor, "inventario.ver", item.branchId());
        if ("proveedor".equalsIgnoreCase(item.returnType())
                && "cuarentena".equalsIgnoreCase(item.state()) && item.locationId() != null) {
            List<UUID> linkedReceiptIds = jdbc.query("""
                    SELECT recepcion_compra_detalle_id
                      FROM dimension_tech.inventario_devoluciones
                     WHERE id = ? AND nota_vinculacion_proveedor = ?
                    """, (rs, n) -> rs.getObject(1, UUID.class), returnId, command.reason().trim());
            if (!linkedReceiptIds.isEmpty()
                    && command.receiptDetailId().equals(linkedReceiptIds.get(0))) {
                return quarantine(actor, item.branchId()).stream()
                        .filter(row -> row.id().equals(returnId)).findFirst()
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                                "La unidad vinculada no aparece en la cuarentena de la sucursal"));
            }
        }
        if (!"taller".equalsIgnoreCase(item.returnType())
                || !"cuarentena".equalsIgnoreCase(item.state()) || item.locationId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Solo se puede vincular una unidad defectuosa de taller que siga en cuarentena");
        }
        if (!receipt.productId().equals(item.productId()) || !receipt.branchId().equals(item.branchId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La recepción debe corresponder al mismo producto y sucursal de la unidad en cuarentena");
        }

        BigDecimal committed = jdbc.queryForObject("""
                SELECT COALESCE(sum(d.cantidad), 0)
                  FROM dimension_tech.inventario_devoluciones d
                 WHERE d.tipo_devolucion = 'proveedor'
                   AND d.recepcion_compra_detalle_id = ?
                   AND d.estado IN ('cuarentena', 'evaluacion', 'aprobada', 'resuelta')
                """, BigDecimal.class, command.receiptDetailId());
        BigDecimal remaining = receipt.acceptedQuantity().subtract(committed == null ? BigDecimal.ZERO : committed);
        if (item.quantity().compareTo(remaining) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cantidad de esta unidad supera el saldo todavía reclamable de la recepción seleccionada");
        }
        int updated = jdbc.update("""
                UPDATE dimension_tech.inventario_devoluciones
                   SET tipo_devolucion = 'proveedor', recepcion_compra_detalle_id = ?,
                       nota_vinculacion_proveedor = ?
                 WHERE id = ? AND tipo_devolucion = 'taller' AND estado = 'cuarentena'
                """, command.receiptDetailId(), command.reason().trim(), returnId);
        if (updated != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La unidad cambió mientras se vinculaba con la recepción del proveedor");
        }
        audit(actor.userId(), "CUARENTENA_TALLER_VINCULADA_A_PROVEEDOR", returnId);
        return quarantine(actor, item.branchId()).stream().filter(row -> row.id().equals(returnId)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "La unidad vinculada no aparece en la cuarentena de la sucursal"));
    }

    @Transactional
    public QuarantineItem quarantineSupplierStock(SessionUser actor, SupplierQuarantineCommand command) {
        auth.requireAdministrator(actor);
        validateQuantity(command == null ? null : command.quantity());
        if (command.receiptDetailId() == null || command.warehouseId() == null || blank(command.reason())
                || command.reason().trim().length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Recepción de origen, depósito, cantidad y motivo son obligatorios");
        }
        String key = normalizeKey(command.idempotencyKey());
        UUID branchId = requireWarehouse(command.productId(), command.warehouseId());
        lockIdempotencyKey("supplier-quarantine-" + key);
        List<SupplierQuarantineReplay> replay = jdbc.query("""
                SELECT d.id, d.producto_id, d.cantidad, d.motivo,
                       d.recepcion_compra_detalle_id, m.deposito_id
                  FROM dimension_tech.inventario_devoluciones d
                  JOIN dimension_tech.inventario_movimientos m ON m.id = d.movimiento_stock_id
                 WHERE m.idempotencia = ?
                """, (rs, row) -> new SupplierQuarantineReplay(
                rs.getObject("id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getBigDecimal("cantidad"), rs.getString("motivo"),
                rs.getObject("recepcion_compra_detalle_id", UUID.class),
                rs.getObject("deposito_id", UUID.class)), "supplier-quarantine-" + key);
        if (!replay.isEmpty()) {
            SupplierQuarantineReplay prior = replay.get(0);
            if (!prior.productId().equals(command.productId())
                    || !prior.receiptDetailId().equals(command.receiptDetailId())
                    || !prior.sourceWarehouseId().equals(command.warehouseId())
                    || prior.quantity().compareTo(command.quantity()) != 0
                    || !prior.reason().equals(command.reason().trim())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La clave de idempotencia ya fue utilizada con otros datos");
            }
            return jdbc.query("""
                    SELECT d.id, d.tipo_devolucion, d.producto_id, p.sku, p.nombre, d.cantidad, d.motivo,
                           d.estado, d.creado_en, d.deposito_cuarentena_id, d.observaciones_evaluacion
                      FROM dimension_tech.inventario_devoluciones d
                      JOIN dimension_tech.productos p ON p.id = d.producto_id
                     WHERE d.id = ?
                    """, (rs, row) -> new QuarantineItem(rs.getObject("id", UUID.class), rs.getString("tipo_devolucion"),
                    rs.getObject("producto_id", UUID.class), rs.getString("sku"), rs.getString("nombre"),
                    rs.getBigDecimal("cantidad"), rs.getString("motivo"), rs.getString("estado"),
                    rs.getTimestamp("creado_en").toInstant(),
                    rs.getObject("deposito_cuarentena_id", UUID.class),
                    rs.getString("observaciones_evaluacion")), prior.id()).get(0);
        }

        SupplierReceiptOrigin origin = jdbc.query("""
                SELECT rd.id, od.producto_id, rd.cantidad_aceptada, r.id AS recepcion_id,
                       r.estado, oc.sucursal_id
                  FROM dimension_tech.compras_recepciones_detalles rd
                  JOIN dimension_tech.compras_recepciones r ON r.id = rd.recepcion_id
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = r.orden_compra_id
                  JOIN dimension_tech.ordenes_compra_detalles od ON od.id = rd.orden_compra_detalle_id
                 WHERE rd.id = ? AND od.producto_id = ?
                 FOR UPDATE OF rd, r
                """, (rs, row) -> new SupplierReceiptOrigin(
                rs.getObject("id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getBigDecimal("cantidad_aceptada"), rs.getObject("recepcion_id", UUID.class),
                rs.getString("estado"), rs.getObject("sucursal_id", UUID.class)),
                command.receiptDetailId(), command.productId()).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "El producto no corresponde al renglón de recepción seleccionado"));
        if (!"CONFIRMADA".equalsIgnoreCase(origin.state()) || !branchId.equals(origin.branchId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La recepción debe estar confirmada y pertenecer a la sucursal del depósito");
        }
        BigDecimal alreadyQuarantinedOrReturned = jdbc.queryForObject("""
                SELECT COALESCE(sum(cantidad), 0)
                  FROM dimension_tech.inventario_devoluciones
                 WHERE tipo_devolucion = 'proveedor'
                   AND recepcion_compra_detalle_id = ?
                   AND estado IN ('cuarentena', 'evaluacion', 'aprobada', 'resuelta')
                """, BigDecimal.class, command.receiptDetailId());
        if (origin.acceptedQuantity().subtract(alreadyQuarantinedOrReturned)
                .compareTo(command.quantity()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cantidad supera las unidades aceptadas de esa recepción que todavía pueden devolverse");
        }

        UUID quarantineWarehouseId = command.warehouseId();
        lockInventoryPosition(command.productId(), command.warehouseId());
        Stock source = loadStock(command.productId(), command.warehouseId(), true);
        if (source.available().compareTo(command.quantity()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No hay suficiente stock disponible en el depósito seleccionado");
        }

        UUID storageLocationId = findActiveLocationId(command.productId(), command.warehouseId(), "ALMACENAMIENTO");
        if (storageLocationId == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El repuesto no tiene un compartimiento de almacenamiento asignado; no se puede trasladar a cuarentena sin trazabilidad física");
        }
        UUID quarantineLocationId = ensureInventoryLocation(actor.userId(), command.productId(),
                command.warehouseId(), "CUARENTENA");
        Instant now = Instant.now();

        // La cuarentena es un cambio de estado y ubicación dentro del mismo depósito:
        // el físico total no cambia; aumenta bloqueado y disminuye disponible.
        updateStock(command.productId(), command.warehouseId(), source.physical(), source.reserved(),
                source.blocked().add(command.quantity()), source.available().subtract(command.quantity()),
                source.version());
        updateLocationBalance(storageLocationId, command.quantity().negate(), BigDecimal.ZERO,
                BigDecimal.ZERO, command.quantity().negate());
        updateLocationBalance(quarantineLocationId, command.quantity(), BigDecimal.ZERO,
                command.quantity(), BigDecimal.ZERO);

        UUID inventoryReturnId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_devoluciones
                    (id, tipo_devolucion, venta_detalle_id, recepcion_compra_detalle_id,
                     producto_id, cantidad, motivo, estado, resolucion, deposito_cuarentena_id,
                     ubicacion_cuarentena_id, creado_por, creado_en)
                VALUES (?, 'proveedor', NULL, ?, ?, ?, ?, 'cuarentena', NULL, ?, ?, ?, ?)
                """, inventoryReturnId, command.receiptDetailId(), command.productId(),
                command.quantity(), command.reason().trim(), quarantineWarehouseId,
                quarantineLocationId, actor.userId(), Timestamp.from(now));

        UUID movementId = UUID.randomUUID();
        String movementKey = "supplier-quarantine-" + key;
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_movimientos
                    (id, producto_id, deposito_id, ubicacion_id, tipo_movimiento, cantidad, sentido,
                     inventario_devolucion_id, referencia, confirmado_por, confirmado_en, idempotencia)
                VALUES (?, ?, ?, ?, 'cuarentena_interna', ?, 'bloqueo', ?, ?, ?, ?, ?)
                """, movementId, command.productId(), command.warehouseId(), quarantineLocationId,
                command.quantity(), inventoryReturnId, inventoryReturnId.toString(), actor.userId(),
                Timestamp.from(now), movementKey);
        jdbc.update("UPDATE dimension_tech.inventario_devoluciones SET movimiento_stock_id = ? WHERE id = ?",
                movementId, inventoryReturnId);
        audit(actor.userId(), "STOCK_ENVIADO_A_CUARENTENA_PARA_PROVEEDOR", inventoryReturnId);
        return jdbc.query("""
                SELECT d.id, d.tipo_devolucion, d.producto_id, p.sku, p.nombre, d.cantidad, d.motivo,
                       d.estado, d.creado_en, d.deposito_cuarentena_id, d.observaciones_evaluacion
                  FROM dimension_tech.inventario_devoluciones d
                  JOIN dimension_tech.productos p ON p.id = d.producto_id
                 WHERE d.id = ?
                """, (rs, row) -> new QuarantineItem(rs.getObject("id", UUID.class), rs.getString("tipo_devolucion"),
                rs.getObject("producto_id", UUID.class), rs.getString("sku"), rs.getString("nombre"),
                rs.getBigDecimal("cantidad"), rs.getString("motivo"), rs.getString("estado"),
                rs.getTimestamp("creado_en").toInstant(),
                rs.getObject("deposito_cuarentena_id", UUID.class),
                rs.getString("observaciones_evaluacion")), inventoryReturnId).get(0);
    }

    @Transactional
    public int dispatchSupplierReturnStock(SessionUser actor, UUID supplierReturnId, String dispatchNote) {
        auth.requireAdministrator(actor);
        if (supplierReturnId == null || blank(dispatchNote)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La devolución y el remito de despacho son obligatorios");
        }
        SupplierDispatchScope scope = jdbc.query("""
                SELECT d.estado, oc.sucursal_id
                  FROM dimension_tech.proveedor_devoluciones d
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = d.orden_compra_id
                 WHERE d.id = ?
                 FOR UPDATE OF d
                """, (rs, row) -> new SupplierDispatchScope(rs.getString("estado"),
                rs.getObject("sucursal_id", UUID.class)), supplierReturnId).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Devolución a proveedor no encontrada"));
        auth.requirePermission(actor, "compras.aprobar", scope.branchId());
        if (!"PREPARADA".equals(scope.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Solo se puede despachar una devolución preparada");
        }
        List<SupplierDispatchItem> items = jdbc.query("""
                SELECT d.id, d.producto_id, d.cantidad, d.deposito_cuarentena_id,
                       d.ubicacion_cuarentena_id, d.estado, dd.cantidad AS cantidad_documentada
                  FROM dimension_tech.proveedor_devoluciones_detalles dd
                  JOIN dimension_tech.inventario_devoluciones d
                    ON d.id = dd.inventario_devolucion_id
                 WHERE dd.proveedor_devolucion_id = ?
                   AND d.tipo_devolucion = 'proveedor'
                   AND d.ubicacion_cuarentena_id IS NOT NULL
                 ORDER BY d.producto_id, d.id
                 FOR UPDATE OF d
                """, (rs, row) -> new SupplierDispatchItem(
                rs.getObject("id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getBigDecimal("cantidad"), rs.getObject("deposito_cuarentena_id", UUID.class),
                rs.getObject("ubicacion_cuarentena_id", UUID.class),
                rs.getString("estado"), rs.getBigDecimal("cantidad_documentada")), supplierReturnId);
        Instant now = Instant.now();
        for (SupplierDispatchItem item : items) {
            if (!"cuarentena".equals(item.state()) && !"evaluacion".equals(item.state())
                    || item.quantity().compareTo(item.documentedQuantity()) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Cada unidad defectuosa debe permanecer en cuarentena y coincidir exactamente con la cantidad documentada");
            }
            lockInventoryPosition(item.productId(), item.quarantineWarehouseId());
            Stock stock = loadStock(item.productId(), item.quarantineWarehouseId(), true);
            if (stock.physical().compareTo(item.quantity()) < 0
                    || stock.blocked().compareTo(item.quantity()) < 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El stock físico bloqueado de cuarentena no alcanza para despachar la devolución");
            }
            updateStock(item.productId(), item.quarantineWarehouseId(),
                    stock.physical().subtract(item.quantity()), stock.reserved(),
                    stock.blocked().subtract(item.quantity()), stock.available(), stock.version());
            updateLocationBalance(item.quarantineLocationId(), item.quantity().negate(), BigDecimal.ZERO,
                    item.quantity().negate(), BigDecimal.ZERO);
            UUID movementId = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_movimientos
                        (id, producto_id, deposito_id, ubicacion_id, tipo_movimiento, cantidad, sentido,
                         inventario_devolucion_id, referencia, confirmado_por, confirmado_en, idempotencia)
                    VALUES (?, ?, ?, ?, 'devolucion_proveedor', ?, 'salida', ?, ?, ?, ?, ?)
                    """, movementId, item.productId(), item.quarantineWarehouseId(), item.quarantineLocationId(),
                    item.quantity(), item.id(), supplierReturnId.toString(), actor.userId(), Timestamp.from(now),
                    "supplier-return-dispatch-" + supplierReturnId + "-" + item.id());
            int updated = jdbc.update("""
                    UPDATE dimension_tech.inventario_devoluciones
                       SET estado = 'resuelta', resolucion = 'rechazo',
                           resuelto_por = ?, motivo_resolucion = ?, resuelto_en = ?,
                           movimiento_resolucion_id = ?
                     WHERE id = ? AND estado = 'cuarentena'
                    """, actor.userId(), "Despachado al proveedor. Remito: " + dispatchNote.trim(),
                    Timestamp.from(now), movementId, item.id());
            if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La unidad cambió de estado mientras se registraba el despacho");
            audit(actor.userId(), "INVENTARIO_CUARENTENA_DEVUELTO_A_PROVEEDOR", item.id());
        }
        return items.size();
    }

    @Transactional(readOnly = true)
    public List<QuarantineItem> quarantine(SessionUser actor, UUID branchId) {
        auth.requirePermission(actor, "inventario.ver", branchId);
        return jdbc.query("""
                SELECT d.id, d.tipo_devolucion, d.producto_id, p.sku, p.nombre, d.cantidad, d.motivo,
                       d.estado, d.creado_en, d.deposito_cuarentena_id,
                       COALESCE(d.nota_vinculacion_proveedor, d.observaciones_evaluacion) AS observaciones_evaluacion
                  FROM dimension_tech.inventario_devoluciones d
                  JOIN dimension_tech.depositos q ON q.id = d.deposito_cuarentena_id
                  JOIN dimension_tech.productos p ON p.id = d.producto_id
                 WHERE q.sucursal_id = ?
                   AND (upper(q.tipo) = 'CUARENTENA' OR d.ubicacion_cuarentena_id IS NOT NULL)
                   AND d.estado IN ('cuarentena', 'evaluacion')
                 ORDER BY d.creado_en, d.id
                """, (rs, row) -> new QuarantineItem(
                rs.getObject("id", UUID.class), rs.getString("tipo_devolucion"), rs.getObject("producto_id", UUID.class),
                rs.getString("sku"), rs.getString("nombre"), rs.getBigDecimal("cantidad"),
                rs.getString("motivo"), rs.getString("estado"),
                rs.getTimestamp("creado_en").toInstant(),
                rs.getObject("deposito_cuarentena_id", UUID.class),
                rs.getString("observaciones_evaluacion")), branchId);
    }

    @Transactional
    public QuarantineEvaluationResult evaluateQuarantine(SessionUser actor, UUID returnId,
                                                           QuarantineEvaluationCommand command) {
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Las unidades defectuosas en cuarentena no se evalúan ni se liberan; su destino es la baja definitiva o la devolución al proveedor");
    }

    @Transactional
    public QuarantineWriteOffResult writeOffQuarantine(SessionUser actor, UUID returnId,
                                                         QuarantineWriteOffCommand command) {
        auth.requireAdministrator(actor);
        if (returnId == null || command == null || blank(command.reason())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Devolución y motivo de baja son obligatorios");
        }
        QuarantineRow item = jdbc.query("""
                SELECT d.id, d.producto_id, d.cantidad, d.deposito_cuarentena_id,
                       q.sucursal_id, d.estado
                  FROM dimension_tech.inventario_devoluciones d
                  JOIN dimension_tech.depositos q ON q.id = d.deposito_cuarentena_id
                 WHERE d.id = ? AND (
                       d.ubicacion_cuarentena_id IS NOT NULL
                       OR (d.tipo_devolucion = 'cliente' AND upper(q.tipo) = 'CUARENTENA')
                   )
                 FOR UPDATE OF d
                """, (rs, row) -> new QuarantineRow(
                rs.getObject("id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getBigDecimal("cantidad"), rs.getObject("deposito_cuarentena_id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getString("estado")), returnId)
                .stream().findFirst().orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No se encontró el producto en cuarentena"));
        if (!"cuarentena".equals(item.state()) && !"evaluacion".equals(item.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El producto ya no se encuentra pendiente de resolución en cuarentena");
        }
        ensureNotReservedForSupplierReturn(returnId);
        lockInventoryPosition(item.productId(), item.quarantineWarehouseId());
        Stock stock = loadStock(item.productId(), item.quarantineWarehouseId(), true);
        if (stock.physical().compareTo(item.quantity()) < 0
                || stock.blocked().compareTo(item.quantity()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El saldo físico bloqueado de cuarentena no alcanza para dar de baja este producto");
        }
        Instant now = Instant.now();
        updateStock(item.productId(), item.quarantineWarehouseId(),
                stock.physical().subtract(item.quantity()), stock.reserved(),
                stock.blocked().subtract(item.quantity()), stock.available(), stock.version());
        UUID quarantineLocationId = jdbc.query("""
                SELECT ubicacion_cuarentena_id FROM dimension_tech.inventario_devoluciones
                 WHERE id = ?
                """, (rs, n) -> rs.getObject(1, UUID.class), returnId).stream().findFirst().orElse(null);
        if (quarantineLocationId != null) {
            updateLocationBalance(quarantineLocationId, item.quantity().negate(), BigDecimal.ZERO,
                    item.quantity().negate(), BigDecimal.ZERO);
        }
        UUID movementId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_movimientos
                    (id, producto_id, deposito_id, ubicacion_id, tipo_movimiento, cantidad, sentido,
                     motivo_ajuste, referencia, confirmado_por, confirmado_en, idempotencia)
                VALUES (?, ?, ?, ?, 'baja', ?, 'salida', ?, ?, ?, ?, ?)
                """, movementId, item.productId(), item.quarantineWarehouseId(), quarantineLocationId, item.quantity(),
                command.reason().trim(), returnId.toString(), actor.userId(), Timestamp.from(now),
                "quarantine-writeoff-" + returnId);
        int updated = jdbc.update("""
                UPDATE dimension_tech.inventario_devoluciones
                   SET estado = 'resuelta', resolucion = 'baja',
                       resuelto_por = ?, motivo_resolucion = ?, resuelto_en = ?,
                       movimiento_resolucion_id = ?
                 WHERE id = ? AND estado IN ('cuarentena', 'evaluacion')
                """, actor.userId(), command.reason().trim(), Timestamp.from(now), movementId, returnId);
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "La devolución cambió durante la baja; volvé a consultar");
        audit(actor.userId(), "INVENTARIO_CUARENTENA_DADO_DE_BAJA", returnId);
        return new QuarantineWriteOffResult(returnId, item.productId(),
                item.quarantineWarehouseId(), item.quantity(), movementId, now);
    }

    @Transactional
    public QuarantineReleaseResult releaseQuarantine(SessionUser actor, UUID returnId,
                                                       QuarantineReleaseCommand command) {
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Una unidad defectuosa en cuarentena nunca vuelve al stock utilizable; corresponde baja definitiva o devolución al proveedor");
    }

    private void ensureNotReservedForSupplierReturn(UUID inventoryReturnId) {
        Integer count = jdbc.queryForObject("""
                SELECT count(*)
                  FROM dimension_tech.proveedor_devoluciones_detalles dd
                  JOIN dimension_tech.proveedor_devoluciones d
                    ON d.id = dd.proveedor_devolucion_id
                 WHERE dd.inventario_devolucion_id = ?
                   AND d.estado IN ('PREPARADA', 'ENVIADA')
                """, Integer.class, inventoryReturnId);
        if (count != null && count > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La unidad ya está incluida en una devolución al proveedor y no puede liberarse ni darse de baja por otra vía");
        }
    }

    private void lockInventoryPosition(UUID productId, UUID warehouseId) {
        String key = "inventory-position:" + warehouseId + ":" + productId;
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key);
    }

    private UUID findActiveLocationId(UUID productId, UUID warehouseId) {
        return findActiveLocationId(productId, warehouseId, "ALMACENAMIENTO");
    }

    private UUID findActiveLocationId(UUID productId, UUID warehouseId, String zone) {
        List<UUID> ids = jdbc.query("""
                SELECT id FROM dimension_tech.inventario_ubicaciones
                 WHERE producto_id = ? AND deposito_id = ? AND estado = 'ACTIVA' AND zona = ?
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), productId, warehouseId, zone);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private UUID ensureInventoryLocation(UUID actorId, UUID productId, UUID warehouseId, String zone) {
        UUID existing = findActiveLocationId(productId, warehouseId, zone);
        if (existing != null) {
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_ubicacion_existencias
                        (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                         cantidad_disponible, actualizado_en)
                    VALUES (?, 0, 0, 0, 0, now())
                    ON CONFLICT (ubicacion_id) DO NOTHING
                    """, existing);
            return existing;
        }
        UUID id = UUID.randomUUID();
        String prefix = "CUARENTENA".equals(zone) ? "Q-" : "A-";
        String code = (prefix + id.toString().replace("-", "")).substring(0, 22);
        String locationName = ("CUARENTENA".equals(zone) ? "Cuarentena · " : "Almacenamiento · ")
                + productId.toString().substring(0, 8);
        boolean created = false;
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_ubicaciones
                        (id, deposito_id, codigo, nombre, producto_id, qr_token, estado,
                         creada_por, creada_en, actualizada_en, zona)
                    VALUES (?, ?, ?, ?, ?, ?, 'ACTIVA', ?, now(), now(), ?)
                    """, id, warehouseId, code, locationName,
                    productId, UUID.randomUUID(), actorId, zone);
            created = true;
        } catch (DuplicateKeyException ex) {
            existing = findActiveLocationId(productId, warehouseId, zone);
            if (existing == null) throw ex;
            id = existing;
        }
        if (created) {
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_ubicaciones_historial
                        (ubicacion_id, producto_anterior_id, producto_nuevo_id, actor_usuario_id, motivo, ocurrido_en)
                    VALUES (?, NULL, ?, ?, ?, now())
                    """, id, productId, actorId,
                    "CUARENTENA".equals(zone)
                            ? "Creación automática de ubicación interna de cuarentena"
                            : "Creación automática de ubicación de almacenamiento");
        }
        if ("ALMACENAMIENTO".equals(zone)) {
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
                    """, id, productId, warehouseId, productId, warehouseId, id);
        } else {
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_ubicacion_existencias
                        (ubicacion_id, cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                         cantidad_disponible, actualizado_en)
                    VALUES (?, 0, 0, 0, 0, now())
                    ON CONFLICT (ubicacion_id) DO NOTHING
                    """, id);
        }
        return id;
    }

    private void updateLocationBalance(UUID locationId, BigDecimal physicalDelta,
                                       BigDecimal reservedDelta, BigDecimal blockedDelta,
                                       BigDecimal availableDelta) {
        List<UUID> activeLocations = jdbc.query("""
                SELECT id FROM dimension_tech.inventario_ubicaciones
                 WHERE id = ? AND estado = 'ACTIVA'
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), locationId);
        if (activeLocations.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La ubicación está inactiva o fue modificada; no se puede actualizar su saldo");
        }
        List<Stock> rows = jdbc.query("""
                SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                       cantidad_disponible, version
                  FROM dimension_tech.inventario_ubicacion_existencias
                 WHERE ubicacion_id = ? FOR UPDATE
                """, (rs, row) -> new Stock(rs.getBigDecimal("cantidad_fisica"),
                rs.getBigDecimal("cantidad_reservada"), rs.getBigDecimal("cantidad_bloqueada"),
                rs.getBigDecimal("cantidad_disponible"), rs.getLong("version")), locationId);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La ubicación no tiene saldo inicial; no se puede modificar sin conciliarla");
        }
        Stock current = rows.get(0);
        BigDecimal physical = current.physical().add(physicalDelta);
        BigDecimal reserved = current.reserved().add(reservedDelta);
        BigDecimal blocked = current.blocked().add(blockedDelta);
        BigDecimal available = current.available().add(availableDelta);
        if (physical.signum() < 0 || reserved.signum() < 0 || blocked.signum() < 0
                || available.signum() < 0 || reserved.add(blocked).compareTo(physical) > 0
                || physical.subtract(reserved).subtract(blocked).compareTo(available) != 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La operación dejaría un saldo inconsistente en la ubicación");
        }
        int updated = jdbc.update("""
                UPDATE dimension_tech.inventario_ubicacion_existencias
                   SET cantidad_fisica = ?, cantidad_reservada = ?, cantidad_bloqueada = ?,
                       cantidad_disponible = ?, actualizado_en = now(), version = version + 1
                 WHERE ubicacion_id = ? AND version = ?
                """, physical, reserved, blocked, available, locationId, current.version());
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "El saldo de la ubicación cambió; volvé a consultar");
    }

    private UUID requireWarehouse(UUID productId, UUID warehouseId) {
        if (productId == null || warehouseId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Producto y depósito son obligatorios");
        List<UUID> branches = jdbc.query("""
                SELECT d.sucursal_id
                  FROM dimension_tech.depositos d
                  JOIN dimension_tech.productos p ON p.id = ?
                 WHERE d.id = ? AND d.activo = true AND upper(d.tipo) <> 'CUARENTENA'
                   AND upper(p.estado) = 'ACTIVO' AND p.controla_stock = true
                   AND (p.sucursal_id IS NULL OR p.sucursal_id = d.sucursal_id)
                """, (rs, row) -> rs.getObject(1, UUID.class), productId, warehouseId);
        if (branches.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Producto o depósito inexistente/inactivo o sin control de stock");
        return branches.get(0);
    }

    private void lockIdempotencyKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key);
    }

    private void ensureInterventionOrder(UUID interventionId, UUID orderId) {
        if (interventionId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La intervención es obligatoria para reservar repuestos de reparación");
        Integer count = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.orden_intervenciones i
                  JOIN dimension_tech.ordenes o ON o.id = i.orden_id
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                 WHERE i.id = ? AND i.orden_id = ? AND i.estado NOT IN ('COMPLETADA', 'CANCELADA') AND eo.es_final = false
                """, Integer.class, interventionId, orderId);
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La intervención no pertenece a la orden o ya está completada");
        }
    }

    private void ensureOrderBranch(UUID orderId, UUID branchId) {
        // Serialize reservation creation with delivery: changeStatus locks this same order row.
        // If delivery wins, the intervention/final-state check below rejects the reservation;
        // if reservation wins, delivery observes the active reservation and is blocked.
        List<UUID> matchingOrders = jdbc.query("""
                SELECT id FROM dimension_tech.ordenes
                 WHERE id = ? AND sucursal_id = ?
                 FOR UPDATE
                """, (rs, row) -> rs.getObject("id", UUID.class), orderId, branchId);
        if (matchingOrders.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La orden no pertenece a la sucursal del depósito");
        }
    }

    private void ensureStockRow(UUID productId, UUID warehouseId) {
        jdbc.update("""
                INSERT INTO dimension_tech.inventario_existencias
                    (id, producto_id, deposito_id, cantidad_fisica, cantidad_reservada,
                     cantidad_bloqueada, cantidad_disponible, actualizado_en, version)
                VALUES (?, ?, ?, 0, 0, 0, 0, now(), 0)
                ON CONFLICT (producto_id, deposito_id) DO NOTHING
                """, UUID.randomUUID(), productId, warehouseId);
    }

    private Stock loadStock(UUID productId, UUID warehouseId, boolean lock) {
        String sql = """
                SELECT cantidad_fisica, cantidad_reservada, cantidad_bloqueada,
                       cantidad_disponible, version
                  FROM dimension_tech.inventario_existencias
                 WHERE producto_id = ? AND deposito_id = ?
                """ + (lock ? " FOR UPDATE" : "");
        List<Stock> rows = jdbc.query(sql, (rs, row) -> new Stock(
                rs.getBigDecimal("cantidad_fisica"), rs.getBigDecimal("cantidad_reservada"),
                rs.getBigDecimal("cantidad_bloqueada"), rs.getBigDecimal("cantidad_disponible"),
                rs.getLong("version")), productId, warehouseId);
        if (rows.isEmpty()) {
            if (lock) throw new ResponseStatusException(HttpStatus.CONFLICT, "No existe saldo inicial para este producto y depósito");
            return new Stock(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0L);
        }
        return rows.get(0);
    }

    private void updateStock(UUID productId, UUID warehouseId, BigDecimal physical,
                             BigDecimal reserved, BigDecimal blocked, BigDecimal available, long version) {
        int updated = jdbc.update("""
                UPDATE dimension_tech.inventario_existencias
                   SET cantidad_fisica = ?, cantidad_reservada = ?, cantidad_bloqueada = ?,
                       cantidad_disponible = ?, actualizado_en = now(), version = version + 1
                 WHERE producto_id = ? AND deposito_id = ? AND version = ?
                """, physical, reserved, blocked, available, productId, warehouseId, version);
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "El stock cambió; volvé a consultar antes de reintentar");
    }

    private BigDecimal consumedReservationQuantity(UUID reservationId) {
        BigDecimal consumed = jdbc.queryForObject("""
                SELECT COALESCE((SELECT sum(cantidad)
                                   FROM dimension_tech.inventario_movimientos
                                  WHERE reserva_id = ?
                                    AND tipo_movimiento IN ('consumo_reparacion', 'venta')), 0)
                     + COALESCE((SELECT sum(c.cantidad_consumida)
                                   FROM dimension_tech.inventario_custodias c
                                  WHERE c.reserva_id = ?), 0)
                """, BigDecimal.class, reservationId, reservationId);
        return consumed == null ? BigDecimal.ZERO : consumed;
    }

    private BigDecimal legacyConsumedReservationQuantity(UUID reservationId) {
        BigDecimal quantity = jdbc.queryForObject("""
                SELECT COALESCE(sum(cantidad), 0)
                  FROM dimension_tech.inventario_movimientos
                 WHERE reserva_id = ?
                   AND tipo_movimiento IN ('consumo_reparacion', 'venta')
                """, BigDecimal.class, reservationId);
        return quantity == null ? BigDecimal.ZERO : quantity;
    }

    private BigDecimal withdrawnReservationQuantity(UUID reservationId) {
        BigDecimal quantity = jdbc.queryForObject("""
                SELECT COALESCE(sum(cantidad_retirada), 0)
                  FROM dimension_tech.inventario_custodias
                 WHERE reserva_id = ?
                """, BigDecimal.class, reservationId);
        return quantity == null ? BigDecimal.ZERO : quantity;
    }

    private BigDecimal pendingCustodyReservationQuantity(UUID reservationId) {
        BigDecimal quantity = jdbc.queryForObject("""
                SELECT COALESCE(sum(cantidad_pendiente), 0)
                  FROM dimension_tech.inventario_custodias
                 WHERE reserva_id = ?
                """, BigDecimal.class, reservationId);
        return quantity == null ? BigDecimal.ZERO : quantity;
    }

    private void updateReservationTerminalState(UUID reservationId, UUID actorId) {
        ReservationRow reservation = loadReservationForUpdate(reservationId);
        if (!"activa".equalsIgnoreCase(reservation.state())) return;
        BigDecimal withdrawn = withdrawnReservationQuantity(reservationId);
        BigDecimal pending = pendingCustodyReservationQuantity(reservationId);
        if (withdrawn.add(legacyConsumedReservationQuantity(reservationId))
                .compareTo(reservation.quantity()) != 0 || pending.signum() != 0) return;
        String nextState = consumedReservationQuantity(reservationId).compareTo(reservation.quantity()) == 0
                ? "consumida" : "resuelta";
        jdbc.update("UPDATE dimension_tech.inventario_reservas SET estado = ? WHERE id = ?",
                nextState, reservationId);
        audit(actorId, "RESERVA_CERRADA_POR_CUSTODIA", reservationId);
    }

    private ReservationRow loadReservationForUpdate(UUID id) {
        List<ReservationRow> rows = jdbc.query("""
                SELECT id, producto_id, deposito_id, ubicacion_id, cantidad, orden_id, intervencion_id, estado
                  FROM dimension_tech.inventario_reservas
                 WHERE id = ? FOR UPDATE
                """, (rs, row) -> new ReservationRow(rs.getObject("id", UUID.class),
                rs.getObject("producto_id", UUID.class), rs.getObject("deposito_id", UUID.class),
                rs.getObject("ubicacion_id", UUID.class), rs.getBigDecimal("cantidad"),
                rs.getObject("orden_id", UUID.class), rs.getObject("intervencion_id", UUID.class), rs.getString("estado")), id);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Reserva no encontrada");
        return rows.get(0);
    }

    private List<Reservation> findReservationByKey(String key) {
        return jdbc.query("""
                SELECT id, producto_id, deposito_id, orden_id, intervencion_id, cantidad, estado, idempotencia
                  FROM dimension_tech.inventario_reservas WHERE idempotencia = ?
                """, (rs, row) -> new Reservation(rs.getObject("id", UUID.class),
                rs.getObject("producto_id", UUID.class), rs.getObject("deposito_id", UUID.class),
                rs.getObject("orden_id", UUID.class), rs.getObject("intervencion_id", UUID.class), rs.getBigDecimal("cantidad"),
                rs.getString("estado"), rs.getString("idempotencia")), key);
    }

    private List<Movement> findMovementByKey(String key) {
        return jdbc.query("""
                SELECT id, producto_id, deposito_id, orden_id, intervencion_id, cantidad, sentido, idempotencia
                  FROM dimension_tech.inventario_movimientos WHERE idempotencia = ?
                """, (rs, row) -> new Movement(rs.getObject("id", UUID.class),
                rs.getObject("producto_id", UUID.class), rs.getObject("deposito_id", UUID.class),
                rs.getObject("orden_id", UUID.class), rs.getObject("intervencion_id", UUID.class), rs.getBigDecimal("cantidad"),
                rs.getString("sentido"), rs.getString("idempotencia")), key);
    }

    private Cost loadProductCost(UUID productId) {
        return jdbc.queryForObject("""
                SELECT costo_referencia_actual, moneda_costo_referencia
                  FROM dimension_tech.productos WHERE id = ?
                """, (rs, row) -> new Cost(rs.getBigDecimal(1), rs.getString(2)), productId);
    }

    private void lockSparePartNeedForReservation(UUID reservationId) {
        jdbc.query("""
                SELECT r.id
                  FROM dimension_tech.orden_repuestos r
                  JOIN dimension_tech.orden_repuestos_reservas rr ON rr.orden_repuesto_id = r.id
                 WHERE rr.reserva_inventario_id = ?
                 FOR UPDATE OF r
                """, (rs, n) -> rs.getObject(1, UUID.class), reservationId);
    }

    private void updateSparePartNeedAfterConsumption(UUID reservationId, BigDecimal quantity, UUID actorId) {
        List<UUID> needIds = jdbc.query("""
                SELECT orden_repuesto_id FROM dimension_tech.orden_repuestos_reservas
                 WHERE reserva_inventario_id = ?
                """, (rs, n) -> rs.getObject(1, UUID.class), reservationId);
        if (needIds.isEmpty()) return;
        SparePartNeedRow need = loadSparePartNeedForUpdate(needIds.get(0));
        if (need.reserved().compareTo(quantity) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cantidad consumida supera el saldo reservado del requerimiento de la orden");
        }
        BigDecimal reserved = need.reserved().subtract(quantity);
        BigDecimal consumed = need.consumed().add(quantity);
        String nextState = need.shortage().signum() == 0 ? "CUBIERTO" : need.state();
        jdbc.update("""
                UPDATE dimension_tech.orden_repuestos
                   SET cantidad_reservada = ?, cantidad_consumida = ?, estado = ?, actualizado_en = now()
                 WHERE id = ?
                """, reserved, consumed, nextState, need.id());
        recordSparePartNeedHistory(need, actorId, "REPUESTO_CONSUMIDO", nextState, quantity,
                "Consumo confirmado desde una reserva de inventario");
    }

    private void updateSparePartNeedAfterWithdrawal(UUID reservationId, BigDecimal quantity,
                                                       UUID actorId, UUID interventionId) {
        SparePartNeedRow need = loadSparePartNeedForReservation(reservationId);
        if (need == null) return;
        if (need.reserved().compareTo(quantity) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El retiro supera la cantidad reservada en el requerimiento");
        }
        BigDecimal reserved = need.reserved().subtract(quantity);
        BigDecimal pending = need.withdrawnPending().add(quantity);
        String nextState = need.shortage().signum() > 0 ? "COMPRA_PENDIENTE" : "CUBIERTO";
        jdbc.update("""
                UPDATE dimension_tech.orden_repuestos
                   SET cantidad_reservada = ?, cantidad_retirada_pendiente = ?,
                       intervencion_id = COALESCE(intervencion_id, ?),
                       estado = ?, actualizado_en = now()
                 WHERE id = ?
                """, reserved, pending, interventionId, nextState, need.id());
        recordSparePartNeedHistory(need, actorId, "REPUESTO_RETIRADO_TALLER", nextState, quantity,
                "Retiro físico vinculado a la intervención " + interventionId);
    }

    private void updateSparePartNeedAfterCustodyConsumption(UUID reservationId, BigDecimal quantity,
                                                             UUID actorId) {
        SparePartNeedRow need = loadSparePartNeedForReservation(reservationId);
        if (need == null) return;
        if (need.withdrawnPending().compareTo(quantity) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "El consumo supera la cantidad pendiente de custodia del requerimiento");
        }
        BigDecimal pending = need.withdrawnPending().subtract(quantity);
        BigDecimal consumed = need.consumed().add(quantity);
        String nextState = need.shortage().signum() > 0 ? "COMPRA_PENDIENTE"
                : (need.reserved().add(pending).add(consumed).signum() > 0 ? "CUBIERTO" : "CANCELADO");
        jdbc.update("""
                UPDATE dimension_tech.orden_repuestos
                   SET cantidad_retirada_pendiente = ?, cantidad_consumida = ?,
                       estado = ?, actualizado_en = now()
                 WHERE id = ?
                """, pending, consumed, nextState, need.id());
        recordSparePartNeedHistory(need, actorId, "CONSUMO_DESDE_CUSTODIA", nextState, quantity,
                "Consumo confirmado desde custodia física");
    }

    private void updateSparePartNeedAfterCustodyReturn(UUID reservationId, BigDecimal quantity,
                                                        UUID actorId, String reason) {
        SparePartNeedRow need = loadSparePartNeedForReservation(reservationId);
        if (need == null) return;
        if (need.withdrawnPending().compareTo(quantity) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La devolución supera la cantidad pendiente de custodia del requerimiento");
        }
        BigDecimal pending = need.withdrawnPending().subtract(quantity);
        BigDecimal cancelled = need.cancelled().add(quantity);
        String nextState = need.shortage().signum() > 0 ? "COMPRA_PENDIENTE"
                : (need.reserved().add(pending).add(need.consumed()).signum() > 0 ? "CUBIERTO" : "CANCELADO");
        jdbc.update("""
                UPDATE dimension_tech.orden_repuestos
                   SET cantidad_retirada_pendiente = ?, cantidad_cancelada = ?,
                       estado = ?, actualizado_en = now()
                 WHERE id = ?
                """, pending, cancelled, nextState, need.id());
        recordSparePartNeedHistory(need, actorId, "REPUESTO_DEVUELTO_AL_DEPOSITO", nextState, quantity, reason);
    }

    private void updateSparePartNeedAfterCustodyDefect(SessionUser actor, UUID reservationId,
            UUID warehouseId, UUID interventionId, UUID custodyId, BigDecimal quantity,
            String reason, String resolutionIdempotencyKey) {
        SparePartNeedRow need = loadSparePartNeedForReservation(reservationId);
        if (need == null) return;
        if (need.withdrawnPending().compareTo(quantity) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La cantidad defectuosa supera la custodia pendiente del requerimiento");
        }

        BigDecimal pending = need.withdrawnPending().subtract(quantity);
        BigDecimal shortageBeforeRefill = need.shortage().add(quantity);
        BigDecimal toReserve = BigDecimal.ZERO;
        UUID storageLocationId = findActiveLocationId(need.productId(), warehouseId, "ALMACENAMIENTO");
        Stock availableStock = loadStock(need.productId(), warehouseId, true);
        BigDecimal locationAvailable = BigDecimal.ZERO;
        if (storageLocationId != null) {
            locationAvailable = jdbc.query("""
                    SELECT cantidad_disponible
                      FROM dimension_tech.inventario_ubicacion_existencias
                     WHERE ubicacion_id = ? FOR UPDATE
                    """, (rs, n) -> rs.getBigDecimal(1), storageLocationId)
                    .stream().findFirst().orElse(BigDecimal.ZERO);
        }

        // La unidad defectuosa genera una necesidad de reposición. Solo se reserva
        // saldo que esté disponible tanto en el depósito como en el compartimiento.
        // Si queda saldo global sin ubicación QR, no se compra a ciegas: administración
        // debe asignarlo primero y el requerimiento queda parcialmente cubierto.
        if (storageLocationId != null && shortageBeforeRefill.signum() > 0) {
            toReserve = availableStock.available().min(locationAvailable).min(shortageBeforeRefill);
        }

        BigDecimal shortage = shortageBeforeRefill.subtract(toReserve);
        BigDecimal reserved = need.reserved().add(toReserve);
        boolean unlocatedAvailableStock = availableStock.available().subtract(toReserve).signum() > 0;
        String nextState;
        if (shortage.signum() == 0) {
            nextState = "CUBIERTO";
        } else if (unlocatedAvailableStock) {
            nextState = "PARCIAL";
        } else {
            nextState = "COMPRA_PENDIENTE";
        }

        if (toReserve.signum() > 0) {
            ensureInterventionOrder(interventionId, need.orderId());
            BigDecimal nextReserved = availableStock.reserved().add(toReserve);
            BigDecimal nextAvailable = availableStock.available().subtract(toReserve);
            updateStock(need.productId(), warehouseId, availableStock.physical(),
                    nextReserved, availableStock.blocked(), nextAvailable, availableStock.version());
            updateLocationBalance(storageLocationId, BigDecimal.ZERO, toReserve,
                    BigDecimal.ZERO, toReserve.negate());

            UUID refillReservationId = UUID.randomUUID();
            String refillKey = "defect-refill-" + UUID.nameUUIDFromBytes(
                    (custodyId + "|" + normalizeKey(resolutionIdempotencyKey))
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            Instant now = Instant.now();
            jdbc.update("""
                    INSERT INTO dimension_tech.inventario_reservas
                        (id, producto_id, deposito_id, ubicacion_id, cantidad, orden_id,
                         intervencion_id, estado, reservada_por, reservada_en, vence_en, idempotencia)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 'activa', ?, ?, NULL, ?)
                    """, refillReservationId, need.productId(), warehouseId, storageLocationId,
                    toReserve, need.orderId(), interventionId, actor.userId(),
                    Timestamp.from(now), refillKey);
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_repuestos_reservas
                        (id, orden_repuesto_id, reserva_inventario_id, cantidad, creado_en)
                    VALUES (?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), need.id(), refillReservationId, toReserve,
                    Timestamp.from(now));
            audit(actor.userId(), "STOCK_DISPONIBLE_RESERVADO_POR_REPOSICION", refillReservationId);
        }

        jdbc.update("""
                UPDATE dimension_tech.orden_repuestos
                   SET cantidad_retirada_pendiente = ?, cantidad_reservada = ?,
                       cantidad_faltante = ?, estado = ?, actualizado_en = now()
                 WHERE id = ?
                """, pending, reserved, shortage, nextState, need.id());

        if (shortage.signum() > 0 && !unlocatedAvailableStock) {
            ensurePurchaseRequestForNeed(need, shortage, actor.userId());
        } else if (shortage.signum() == 0 && need.purchaseRequestId() != null) {
            Integer linkedPurchaseOrders = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.ordenes_compra
                     WHERE solicitud_compra_id = ?
                    """, Integer.class, need.purchaseRequestId());
            if (linkedPurchaseOrders == null || linkedPurchaseOrders == 0) {
                jdbc.update("""
                        UPDATE dimension_tech.solicitudes_compra
                           SET estado = 'CUBIERTA'
                         WHERE id = ?
                        """, need.purchaseRequestId());
            }
        }

        String historyReason = reason + " · Repuesto disponible reservado automáticamente: "
                + toReserve + " · Faltante real: " + shortage;
        recordSparePartNeedHistory(need, actor.userId(), "REPUESTO_DEFECTUOSO_REPOSICION",
                nextState, quantity, historyReason);
    }

    private SparePartNeedRow loadSparePartNeedForReservation(UUID reservationId) {
        UUID needId = jdbc.query("""
                SELECT orden_repuesto_id FROM dimension_tech.orden_repuestos_reservas
                 WHERE reserva_inventario_id = ?
                """, (rs, n) -> rs.getObject(1, UUID.class), reservationId)
                .stream().findFirst().orElse(null);
        if (needId == null) return null;
        return loadSparePartNeedForUpdate(needId);
    }

    private void ensurePurchaseRequestForNeed(SparePartNeedRow need, BigDecimal shortage, UUID actorId) {
        UUID requestId = need.purchaseRequestId();
        Instant now = Instant.now();
        if (requestId == null) {
            requestId = UUID.randomUUID();
            String number = "SC-" + requestId.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
            jdbc.update("""
                    INSERT INTO dimension_tech.solicitudes_compra
                        (id, numero_solicitud, sucursal_id, solicitante_id, estado,
                         prioridad, motivo, fecha_necesidad, orden_repuesto_id, creado_en)
                    VALUES (?, ?, ?, ?, 'PENDIENTE', 'NORMAL', ?, CURRENT_DATE, ?, ?)
                    """, requestId, number, need.branchId(), actorId,
                    "Reposición de repuesto defectuoso para orden " + need.orderNumber(),
                    need.id(), Timestamp.from(now));
            jdbc.update("""
                    INSERT INTO dimension_tech.solicitudes_compra_detalles
                        (id, solicitud_compra_id, producto_id, cantidad_solicitada, cantidad_aprobada, observaciones)
                    VALUES (?, ?, ?, ?, NULL, ?)
                    """, UUID.randomUUID(), requestId, need.productId(), shortage,
                    "Reposición por unidad defectuosa · Orden " + need.orderNumber());
            jdbc.update("""
                    UPDATE dimension_tech.orden_repuestos
                       SET solicitud_compra_id = ?
                     WHERE id = ?
                    """, requestId, need.id());
            return;
        }
        jdbc.update("""
                UPDATE dimension_tech.solicitudes_compra
                   SET estado = 'PENDIENTE', aprobada_por = NULL, aprobada_en = NULL,
                       motivo_rechazo = NULL, motivo = ?
                 WHERE id = ?
                """, "Reposición de repuesto defectuoso para orden " + need.orderNumber(), requestId);
        int updatedDetail = jdbc.update("""
                UPDATE dimension_tech.solicitudes_compra_detalles
                   SET cantidad_solicitada = ?, cantidad_aprobada = NULL,
                       observaciones = ?
                 WHERE solicitud_compra_id = ? AND producto_id = ?
                """, shortage, "Reposición por unidad defectuosa · Orden " + need.orderNumber(),
                requestId, need.productId());
        if (updatedDetail == 0) {
            jdbc.update("""
                    INSERT INTO dimension_tech.solicitudes_compra_detalles
                        (id, solicitud_compra_id, producto_id, cantidad_solicitada, cantidad_aprobada, observaciones)
                    VALUES (?, ?, ?, ?, NULL, ?)
                    """, UUID.randomUUID(), requestId, need.productId(), shortage,
                    "Reposición por unidad defectuosa · Orden " + need.orderNumber());
        }
    }

    private void updateSparePartNeedAfterRelease(UUID reservationId, BigDecimal released,
                                                  UUID actorId, String reason) {
        List<UUID> needIds = jdbc.query("""
                SELECT orden_repuesto_id FROM dimension_tech.orden_repuestos_reservas
                 WHERE reserva_inventario_id = ?
                """, (rs, n) -> rs.getObject(1, UUID.class), reservationId);
        if (needIds.isEmpty()) return;
        SparePartNeedRow need = loadSparePartNeedForUpdate(needIds.get(0));
        if (need.reserved().compareTo(released) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La liberación supera la cantidad reservada para el requerimiento");
        }
        BigDecimal reserved = need.reserved().subtract(released);
        BigDecimal cancelled = need.cancelled().add(released);
        String nextState = need.shortage().signum() > 0
                ? need.state()
                : (reserved.signum() > 0 || need.withdrawnPending().signum() > 0
                    || need.consumed().signum() > 0 ? "CUBIERTO" : "CANCELADO");
        jdbc.update("""
                UPDATE dimension_tech.orden_repuestos
                   SET cantidad_reservada = ?, cantidad_cancelada = ?, estado = ?, actualizado_en = now()
                 WHERE id = ?
                """, reserved, cancelled, nextState, need.id());

        // La liberación administrativa reduce la necesidad: no crea ni incrementa
        // faltantes y nunca genera una solicitud de compra ficticia.
        recordSparePartNeedHistory(need, actorId, "RESERVA_LIBERADA", nextState, released, reason);
    }

    private SparePartNeedRow loadSparePartNeedForUpdate(UUID needId) {
        List<SparePartNeedRow> rows = jdbc.query("""
                SELECT r.id, r.orden_id, o.numero_orden, r.sucursal_id, r.producto_id,
                       r.cantidad_reservada, r.cantidad_retirada_pendiente,
                       r.cantidad_consumida, r.cantidad_faltante,
                       r.cantidad_cancelada, r.estado, r.solicitud_compra_id
                  FROM dimension_tech.orden_repuestos r
                  JOIN dimension_tech.ordenes o ON o.id = r.orden_id
                 WHERE r.id = ? FOR UPDATE OF r
                """, (rs, n) -> new SparePartNeedRow(rs.getObject("id", UUID.class),
                rs.getObject("orden_id", UUID.class), rs.getString("numero_orden"),
                rs.getObject("sucursal_id", UUID.class), rs.getObject("producto_id", UUID.class),
                rs.getBigDecimal("cantidad_reservada"), rs.getBigDecimal("cantidad_retirada_pendiente"),
                rs.getBigDecimal("cantidad_consumida"), rs.getBigDecimal("cantidad_faltante"),
                rs.getBigDecimal("cantidad_cancelada"), rs.getString("estado"),
                rs.getObject("solicitud_compra_id", UUID.class)), needId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Requerimiento de repuesto asociado a la reserva no encontrado");
        return rows.get(0);
    }

    private void recordSparePartNeedHistory(SparePartNeedRow need, UUID actorId, String action,
                                            String nextState, BigDecimal quantity, String reason) {
        jdbc.update("""
                INSERT INTO dimension_tech.orden_repuestos_historial
                    (id, orden_repuesto_id, actor_usuario_id, accion, estado_anterior,
                     estado_nuevo, cantidad, motivo, ocurrido_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, now())
                """, UUID.randomUUID(), need.id(), actorId, action, need.state(), nextState, quantity, reason);
    }

    private record SparePartNeedRow(UUID id, UUID orderId, String orderNumber, UUID branchId,
            UUID productId, BigDecimal reserved, BigDecimal withdrawnPending, BigDecimal consumed,
            BigDecimal shortage, BigDecimal cancelled, String state, UUID purchaseRequestId) {}

    private void audit(UUID actor, String action, UUID entityId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'INVENTARIO', 'inventario', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, entityId);
    }

    private void ensureCount(String sql, UUID first, UUID second, String message) {
        Integer count = jdbc.queryForObject(sql, Integer.class, first, second);
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private void ensureCount(String sql, UUID first, UUID second, UUID third, String message) {
        Integer count = jdbc.queryForObject(sql, Integer.class, first, second, third);
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private void validateQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0 || quantity.scale() > 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cantidad debe ser positiva y admitir hasta 4 decimales");
        }
    }
    private String normalizeKey(String key) {
        if (blank(key) || key.trim().length() > 128) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La clave de idempotencia es obligatoria (máximo 128 caracteres)");
        return key.trim();
    }
    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }

    private record QuarantineRow(UUID id, UUID productId, BigDecimal quantity,
                                 UUID quarantineWarehouseId, UUID branchId, String state) {}
    private record SupplierReceiptOrigin(UUID receiptDetailId, UUID productId, BigDecimal acceptedQuantity,
                                         UUID receiptId, String state, UUID branchId) {}
    public record SupplierReceiptOriginOption(UUID receiptDetailId, UUID productId, String sku,
            String productName, UUID supplierId, String supplierCode, UUID branchId,
            String receiptNumber, BigDecimal acceptedQuantity, BigDecimal committedQuantity,
            BigDecimal remainingQuantity) {}
    private record SupplierQuarantineReplay(UUID id, UUID productId, BigDecimal quantity,
                                            String reason, UUID receiptDetailId, UUID sourceWarehouseId) {}
    private record SupplierDispatchScope(String state, UUID branchId) {}
    private record SupplierDispatchItem(UUID id, UUID productId, BigDecimal quantity,
                                        UUID quarantineWarehouseId, UUID quarantineLocationId,
                                        String state, BigDecimal documentedQuantity) {}
    public record SupplierQuarantineCommand(UUID productId, UUID warehouseId, UUID receiptDetailId,
                                            BigDecimal quantity, String reason, String idempotencyKey) {}
    public record LinkWorkshopQuarantineCommand(UUID receiptDetailId, String reason) {}
    private record SupplierWorkshopQuarantineRow(UUID id, UUID productId, BigDecimal quantity,
            String state, String returnType, UUID receiptDetailId, UUID warehouseId,
            UUID locationId, UUID branchId) {}
    public record QuarantineItem(UUID id, String returnType, UUID productId, String sku, String productName,
                                 BigDecimal quantity, String reason, String state, Instant createdAt,
                                 UUID quarantineWarehouseId, String evaluationNotes) {}
    public record QuarantineEvaluationCommand(String observations) {}
    public record QuarantineEvaluationResult(UUID returnId, String state, Instant evaluatedAt) {}
    public record QuarantineWriteOffCommand(String reason) {}
    public record QuarantineWriteOffResult(UUID returnId, UUID productId, UUID quarantineWarehouseId,
                                           BigDecimal quantity, UUID movementId, Instant writtenOffAt) {}
    public record QuarantineReleaseCommand(UUID destinationWarehouseId, String reason) {}
    public record QuarantineReleaseResult(UUID returnId, UUID productId, UUID quarantineWarehouseId,
                                          UUID destinationWarehouseId, BigDecimal quantity,
                                          String resolution, Instant resolvedAt) {}
    private record ReservationRow(UUID id, UUID productId, UUID warehouseId, UUID locationId, BigDecimal quantity,
                                  UUID orderId, UUID interventionId, String state) {}
    private record Cost(BigDecimal amount, String currency) {}
    public record BranchOption(UUID id, String code, String name) {}
    public record WarehouseOption(UUID id, String code, String name, String type) {}
    public record ProductOption(UUID id, String sku, String name, String type, String unit,
                                BigDecimal salePrice, String currency, BigDecimal minimumStock,
                                String brand, String model, String category, BigDecimal cost, String costCurrency,
                                Map<UUID, BigDecimal> availableByWarehouse) {}
    public record InventoryCatalog(UUID branchId, List<WarehouseOption> warehouses, List<ProductOption> products) {}
    public record ReservationSummary(UUID id, UUID productId, UUID warehouseId, UUID orderId,
                                      UUID interventionId, BigDecimal quantity, BigDecimal consumedQuantity,
                                      BigDecimal withdrawnQuantity, BigDecimal custodyPendingQuantity,
                                      BigDecimal returnedQuantity, BigDecimal quarantineQuantity,
                                      BigDecimal remainingQuantity, BigDecimal releasedQuantity,
                                      String state, String idempotencyKey) {}
    public record Stock(BigDecimal physical, BigDecimal reserved, BigDecimal blocked,
                        BigDecimal available, long version) {}
    public record ReserveCommand(UUID productId, UUID warehouseId, UUID orderId, UUID interventionId,
                                 BigDecimal quantity, Instant expiresAt, String idempotencyKey) {
        public ReserveCommand(UUID productId, UUID warehouseId, UUID orderId, BigDecimal quantity,
                              Instant expiresAt, String idempotencyKey) {
            this(productId, warehouseId, orderId, null, quantity, expiresAt, idempotencyKey);
        }
    }
    public record Reservation(UUID id, UUID productId, UUID warehouseId, UUID orderId, UUID interventionId,
                               BigDecimal quantity, String state, String idempotencyKey) {}
    public record WithdrawalCommand(UUID interventionId, BigDecimal quantity,
                                    String reason, String idempotencyKey) {}
    public record CustodyResolutionCommand(String action, BigDecimal quantity,
                                           String reason, String idempotencyKey) {}
    public record CustodySummary(UUID id, UUID reservationId, UUID orderId, UUID interventionId,
                                 UUID productId, String sku, String productName, UUID warehouseId,
                                 UUID originLocationId, BigDecimal withdrawnQuantity,
                                 BigDecimal pendingQuantity, BigDecimal consumedQuantity,
                                 BigDecimal returnedQuantity, BigDecimal quarantineQuantity,
                                 String state, UUID withdrawnBy, Instant withdrawnAt, String reason) {}
    private record CustodyRow(UUID id, UUID reservationId, UUID orderId, UUID interventionId,
                              UUID productId, UUID warehouseId, UUID originLocationId,
                              BigDecimal quantityWithdrawn, BigDecimal pendingQuantity,
                              BigDecimal consumedQuantity, BigDecimal returnedQuantity,
                              BigDecimal quarantineQuantity, String state, long version) {}
    public record Movement(UUID id, UUID productId, UUID warehouseId, UUID orderId, UUID interventionId,
                           BigDecimal quantity, String direction, String idempotencyKey) {}
    public record AdjustmentCommand(UUID productId, UUID warehouseId, BigDecimal quantity,
                                    String direction, String reason, String idempotencyKey) {}
}
