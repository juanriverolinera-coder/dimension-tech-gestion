package ar.com.dimensiontech.gestion.treasury;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BankReconciliationService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public BankReconciliationService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional
    public Reconciliation create(SessionUser actor, CreateCommand c) {
        validate(c);
        auth.requireAdministrator(actor);
        String key = c.idempotencyKey().trim();
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { rs.next(); return null; }, key);
        String payload = payloadHash(c);
        List<UUID> replay = jdbc.query("""
            SELECT id FROM dimension_tech.conciliaciones_bancarias
             WHERE idempotencia = ? AND payload_hash = ?
            """, (rs,n) -> rs.getObject(1, UUID.class), key, payload);
        if (!replay.isEmpty()) return getInternal(replay.get(0));
        Integer reused = jdbc.queryForObject(
            "SELECT count(*) FROM dimension_tech.conciliaciones_bancarias WHERE idempotencia = ?",
            Integer.class, key);
        if (reused != null && reused > 0) throw conflict("La clave idempotente ya fue usada con otros datos");

        BankAccount account = jdbc.query("""
            SELECT id, moneda FROM dimension_tech.tesoreria_cuentas
             WHERE id = ? AND activa = true AND lower(tipo) = 'banco' FOR UPDATE
            """, (rs,n) -> new BankAccount(rs.getObject(1, UUID.class), rs.getString(2).trim()),
            c.accountId()).stream().findFirst().orElseThrow(() -> notFound("Cuenta bancaria no encontrada o inactiva"));
        String currency = c.currency().trim().toUpperCase(java.util.Locale.ROOT);
        if (!account.currency().equalsIgnoreCase(currency)) throw conflict("La moneda del extracto no coincide con la cuenta bancaria");

        BigDecimal statementMovementTotal = c.lines().stream().map(line ->
                "ingreso".equalsIgnoreCase(line.direction()) ? line.amount() : line.amount().negate())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (c.openingBalance().add(statementMovementTotal).compareTo(c.closingBalance()) != 0)
            throw bad("El saldo final del extracto no coincide con el saldo inicial más sus movimientos");

        BigDecimal bookBalance = jdbc.queryForObject("""
            SELECT COALESCE(SUM(CASE WHEN sentido = 'ingreso' THEN importe ELSE -importe END), 0)
              FROM dimension_tech.tesoreria_movimientos
             WHERE cuenta_tesoreria_id = ? AND (fecha_hora AT TIME ZONE 'America/Argentina/Buenos_Aires')::date <= ?
            """, BigDecimal.class, c.accountId(), c.endDate());
        if (bookBalance == null) bookBalance = BigDecimal.ZERO;
        BigDecimal difference = c.closingBalance().subtract(bookBalance);
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO dimension_tech.conciliaciones_bancarias
                (id, cuenta_tesoreria_id, fecha_desde, fecha_hasta, moneda,
                 saldo_inicial_extracto, saldo_final_extracto, saldo_final_libro, diferencia,
                 referencia_extracto, estado, idempotencia, payload_hash, creado_por, creado_en,
                 observaciones)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'BORRADOR', ?, ?, ?, now(), ?)
            """, id, account.id(), c.startDate(), c.endDate(), currency, c.openingBalance(),
                c.closingBalance(), bookBalance, difference, blankNull(c.statementReference()),
                key, payload, actor.userId(), blankNull(c.notes()));

        for (StatementLine line : c.lines().stream()
                .sorted(Comparator.comparing(StatementLine::date).thenComparing(StatementLine::externalKey)).toList()) {
            List<UUID> matches = jdbc.query("""
                SELECT m.id
                  FROM dimension_tech.tesoreria_movimientos m
                 WHERE m.cuenta_tesoreria_id = ? AND m.moneda = ?
                   AND  (m.fecha_hora AT TIME ZONE 'America/Argentina/Buenos_Aires')::date = ? AND m.referencia_externa = ?
                   AND m.importe = ? AND m.sentido = ?
                   AND NOT EXISTS (
                       SELECT 1 FROM dimension_tech.conciliaciones_bancarias_detalles d
                        WHERE d.movimiento_tesoreria_id = m.id
                   )
                 FOR UPDATE
                """, (rs,n) -> rs.getObject(1, UUID.class), account.id(), currency,
                line.date(), line.externalKey(), line.amount(), line.direction().toLowerCase());
            UUID movementId = matches.size() == 1 ? matches.get(0) : null;
            String state = matches.size() == 1 ? "CONCILIADO" : matches.isEmpty() ? "SIN_MOVIMIENTO" : "AMBIGUO";
            jdbc.update("""
                INSERT INTO dimension_tech.conciliaciones_bancarias_detalles
                    (id, conciliacion_id, movimiento_tesoreria_id, clave_externa,
                     fecha_movimiento, descripcion, importe, sentido, estado)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), id, movementId, line.externalKey(), line.date(),
                blankNull(line.description()), line.amount(), line.direction().toLowerCase(), state);
        }
        audit(actor, "CONCILIACION_BANCARIA_CREADA", id);
        return getInternal(id);
    }

    @Transactional
    public Reconciliation matchLine(SessionUser actor, UUID reconciliationId, UUID detailId, UUID movementId) {
        auth.requireAdministrator(actor);
        ReconciliationScope scope = loadForUpdate(reconciliationId);
        if (!"BORRADOR".equals(scope.state())) throw conflict("No se puede modificar una conciliación cerrada");
        StatementDetail detail = jdbc.query("""
            SELECT id, movimiento_tesoreria_id, fecha_movimiento, importe, sentido, estado
              FROM dimension_tech.conciliaciones_bancarias_detalles
             WHERE id = ? AND conciliacion_id = ? FOR UPDATE
            """, (rs,n) -> new StatementDetail(rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class), rs.getDate(3).toLocalDate(), rs.getBigDecimal(4),
                rs.getString(5), rs.getString(6)), detailId, reconciliationId)
            .stream().findFirst().orElseThrow(() -> notFound("Renglón de extracto no encontrado"));
        if (detail.movementId() != null) throw conflict("El renglón ya está conciliado");
        List<UUID> movements = jdbc.query("""
            SELECT id FROM dimension_tech.tesoreria_movimientos
             WHERE id = ? AND cuenta_tesoreria_id = ? AND moneda = ?
               AND (fecha_hora AT TIME ZONE 'America/Argentina/Buenos_Aires')::date = ? AND importe = ? AND sentido = ?
               AND NOT EXISTS (SELECT 1 FROM dimension_tech.conciliaciones_bancarias_detalles WHERE movimiento_tesoreria_id = ?)
             FOR UPDATE
            """, (rs,n) -> rs.getObject(1, UUID.class), movementId, scope.accountId(),
            scope.currency(), detail.date(), detail.amount(), detail.direction(), movementId);
        if (movements.isEmpty()) throw conflict("El movimiento no coincide con cuenta, moneda, fecha, importe o sentido, o ya fue conciliado");
        jdbc.update("""
            UPDATE dimension_tech.conciliaciones_bancarias_detalles
               SET movimiento_tesoreria_id = ?, estado = 'CONCILIADO'
             WHERE id = ?
            """, movementId, detailId);
        audit(actor, "MOVIMIENTO_EXTRACTO_CONCILIADO", reconciliationId);
        return getInternal(reconciliationId);
    }


    @Transactional(readOnly = true)
    public List<MovementCandidate> candidates(SessionUser actor, UUID reconciliationId, UUID detailId) {
        auth.requireAdministrator(actor);
        List<UUID> validDetail = jdbc.query("""
                SELECT d.id
                  FROM dimension_tech.conciliaciones_bancarias c
                  JOIN dimension_tech.conciliaciones_bancarias_detalles d
                    ON d.conciliacion_id = c.id
                 WHERE c.id = ? AND d.id = ? AND c.estado = 'BORRADOR'
                   AND d.movimiento_tesoreria_id IS NULL
                """, (rs, row) -> rs.getObject("id", UUID.class), reconciliationId, detailId);
        if (validDetail.isEmpty()) {
            throw notFound("Renglón pendiente de una conciliación en borrador no encontrado");
        }
        return jdbc.query("""
                SELECT m.id, m.referencia_externa,
                       (m.fecha_hora AT TIME ZONE 'America/Argentina/Buenos_Aires')::date AS fecha,
                       m.importe, m.sentido, m.tipo_movimiento
                  FROM dimension_tech.conciliaciones_bancarias c
                  JOIN dimension_tech.conciliaciones_bancarias_detalles d
                    ON d.conciliacion_id = c.id
                  JOIN dimension_tech.tesoreria_movimientos m
                    ON m.cuenta_tesoreria_id = c.cuenta_tesoreria_id
                   AND m.moneda = c.moneda
                   AND (m.fecha_hora AT TIME ZONE 'America/Argentina/Buenos_Aires')::date = d.fecha_movimiento
                   AND m.importe = d.importe AND m.sentido = d.sentido
                 WHERE c.id = ? AND d.id = ? AND c.estado = 'BORRADOR'
                   AND d.movimiento_tesoreria_id IS NULL
                   AND NOT EXISTS (
                       SELECT 1 FROM dimension_tech.conciliaciones_bancarias_detalles used
                        WHERE used.movimiento_tesoreria_id = m.id
                   )
                 ORDER BY m.fecha_hora, m.id
                 LIMIT 50
                """, (rs, row) -> new MovementCandidate(rs.getObject("id", UUID.class),
                rs.getString("referencia_externa"), rs.getDate("fecha").toLocalDate(),
                rs.getBigDecimal("importe"), rs.getString("sentido"), rs.getString("tipo_movimiento")),
                reconciliationId, detailId);
    }

    @Transactional
    public Reconciliation close(SessionUser actor, UUID reconciliationId) {
        auth.requireAdministrator(actor);
        ReconciliationScope scope = loadForUpdate(reconciliationId);
        if (!"BORRADOR".equals(scope.state())) throw conflict("La conciliación ya fue cerrada");
        Integer unmatched = jdbc.queryForObject("""
            SELECT count(*) FROM dimension_tech.conciliaciones_bancarias_detalles
             WHERE conciliacion_id = ? AND estado <> 'CONCILIADO'
            """, Integer.class, reconciliationId);
        if (unmatched != null && unmatched > 0)
            throw conflict("Hay movimientos del extracto sin conciliar; deben resolverse antes del cierre");
        BigDecimal bookBalance = jdbc.queryForObject("""
            SELECT COALESCE(SUM(CASE WHEN sentido = 'ingreso' THEN importe ELSE -importe END), 0)
              FROM dimension_tech.tesoreria_movimientos
             WHERE cuenta_tesoreria_id = ?
               AND (fecha_hora AT TIME ZONE 'America/Argentina/Buenos_Aires')::date <= ?
            """, BigDecimal.class, scope.accountId(), scope.endDate());
        BigDecimal difference = scope.closingBalance().subtract(bookBalance);
        if (difference.signum() != 0) throw conflict("El saldo del extracto no coincide con el saldo del libro");
        jdbc.update("""
            UPDATE dimension_tech.conciliaciones_bancarias
               SET saldo_final_libro = ?, diferencia = 0, estado = 'CONCILIADA',
                   cerrado_por = ?, cerrado_en = now()
             WHERE id = ?
            """, bookBalance, actor.userId(), reconciliationId);
        audit(actor, "CONCILIACION_BANCARIA_CERRADA", reconciliationId);
        return getInternal(reconciliationId);
    }

    @Transactional(readOnly = true)
    public Reconciliation get(SessionUser actor, UUID id) {
        auth.requireAdministrator(actor);
        return getInternal(id);
    }

    private Reconciliation getInternal(UUID id) {
        ReconciliationHeader h = jdbc.query("""
            SELECT id, cuenta_tesoreria_id, fecha_desde, fecha_hasta, moneda,
                   saldo_inicial_extracto, saldo_final_extracto, saldo_final_libro,
                   diferencia, referencia_extracto, estado
              FROM dimension_tech.conciliaciones_bancarias WHERE id = ?
            """, (rs,n) -> new ReconciliationHeader(rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class), rs.getDate(3).toLocalDate(), rs.getDate(4).toLocalDate(),
                rs.getString(5).trim(), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
                rs.getBigDecimal(9), rs.getString(10), rs.getString(11)), id)
            .stream().findFirst().orElseThrow(() -> notFound("Conciliación no encontrada"));
        List<StatementDetailView> details = jdbc.query("""
            SELECT id, movimiento_tesoreria_id, clave_externa, fecha_movimiento,
                   descripcion, importe, sentido, estado
              FROM dimension_tech.conciliaciones_bancarias_detalles
             WHERE conciliacion_id = ? ORDER BY fecha_movimiento, clave_externa
            """, (rs,n) -> new StatementDetailView(rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class), rs.getString(3), rs.getDate(4).toLocalDate(),
                rs.getString(5), rs.getBigDecimal(6), rs.getString(7), rs.getString(8)), id);
        long matched = details.stream().filter(d -> "CONCILIADO".equals(d.state())).count();
        return new Reconciliation(h.id(), h.accountId(), h.startDate(), h.endDate(), h.currency(),
            h.openingBalance(), h.closingBalance(), h.bookBalance(), h.difference(), h.statementReference(),
            h.state(), details, matched, details.size() - matched);
    }

    private ReconciliationScope loadForUpdate(UUID id) {
        return jdbc.query("""
            SELECT cuenta_tesoreria_id, fecha_hasta, moneda, saldo_final_extracto, estado
              FROM dimension_tech.conciliaciones_bancarias WHERE id = ? FOR UPDATE
            """, (rs,n) -> new ReconciliationScope(rs.getObject(1, UUID.class),
                rs.getDate(2).toLocalDate(), rs.getString(3).trim(), rs.getBigDecimal(4), rs.getString(5)),
            id).stream().findFirst().orElseThrow(() -> notFound("Conciliación no encontrada"));
    }

    private void validate(CreateCommand c) {
        if (c == null || c.accountId() == null || c.startDate() == null || c.endDate() == null
                || c.startDate().isAfter(c.endDate()) || blank(c.currency())
                || !c.currency().trim().matches("[A-Za-z]{3}")
                || c.openingBalance() == null || c.closingBalance() == null
                || c.openingBalance().scale() > 2 || c.closingBalance().scale() > 2
                || blank(c.idempotencyKey()) || c.idempotencyKey().trim().length() > 128
                || c.lines() == null || (c.statementReference() != null && c.statementReference().length() > 128))
            throw bad("Datos de conciliación incompletos o inválidos");
        java.util.HashSet<String> keys = new java.util.HashSet<>();
        for (StatementLine line : c.lines()) {
            if (line == null || blank(line.externalKey()) || line.externalKey().length() > 128
                    || line.date() == null || line.date().isBefore(c.startDate()) || line.date().isAfter(c.endDate())
                    || line.amount() == null || line.amount().signum() <= 0 || line.amount().scale() > 2
                    || blank(line.direction()) || !List.of("ingreso","egreso").contains(line.direction().toLowerCase())
                    || !keys.add(line.externalKey()))
                throw bad("Los renglones del extracto deben tener clave única, fecha, importe y sentido válidos");
        }
    }

    private String payloadHash(CreateCommand c) {
        StringBuilder p = new StringBuilder().append(c.accountId()).append('|').append(c.startDate())
            .append('|').append(c.endDate()).append('|').append(c.currency().trim().toUpperCase())
            .append('|').append(c.openingBalance().toPlainString()).append('|')
            .append(c.closingBalance().toPlainString()).append('|').append(blankNull(c.statementReference()));
        c.lines().stream().sorted(Comparator.comparing(StatementLine::externalKey)).forEach(l ->
            p.append('|').append(l.externalKey()).append(':').append(l.date()).append(':')
                .append(l.amount().toPlainString()).append(':').append(l.direction().toLowerCase())
                .append(':').append(blankNull(l.description())));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(p.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) { throw new IllegalStateException("SHA-256 no disponible", ex); }
    }

    private void audit(SessionUser actor, String action, UUID id) {
        jdbc.update("""
            INSERT INTO dimension_tech.auditoria_eventos
                (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
            VALUES (?, ?, ?, 'TESORERIA', 'conciliaciones_bancarias', ?, 'EXITO', now())
            """, UUID.randomUUID(), actor.userId(), action, id);
    }
    private String blankNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private boolean blank(String s) { return s == null || s.isBlank(); }
    private ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
    private ResponseStatusException conflict(String m) { return new ResponseStatusException(HttpStatus.CONFLICT, m); }
    private ResponseStatusException notFound(String m) { return new ResponseStatusException(HttpStatus.NOT_FOUND, m); }

    public record MovementCandidate(UUID id, String reference, LocalDate date, BigDecimal amount,
                                    String direction, String type) {}

    public record StatementLine(String externalKey, LocalDate date, String description,
                                BigDecimal amount, String direction) {}
    public record CreateCommand(UUID accountId, LocalDate startDate, LocalDate endDate, String currency,
                                BigDecimal openingBalance, BigDecimal closingBalance,
                                String statementReference, String idempotencyKey, String notes,
                                List<StatementLine> lines) {}
    public record StatementDetailView(UUID id, UUID movementId, String externalKey, LocalDate date,
                                      String description, BigDecimal amount, String direction, String state) {}
    public record Reconciliation(UUID id, UUID accountId, LocalDate startDate, LocalDate endDate,
                                 String currency, BigDecimal openingBalance, BigDecimal closingBalance,
                                 BigDecimal bookBalance, BigDecimal difference, String statementReference,
                                 String state, List<StatementDetailView> lines, long matchedCount, long unmatchedCount) {}
    private record BankAccount(UUID id, String currency) {}
    private record ReconciliationScope(UUID accountId, LocalDate endDate, String currency,
                                       BigDecimal closingBalance, String state) {}
    private record StatementDetail(UUID id, UUID movementId, LocalDate date, BigDecimal amount,
                                   String direction, String state) {}
    private record ReconciliationHeader(UUID id, UUID accountId, LocalDate startDate, LocalDate endDate,
                                        String currency, BigDecimal openingBalance, BigDecimal closingBalance,
                                        BigDecimal bookBalance, BigDecimal difference, String statementReference,
                                        String state) {}
}
