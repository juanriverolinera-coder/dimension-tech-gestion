package ar.com.dimensiontech.gestion.cash;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.integrations.mercadopago.PointPosService;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CashService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    private final PointPosService point;

    public CashService(JdbcTemplate jdbc, AuthService auth, PointPosService point) {
        this.point = point;
        this.jdbc = jdbc;
        this.auth = auth;
    }


    @Transactional(readOnly = true)
    public CashCatalog catalog(SessionUser actor, UUID branchId) {
        if (branchId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sucursal obligatoria");
        List<String> permissions = auth.effectivePermissions(actor, branchId);
        boolean canReadCashCatalog = List.of("caja.ver", "ventas.ver", "ventas.crear")
                .stream().anyMatch(permissions::contains);
        if (!canReadCashCatalog) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "No tenés permiso para consultar las sesiones de caja de esta sucursal");
        }
        List<CashBoxOption> boxes = jdbc.query("""
                SELECT id, codigo, nombre, moneda_base, estado
                  FROM dimension_tech.cajas
                 WHERE sucursal_id = ? AND upper(estado) = 'ACTIVA'
                 ORDER BY (codigo LIKE 'PRINCIPAL-%') DESC, codigo
                """, (rs, row) -> new CashBoxOption(rs.getObject("id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre"), rs.getString("moneda_base").trim(),
                rs.getString("estado")), branchId);
        List<PosOption> positions = jdbc.query("""
                SELECT p.id, p.caja_id, p.codigo, p.nombre
                  FROM dimension_tech.puestos_pos p
                  JOIN dimension_tech.cajas c ON c.id = p.caja_id
                 WHERE p.sucursal_id = ? AND p.activo = true AND c.sucursal_id = p.sucursal_id AND upper(c.estado) = 'ACTIVA'
                 ORDER BY (p.codigo = 'PRINCIPAL') DESC, c.codigo, p.codigo
                """, (rs, row) -> new PosOption(rs.getObject("id", UUID.class),
                rs.getObject("caja_id", UUID.class), rs.getString("codigo"), rs.getString("nombre")), branchId);
        List<PaymentMethodOption> paymentMethods = jdbc.query("""
                SELECT id, codigo, nombre, proveedor, requiere_confirmacion, afecta_caja_fisica
                  FROM dimension_tech.medios_pago
                 WHERE activo = true
                 ORDER BY (codigo = 'EFECTIVO') DESC, nombre
                """, (rs, row) -> new PaymentMethodOption(rs.getObject("id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre"), rs.getString("proveedor"),
                rs.getBoolean("requiere_confirmacion"), rs.getBoolean("afecta_caja_fisica")));
        List<OpenCashSessionOption> openSessions = jdbc.query("""
                SELECT s.id, s.caja_id, s.puesto_pos_id, c.codigo AS caja_codigo,
                       p.codigo AS pos_codigo, s.moneda, s.numero_operativo
                  FROM dimension_tech.caja_sesiones s
                  JOIN dimension_tech.cajas c ON c.id = s.caja_id
                  JOIN dimension_tech.puestos_pos p ON p.id = s.puesto_pos_id
                 WHERE c.sucursal_id = ? AND s.estado = 'ABIERTA'
                 ORDER BY c.codigo, p.codigo
                """, (rs, row) -> new OpenCashSessionOption(rs.getObject("id", UUID.class),
                rs.getObject("caja_id", UUID.class), rs.getObject("puesto_pos_id", UUID.class),
                rs.getString("caja_codigo"), rs.getString("pos_codigo"), rs.getString("moneda").trim(), cashNumber(rs.getLong("numero_operativo"))), branchId);
        boolean canSell = permissions.contains("ventas.crear");
        List<DestinationAccount> accounts = canSell ? jdbc.query("""
                SELECT m.id, t.id, t.nombre, t.codigo, t.moneda
                  FROM dimension_tech.medios_pago m
                  JOIN dimension_tech.medios_pago_cuentas mc ON mc.medio_pago_id = m.id
                  JOIN dimension_tech.tesoreria_cuentas t ON t.id = mc.cuenta_tesoreria_id
                 WHERE m.activo AND mc.activo AND mc.sucursal_id = ? AND NOT m.afecta_caja_fisica
                   AND ((upper(m.codigo) = 'TRANSFERENCIA' AND upper(t.tipo) = 'BANCO')
                     OR (m.codigo = 'MERCADO_PAGO_QR' AND m.proveedor = 'MERCADO_PAGO'
                         AND upper(t.tipo) <> 'CAJA'))
                   AND t.activa AND t.moneda = mc.moneda
                   AND (t.sucursal_id IS NULL OR t.sucursal_id = mc.sucursal_id)
                """, (rs, n) -> new DestinationAccount(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getString(4), rs.getString(5).strip()), branchId) : List.of();
        var qrMethods = paymentMethods.stream().filter(m -> "MERCADO_PAGO_QR".equals(m.code()))
                .map(PaymentMethodOption::id).toList();
        return new CashCatalog(branchId, boxes, positions, paymentMethods, openSessions,
                accounts.stream().filter(a -> !qrMethods.contains(a.paymentMethodId())).toList(),
                accounts.stream().filter(a -> qrMethods.contains(a.paymentMethodId())).toList(),
                canSell ? point.checkoutTerminals(actor, branchId) : List.of());
    }

    @Transactional
    public CashSession openSession(SessionUser actor, OpenSession command) {
        if (command == null || command.boxId() == null || command.posId() == null
                || command.initialFund() == null || command.initialFund().signum() < 0
                || command.initialFund().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Caja, puesto POS y fondo inicial válido son obligatorios");
        }
        Box box = loadBoxForUpdate(command.boxId());
        auth.requirePermission(actor, "caja.abrir", box.branchId());
        if (!"ACTIVA".equals(box.state())) throw new ResponseStatusException(HttpStatus.CONFLICT, "La caja está inactiva");
        Integer posExists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.puestos_pos
                 WHERE id = ? AND caja_id = ? AND sucursal_id = ? AND activo = true
                """, Integer.class, command.posId(), command.boxId(), box.branchId());
        if (posExists == null || posExists == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El puesto POS no pertenece a la caja o está inactivo");
        }
        Integer open = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.caja_sesiones
                 WHERE caja_id = ? AND estado = 'ABIERTA'
                """, Integer.class, command.boxId());
        if (open != null && open > 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "La caja ya tiene una sesión abierta");

        ensureCashAccount(box);
        UUID sessionId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.caja_sesiones
                    (id, caja_id, puesto_pos_id, abierta_por, abierta_en,
                     fondo_inicial, moneda, estado)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'ABIERTA')
                """, sessionId, command.boxId(), command.posId(), actor.userId(),
                Timestamp.from(now), command.initialFund(), box.currency());
        audit(actor.userId(), "CAJA_ABIERTA", sessionId);
        return getInternal(sessionId);
    }

    @Transactional
    public CashMovement createManualMovement(SessionUser actor, UUID sessionId, ManualMovement command) {
        if (command == null || command.amount() == null || command.amount().signum() <= 0
                || command.amount().scale() > 2 || blank(command.direction()) || blank(command.reason())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Importe, sentido y motivo son obligatorios");
        }
        if (!"entrada".equals(command.direction()) && !"salida".equals(command.direction())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El sentido debe ser entrada o salida");
        }
        String key = normalizeKey(command.idempotencyKey());
        SessionScope session = loadSessionForUpdate(sessionId);
        auth.requirePermission(actor, "caja.movimiento", session.branchId());
        if (!"ABIERTA".equals(session.state())) throw new ResponseStatusException(HttpStatus.CONFLICT, "La sesión de caja está cerrada");
        lockIdempotencyKey(key);
        List<ExistingCashMovement> existing = jdbc.query("""
                SELECT tm.id, tm.importe, CASE WHEN tm.sentido = 'ingreso' THEN 'entrada' ELSE 'salida' END AS sentido, tm.moneda, tm.referencia_externa,
                       cm.caja_sesion_id
                  FROM dimension_tech.tesoreria_movimientos tm
                  LEFT JOIN dimension_tech.caja_movimientos cm ON cm.tesoreria_movimiento_id = tm.id
                 WHERE tm.idempotencia = ?
                """, (rs, row) -> new ExistingCashMovement(rs.getObject("id", UUID.class),
                rs.getBigDecimal("importe"), rs.getString("sentido"), rs.getString("moneda").trim(),
                rs.getString("referencia_externa"), rs.getObject("caja_sesion_id", UUID.class)), key);
        if (!existing.isEmpty()) {
            ExistingCashMovement prior = existing.get(0);
            if (!sessionId.equals(prior.sessionId())
                    || prior.amount().compareTo(command.amount()) != 0
                    || !prior.direction().equals(command.direction())
                    || !prior.currency().equals(session.currency())
                    || !java.util.Objects.equals(prior.description(), command.reason().trim())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave de idempotencia ya fue usada con otros datos");
            }
            return new CashMovement(prior.id(), prior.amount(), prior.direction(), prior.currency(), prior.description());
        }
        UUID accountId = ensureCashAccount(session.boxId(), session.currency());
        UUID movementId = UUID.randomUUID();
        Instant now = Instant.now();
        String type = "entrada".equals(command.direction()) ? "INGRESO_MANUAL" : "EGRESO_MANUAL";
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, tipo_movimiento, sentido, importe, moneda,
                     fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, movementId, accountId, type, "entrada".equals(command.direction()) ? "ingreso" : "egreso", command.amount(),
                session.currency(), Timestamp.from(now), command.reason().trim(),
                actor.userId(), Timestamp.from(now), key);
        jdbc.update("""
                INSERT INTO dimension_tech.caja_movimientos
                    (id, caja_id, caja_sesion_id, tesoreria_movimiento_id, tipo_movimiento, creado_en, medio_pago_id)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), session.boxId(), sessionId, movementId, type, Timestamp.from(now),
                cashPaymentMethodId());
        audit(actor.userId(), type, movementId);
        return new CashMovement(movementId, command.amount(), command.direction(),
                session.currency(), command.reason().trim());
    }

    @Transactional
    public CashSession closeSession(SessionUser actor, UUID sessionId, CloseSession command) {
        if (command == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Datos de cierre obligatorios");
        SessionScope session = loadSessionForUpdate(sessionId);
        auth.requirePermission(actor, "caja.cerrar", session.branchId());
        if (!"ABIERTA".equals(session.state())) throw new ResponseStatusException(HttpStatus.CONFLICT, "La sesión ya está cerrada");
        Integer pendingPointPayments = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.operaciones_pago
                 WHERE caja_sesion_id = ? AND proveedor = 'MERCADO_PAGO'
                   AND estado IN ('PENDIENTE_CONFIRMACION', 'RESULTADO_INCIERTO')
                """, Integer.class, sessionId);
        if (pendingPointPayments != null && pendingPointPayments > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se puede cerrar la caja: hay cobros Mercado Pago pendientes de resolución");
        }

        UUID cashMethod = cashPaymentMethodId();
        java.util.Map<UUID, BigDecimal> expected = new java.util.LinkedHashMap<>();
        jdbc.query("""
            SELECT cm.medio_pago_id,
                   COALESCE(SUM(CASE WHEN tm.sentido = 'ingreso' THEN tm.importe ELSE -tm.importe END), 0) AS saldo
              FROM dimension_tech.caja_movimientos cm
              JOIN dimension_tech.tesoreria_movimientos tm ON tm.id = cm.tesoreria_movimiento_id
             WHERE cm.caja_sesion_id = ?
             GROUP BY cm.medio_pago_id
            """, rs -> {
                while (rs.next()) expected.put(rs.getObject("medio_pago_id", UUID.class), rs.getBigDecimal("saldo"));
                return null;
            }, sessionId);
        expected.merge(cashMethod, session.initialFund(), BigDecimal::add);

        java.util.Map<UUID, BigDecimal> counted = new java.util.LinkedHashMap<>();
        if (command.paymentCounts() != null && !command.paymentCounts().isEmpty()) {
            for (PaymentCount count : command.paymentCounts()) {
                if (count == null || count.paymentMethodId() == null || count.amount() == null
                        || count.amount().signum() < 0 || count.amount().scale() > 2
                        || counted.putIfAbsent(count.paymentMethodId(), count.amount()) != null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "Cada medio de pago debe tener un recuento único y un importe válido");
                }
                Integer active = jdbc.queryForObject("""
                    SELECT count(*) FROM dimension_tech.medios_pago WHERE id = ? AND activo = true
                    """, Integer.class, count.paymentMethodId());
                if (active == null || active == 0)
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Medio de pago inexistente o inactivo");
            }
        } else {
            if (command.countedCash() == null || command.countedCash().signum() < 0
                    || command.countedCash().scale() > 2)
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El efectivo contado debe ser un importe válido");
            counted.put(cashMethod, command.countedCash());
        }

        for (UUID methodId : expected.keySet()) {
            if (!counted.containsKey(methodId)) {
                String name = jdbc.queryForObject("SELECT nombre FROM dimension_tech.medios_pago WHERE id = ?",
                        String.class, methodId);
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Falta declarar el recuento del medio de pago " + name);
            }
        }
        java.util.Set<UUID> methods = new java.util.LinkedHashSet<>(expected.keySet());
        methods.addAll(counted.keySet());
        BigDecimal theoretical = BigDecimal.ZERO.setScale(2);
        BigDecimal countedTotal = BigDecimal.ZERO.setScale(2);
        BigDecimal difference = BigDecimal.ZERO.setScale(2);
        List<ClosureDetail> details = new java.util.ArrayList<>();
        for (UUID methodId : methods) {
            BigDecimal expectedAmount = expected.getOrDefault(methodId, BigDecimal.ZERO).setScale(2);
            BigDecimal countedAmount = counted.getOrDefault(methodId, BigDecimal.ZERO).setScale(2);
            BigDecimal methodDifference = countedAmount.subtract(expectedAmount).setScale(2);
            theoretical = theoretical.add(expectedAmount);
            countedTotal = countedTotal.add(countedAmount);
            difference = difference.add(methodDifference);
            details.add(new ClosureDetail(methodId, expectedAmount, countedAmount, methodDifference));
        }
        if (difference.signum() != 0 && blank(command.differenceReason()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Debés indicar el motivo de la diferencia de caja");

        UUID closureId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
            INSERT INTO dimension_tech.caja_cierres
                (id, caja_sesion_id, tipo_cierre, estado, saldo_teorico,
                 saldo_contado, diferencia, cerrado_por, cerrado_en, motivo_diferencia)
            VALUES (?, ?, 'CIERRE', 'CERRADO', ?, ?, ?, ?, ?, ?)
            """, closureId, sessionId, theoretical, countedTotal, difference,
                actor.userId(), Timestamp.from(now), blankToNull(command.differenceReason()));
        for (ClosureDetail detail : details) {
            jdbc.update("""
                INSERT INTO dimension_tech.caja_cierres_detalles
                    (id, cierre_id, moneda, medio_pago_id, saldo_teorico, saldo_contado, diferencia)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), closureId, session.currency(), detail.paymentMethodId(),
                detail.theoretical(), detail.counted(), detail.difference());
        }
        jdbc.update("""
            UPDATE dimension_tech.caja_sesiones
               SET estado = 'CERRADA', cerrada_en = ?, cierre_id = ?
             WHERE id = ?
            """, Timestamp.from(now), closureId, sessionId);
        audit(actor.userId(), "CAJA_CERRADA", closureId);
        return getInternal(sessionId);
    }

    @Transactional(readOnly = true)
    public CashSession getSession(SessionUser actor, UUID sessionId) {
        SessionScope session = loadSession(sessionId);
        auth.requirePermission(actor, "caja.ver", session.branchId());
        return getInternal(sessionId);
    }

    private UUID cashPaymentMethodId() {
        return jdbc.query("""
            SELECT id FROM dimension_tech.medios_pago
             WHERE codigo = 'EFECTIVO' AND activo = true
            """, (rs,n) -> rs.getObject(1, UUID.class)).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                    "Falta configurar el medio de pago EFECTIVO"));
    }

    private BigDecimal theoreticalCash(UUID sessionId, BigDecimal openingFund) {
        BigDecimal movements = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN tm.sentido = 'ingreso' THEN tm.importe ELSE -tm.importe END), 0)
                  FROM dimension_tech.caja_movimientos cm
                  JOIN dimension_tech.tesoreria_movimientos tm ON tm.id = cm.tesoreria_movimiento_id
                 WHERE cm.caja_sesion_id = ?
                """, BigDecimal.class, sessionId);
        return openingFund.add(movements == null ? BigDecimal.ZERO : movements).setScale(2);
    }

    private CashSession getInternal(UUID sessionId) {
        List<SessionData> rows = jdbc.query("""
                SELECT s.id, s.caja_id, s.puesto_pos_id, s.estado, s.fondo_inicial,
                       s.moneda, s.abierta_en, s.cerrada_en, s.numero_operativo
                  FROM dimension_tech.caja_sesiones s
                 WHERE s.id = ?
                """, (rs, row) -> new SessionData(rs.getObject("id", UUID.class),
                rs.getObject("caja_id", UUID.class), rs.getObject("puesto_pos_id", UUID.class),
                rs.getString("estado"), rs.getBigDecimal("fondo_inicial"),
                rs.getString("moneda").trim(), rs.getTimestamp("abierta_en").toInstant(),
                rs.getTimestamp("cerrada_en") == null ? null : rs.getTimestamp("cerrada_en").toInstant(), cashNumber(rs.getLong("numero_operativo"))), sessionId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sesión de caja no encontrada");
        SessionData s = rows.get(0);
        return new CashSession(s.id(), s.boxId(), s.posId(), s.state(), s.initialFund(),
                s.currency(), theoreticalCash(sessionId, s.initialFund()), s.openedAt(), s.closedAt(), s.number());
    }

    private static String cashNumber(long sequence) {
        return String.format(java.util.Locale.ROOT, "CAJ-%06d", sequence);
    }

    private Box loadBoxForUpdate(UUID boxId) {
        List<Box> rows = jdbc.query("""
                SELECT id, sucursal_id, codigo, moneda_base, estado
                  FROM dimension_tech.cajas WHERE id = ? FOR UPDATE
                """, (rs, row) -> new Box(rs.getObject("id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getString("codigo"),
                rs.getString("moneda_base").trim(), rs.getString("estado")), boxId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Caja no encontrada");
        return rows.get(0);
    }

    private SessionScope loadSession(UUID sessionId) {
        List<SessionScope> rows = jdbc.query("""
                SELECT s.caja_id, s.estado, s.fondo_inicial, s.moneda, c.sucursal_id
                  FROM dimension_tech.caja_sesiones s
                  JOIN dimension_tech.cajas c ON c.id = s.caja_id
                 WHERE s.id = ?
                """, (rs, row) -> new SessionScope(rs.getObject("caja_id", UUID.class),
                rs.getString("estado"), rs.getBigDecimal("fondo_inicial"),
                rs.getString("moneda").trim(), rs.getObject("sucursal_id", UUID.class)), sessionId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sesión de caja no encontrada");
        return rows.get(0);
    }

    private SessionScope loadSessionForUpdate(UUID sessionId) {
        List<SessionScope> rows = jdbc.query("""
                SELECT s.caja_id, s.estado, s.fondo_inicial, s.moneda, c.sucursal_id
                  FROM dimension_tech.caja_sesiones s
                  JOIN dimension_tech.cajas c ON c.id = s.caja_id
                 WHERE s.id = ? FOR UPDATE OF s
                """, (rs, row) -> new SessionScope(rs.getObject("caja_id", UUID.class),
                rs.getString("estado"), rs.getBigDecimal("fondo_inicial"),
                rs.getString("moneda").trim(), rs.getObject("sucursal_id", UUID.class)), sessionId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sesión de caja no encontrada");
        return rows.get(0);
    }

    private void ensureCashAccount(Box box) { ensureCashAccount(box.id(), box.currency()); }
    private UUID ensureCashAccount(UUID boxId, String currency) {
        String code = jdbc.queryForObject("SELECT 'CAJA-' || codigo FROM dimension_tech.cajas WHERE id = ?",
                String.class, boxId);
        List<UUID> existing = jdbc.query("""
                SELECT id FROM dimension_tech.tesoreria_cuentas
                 WHERE codigo = ? AND moneda = ? AND activa = true
                """, (rs, row) -> rs.getObject(1, UUID.class), code, currency);
        if (!existing.isEmpty()) return existing.get(0);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_cuentas
                    (id, sucursal_id, codigo, nombre, tipo, moneda, activa)
                SELECT ?, sucursal_id, ?, 'Caja física ' || codigo, 'CAJA', ?, true
                  FROM dimension_tech.cajas WHERE id = ?
                """, id, code, currency, boxId);
        return id;
    }

    private void lockIdempotencyKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key);
    }
    private String normalizeKey(String key) {
        if (blank(key) || key.trim().length() > 128) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Clave de idempotencia obligatoria (máximo 128 caracteres)");
        return key.trim();
    }
    private void audit(UUID actor, String action, UUID entityId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'CAJA', 'caja', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, entityId);
    }
    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }

    private record Box(UUID id, UUID branchId, String code, String currency, String state) {}
    private record ExistingCashMovement(UUID id, BigDecimal amount, String direction, String currency, String description, UUID sessionId) {}
    private record SessionScope(UUID boxId, String state, BigDecimal initialFund, String currency, UUID branchId) {}
    private record SessionData(UUID id, UUID boxId, UUID posId, String state, BigDecimal initialFund, String currency, Instant openedAt, Instant closedAt, String number) {}

    public record CashCatalog(UUID branchId, List<CashBoxOption> boxes, List<PosOption> positions,
                              List<PaymentMethodOption> paymentMethods, List<OpenCashSessionOption> openSessions,
                              List<DestinationAccount> transferAccounts, List<DestinationAccount> qrAccounts,
                              List<PointPosService.CheckoutTerminal> pointTerminals) {}
    public record DestinationAccount(UUID paymentMethodId, UUID accountId, String name, String code, String currency) {}
    public record CashBoxOption(UUID id, String code, String name, String currency, String state) {}
    public record PosOption(UUID id, UUID boxId, String code, String name) {}
    public record PaymentMethodOption(UUID id, String code, String name, String provider,
                                      boolean requiresConfirmation, boolean affectsPhysicalCash) {}
    public record OpenCashSessionOption(UUID id, UUID boxId, UUID posId, String boxCode,
                                        String posCode, String currency, String number) {}

    public record OpenSession(UUID boxId, UUID posId, BigDecimal initialFund) {}
    public record ManualMovement(BigDecimal amount, String direction, String reason, String idempotencyKey) {}
    public record PaymentCount(UUID paymentMethodId, BigDecimal amount) {}
    public record CloseSession(BigDecimal countedCash, String differenceReason, List<PaymentCount> paymentCounts) {
        public CloseSession(BigDecimal countedCash, String differenceReason) {
            this(countedCash, differenceReason, null);
        }
    }
    private record ClosureDetail(UUID paymentMethodId, BigDecimal theoretical, BigDecimal counted, BigDecimal difference) {}
    public record CashMovement(UUID id, BigDecimal amount, String direction, String currency, String description) {}
    public record CashSession(UUID id, UUID boxId, UUID posId, String state, BigDecimal initialFund,
                              String currency, BigDecimal theoreticalCash, Instant openedAt, Instant closedAt, String number) {}
}
