package ar.com.dimensiontech.gestion.treasury;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Financial ledger operations. Every bank operation is administrator-only and
 * every confirmed transfer is written as a pair of immutable ledger movements.
 */
@Service
public class TreasuryService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public TreasuryService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional(readOnly = true)
    public List<TreasuryAccount> listAccounts(SessionUser actor, UUID branchId) {
        auth.requireAdministrator(actor);
        return jdbc.query("""
                SELECT id, sucursal_id, codigo, nombre, tipo, moneda, activa
                  FROM dimension_tech.tesoreria_cuentas
                 WHERE (sucursal_id IS NULL OR sucursal_id = ?)
                 ORDER BY tipo, nombre
                """, (rs, row) -> new TreasuryAccount(
                rs.getObject("id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre"), rs.getString("tipo"),
                rs.getString("moneda").trim(), rs.getBoolean("activa")), branchId);
    }

    @Transactional
    public TreasuryAccount createBankAccount(SessionUser actor, CreateBankAccount command) {
        validateAccount(command);
        auth.requireAdministrator(actor);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                    INSERT INTO dimension_tech.tesoreria_cuentas
                        (id, sucursal_id, codigo, nombre, tipo, proveedor, moneda,
                         identificador_externo, referencia_secreto, activa)
                    VALUES (?, ?, ?, ?, 'banco', 'banco', ?, ?, ?, true)
                    """, id, command.branchId(), command.code().trim().toUpperCase(),
                    command.name().trim(), command.currency().trim().toUpperCase(),
                    blankToNull(command.externalReference()), blankToNull(command.secretReference()));
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ya existe una cuenta con ese código");
        }
        audit(actor.userId(), "CUENTA_BANCARIA_CREADA", id);
        return jdbc.queryForObject("""
                SELECT id, sucursal_id, codigo, nombre, tipo, moneda, activa
                  FROM dimension_tech.tesoreria_cuentas WHERE id = ?
                """, (rs, row) -> new TreasuryAccount(
                rs.getObject("id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                rs.getString("codigo"), rs.getString("nombre"), rs.getString("tipo"),
                rs.getString("moneda").trim(), rs.getBoolean("activa")), id);
    }

    /**
     * Moves physical cash from an open cash session into a bank account.
     * The outgoing cash ledger entry, incoming bank entry, transfer and cash
     * operational link are committed or rolled back together.
     */
    @Transactional
    public TreasuryTransfer transferCashToBank(SessionUser actor, CashToBank command) {
        validateTransfer(command);
        auth.requireAdministrator(actor);

        String key = command.idempotencyKey().trim();
        lockIdempotencyKey(key);
        String outgoingKey = digest(key + "|OUT");
        String incomingKey = digest(key + "|IN");

        ExistingTransfer prior = findExisting(outgoingKey);
        if (prior != null) {
            String requestedFingerprint = fingerprint(command, prior.currency());
            if (!requestedFingerprint.equals(prior.reference())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La clave de idempotencia ya fue utilizada con otros datos");
            }
            return prior.toTransfer();
        }

        CashScope cash = loadOpenCashSession(command.cashSessionId());
        if (cash.currency() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La sesión de caja no tiene moneda configurada");
        }
        if (!cash.currency().equalsIgnoreCase(command.currency().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La moneda del depósito debe coincidir con la caja");
        }
        if (command.amount().compareTo(cash.availableBalance()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El depósito supera el efectivo disponible en la caja");
        }
        BankAccount bank = loadBankAccountForUpdate(command.bankAccountId(), cash.branchId());
        if (!bank.currency().equalsIgnoreCase(cash.currency())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La moneda del banco debe coincidir con la caja");
        }
        if (bank.id().equals(cash.cashAccountId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La cuenta de destino debe ser bancaria");
        }

        String reference = fingerprint(command, cash.currency());
        UUID transferId = UUID.randomUUID();
        UUID outgoingId = UUID.randomUUID();
        UUID incomingId = UUID.randomUUID();
        Instant now = Instant.now();
        Timestamp timestamp = Timestamp.from(now);

        jdbc.update("""
                INSERT INTO dimension_tech.transferencias_tesoreria
                    (id, cuenta_origen_id, cuenta_destino_id, importe_origen, moneda_origen,
                     importe_destino, moneda_destino, estado, referencia, creada_por, creada_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'CONFIRMADA', ?, ?, ?)
                """, transferId, cash.cashAccountId(), bank.id(), command.amount(), cash.currency(),
                command.amount(), cash.currency(), reference, actor.userId(), timestamp);

        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, transferencia_id, tipo_movimiento, sentido,
                     importe, moneda, fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, ?, 'transferencia_salida', 'egreso', ?, ?, ?, ?, ?, ?, ?)
                """, outgoingId, cash.cashAccountId(), transferId, command.amount(), cash.currency(),
                timestamp, reference, actor.userId(), timestamp, outgoingKey);

        jdbc.update("""
                INSERT INTO dimension_tech.tesoreria_movimientos
                    (id, cuenta_tesoreria_id, transferencia_id, tipo_movimiento, sentido,
                     importe, moneda, fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
                VALUES (?, ?, ?, 'transferencia_entrada', 'ingreso', ?, ?, ?, ?, ?, ?, ?)
                """, incomingId, bank.id(), transferId, command.amount(), cash.currency(),
                timestamp, reference, actor.userId(), timestamp, incomingKey);

        jdbc.update("""
                INSERT INTO dimension_tech.caja_movimientos
                    (id, caja_id, caja_sesion_id, tesoreria_movimiento_id, tipo_movimiento, creado_en, medio_pago_id)
                VALUES (?, ?, ?, ?, 'RETIRO', ?, ?)
                """, UUID.randomUUID(), cash.boxId(), command.cashSessionId(), outgoingId, timestamp,
                cashPaymentMethodId());

        jdbc.update("""
                UPDATE dimension_tech.transferencias_tesoreria
                   SET movimiento_salida_id = ?, movimiento_entrada_id = ?, confirmada_en = ?
                 WHERE id = ?
                """, outgoingId, incomingId, timestamp, transferId);

        audit(actor.userId(), "DEPOSITO_CAJA_BANCO", transferId);
        return new TreasuryTransfer(transferId, outgoingId, incomingId, cash.cashAccountId(),
                bank.id(), command.amount(), cash.currency(), "CONFIRMADA", now);
    }

    @Transactional
    public TreasuryTransfer transferBetweenBanks(SessionUser actor, BankTransfer command) {
        validateBankTransfer(command);
        auth.requireAdministrator(actor);
        String key = command.idempotencyKey().trim();
        lockIdempotencyKey(key);
        String outKey = digest("BANK_TRANSFER|" + key + "|OUT");
        String inKey = digest("BANK_TRANSFER|" + key + "|IN");
        String requested = digest(bankFingerprint(command));
        List<TreasuryTransfer> replay = jdbc.query("""
            SELECT t.id, t.movimiento_salida_id, t.movimiento_entrada_id,
                   t.cuenta_origen_id, t.cuenta_destino_id, t.importe_origen,
                   t.moneda_origen, t.estado, t.confirmada_en, t.referencia
              FROM dimension_tech.tesoreria_movimientos m
              JOIN dimension_tech.transferencias_tesoreria t ON t.id = m.transferencia_id
             WHERE m.idempotencia = ? AND m.sentido = 'egreso'
            """, (rs,n) -> {
                if (!requested.equals(rs.getString("referencia")))
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "La clave idempotente ya se utilizó con otros datos");
                return new TreasuryTransfer(rs.getObject("id", UUID.class),
                    rs.getObject("movimiento_salida_id", UUID.class),
                    rs.getObject("movimiento_entrada_id", UUID.class),
                    rs.getObject("cuenta_origen_id", UUID.class),
                    rs.getObject("cuenta_destino_id", UUID.class), rs.getBigDecimal("importe_origen"),
                    rs.getString("moneda_origen").trim(), rs.getString("estado"),
                    rs.getTimestamp("confirmada_en") == null ? null : rs.getTimestamp("confirmada_en").toInstant());
            }, outKey);
        if (!replay.isEmpty()) return replay.get(0);

        List<BankAccountScope> accounts = jdbc.query("""
            SELECT id, sucursal_id, moneda, activa, tipo
              FROM dimension_tech.tesoreria_cuentas
             WHERE id IN (?, ?) ORDER BY id FOR UPDATE
            """, (rs,n) -> new BankAccountScope(rs.getObject("id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getString("moneda").trim(),
                rs.getBoolean("activa"), rs.getString("tipo").trim().toLowerCase()), 
            command.sourceAccountId(), command.destinationAccountId());
        if (accounts.size() != 2) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Una de las cuentas no existe");
        BankAccountScope source = accounts.stream().filter(a -> a.id().equals(command.sourceAccountId())).findFirst().orElseThrow();
        BankAccountScope destination = accounts.stream().filter(a -> a.id().equals(command.destinationAccountId())).findFirst().orElseThrow();
        if (!source.active() || !destination.active() || !"banco".equals(source.type()) || !"banco".equals(destination.type()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ambas cuentas deben ser bancarias y estar activas");
        String currency = command.currency().trim().toUpperCase(java.util.Locale.ROOT);
        if (!currency.equalsIgnoreCase(source.currency()) || !currency.equalsIgnoreCase(destination.currency()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Las dos cuentas y la transferencia deben usar la misma moneda");
        BigDecimal balance = bankBalance(source.id());
        if (command.amount().compareTo(balance) > 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La transferencia supera el saldo bancario disponible");

        UUID transferId = UUID.randomUUID();
        UUID outId = UUID.randomUUID();
        UUID inId = UUID.randomUUID();
        Instant now = Instant.now();
        Timestamp ts = Timestamp.from(now);
        jdbc.update("""
            INSERT INTO dimension_tech.transferencias_tesoreria
                (id, cuenta_origen_id, cuenta_destino_id, importe_origen, moneda_origen,
                 importe_destino, moneda_destino, estado, referencia, creada_por, creada_en,
                 movimiento_salida_id, movimiento_entrada_id, confirmada_en)
            VALUES (?, ?, ?, ?, ?, ?, ?, 'CONFIRMADA', ?, ?, ?, ?, ?, ?)
            """, transferId, source.id(), destination.id(), command.amount(), currency,
                command.amount(), currency, requested, actor.userId(), ts, outId, inId, ts);
        jdbc.update("""
            INSERT INTO dimension_tech.tesoreria_movimientos
                (id, cuenta_tesoreria_id, transferencia_id, tipo_movimiento, sentido,
                 importe, moneda, fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
            VALUES (?, ?, ?, 'transferencia_salida', 'egreso', ?, ?, ?, ?, ?, ?, ?)
            """, outId, source.id(), transferId, command.amount(), currency, ts,
                blankToNull(command.reference()), actor.userId(), ts, outKey);
        jdbc.update("""
            INSERT INTO dimension_tech.tesoreria_movimientos
                (id, cuenta_tesoreria_id, transferencia_id, tipo_movimiento, sentido,
                 importe, moneda, fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
            VALUES (?, ?, ?, 'transferencia_entrada', 'ingreso', ?, ?, ?, ?, ?, ?, ?)
            """, inId, destination.id(), transferId, command.amount(), currency, ts,
                blankToNull(command.reference()), actor.userId(), ts, inKey);
        audit(actor.userId(), "TRANSFERENCIA_BANCARIA_CONFIRMADA", transferId);
        return new TreasuryTransfer(transferId, outId, inId, source.id(), destination.id(),
                command.amount(), currency, "CONFIRMADA", now);
    }

    @Transactional
    public TreasuryTransfer reverseBankTransfer(SessionUser actor, UUID transferId, String idempotencyKey) {
        auth.requireAdministrator(actor);
        if (blank(idempotencyKey) || idempotencyKey.trim().length() > 128)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Clave de idempotencia obligatoria");
        String key = idempotencyKey.trim();
        lockIdempotencyKey(key);
        String outKey = digest("BANK_TRANSFER_REVERSAL|" + key + "|OUT");
        List<TreasuryTransfer> replay = jdbc.query("""
            SELECT t.id, t.movimiento_salida_id, t.movimiento_entrada_id,
                   t.cuenta_origen_id, t.cuenta_destino_id, t.importe_origen,
                   t.moneda_origen, t.estado, t.confirmada_en
              FROM dimension_tech.tesoreria_movimientos m
              JOIN dimension_tech.transferencias_tesoreria t ON t.id = m.transferencia_id
             WHERE m.idempotencia = ? AND m.sentido = 'egreso'
            """, (rs,n) -> new TreasuryTransfer(rs.getObject("id", UUID.class),
                rs.getObject("movimiento_salida_id", UUID.class), rs.getObject("movimiento_entrada_id", UUID.class),
                rs.getObject("cuenta_origen_id", UUID.class), rs.getObject("cuenta_destino_id", UUID.class),
                rs.getBigDecimal("importe_origen"), rs.getString("moneda_origen").trim(),
                rs.getString("estado"), rs.getTimestamp("confirmada_en") == null ? null :
                rs.getTimestamp("confirmada_en").toInstant()), outKey);
        if (!replay.isEmpty()) {
            String actualReference = jdbc.queryForObject("""
                SELECT t.referencia FROM dimension_tech.tesoreria_movimientos m
                JOIN dimension_tech.transferencias_tesoreria t ON t.id = m.transferencia_id
                WHERE m.idempotencia = ?
                """, String.class, outKey);
            if (!("REVERSA:" + transferId).equals(actualReference))
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La clave de reversa ya fue usada con otra transferencia");
            return replay.get(0);
        }

        TransferScope original = jdbc.query("""
            SELECT id, cuenta_origen_id, cuenta_destino_id, importe_origen, moneda_origen,
                   estado, movimiento_salida_id, movimiento_entrada_id
              FROM dimension_tech.transferencias_tesoreria WHERE id = ? FOR UPDATE
            """, (rs,n) -> new TransferScope(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class), rs.getBigDecimal(4), rs.getString(5).trim(),
                rs.getString(6), rs.getObject(7, UUID.class), rs.getObject(8, UUID.class)),
            transferId).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Transferencia no encontrada"));
        if (!"CONFIRMADA".equals(original.state()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solo se puede revertir una transferencia confirmada");
        List<BankAccountScope> accounts = jdbc.query("""
            SELECT id, sucursal_id, moneda, activa, tipo
              FROM dimension_tech.tesoreria_cuentas
             WHERE id IN (?, ?) ORDER BY id FOR UPDATE
            """, (rs,n) -> new BankAccountScope(rs.getObject("id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getString("moneda").trim(),
                rs.getBoolean("activa"), rs.getString("tipo").trim().toLowerCase()),
            original.sourceId(), original.destinationId());
        if (accounts.size() != 2) throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pueden bloquear ambas cuentas para la reversa");
        if (bankBalance(original.destinationId()).compareTo(original.amount()) < 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La cuenta destino no tiene saldo suficiente para revertir la transferencia");
        UUID reversalId = UUID.randomUUID();
        UUID outId = UUID.randomUUID();
        UUID inId = UUID.randomUUID();
        Instant now = Instant.now();
        Timestamp ts = Timestamp.from(now);
        jdbc.update("""
            INSERT INTO dimension_tech.transferencias_tesoreria
                (id, cuenta_origen_id, cuenta_destino_id, importe_origen, moneda_origen,
                 importe_destino, moneda_destino, estado, referencia, creada_por, creada_en,
                 movimiento_salida_id, movimiento_entrada_id, confirmada_en)
            VALUES (?, ?, ?, ?, ?, ?, ?, 'CONFIRMADA', ?, ?, ?, ?, ?, ?)
            """, reversalId, original.destinationId(), original.sourceId(), original.amount(),
                original.currency(), original.amount(), original.currency(), "REVERSA:" + transferId,
                actor.userId(), ts, outId, inId, ts);
        jdbc.update("""
            INSERT INTO dimension_tech.tesoreria_movimientos
                (id, cuenta_tesoreria_id, transferencia_id, tipo_movimiento, sentido,
                 importe, moneda, fecha_hora, referencia_externa, movimiento_reversa_id,
                 creado_por, creado_en, idempotencia)
            VALUES (?, ?, ?, 'transferencia_reversa_salida', 'egreso', ?, ?, ?, ?, ?, ?, ?, ?)
            """, outId, original.destinationId(), reversalId, original.amount(), original.currency(),
                ts, "REVERSA:" + transferId, original.incomingMovementId(), actor.userId(), ts, outKey);
        jdbc.update("""
            INSERT INTO dimension_tech.tesoreria_movimientos
                (id, cuenta_tesoreria_id, transferencia_id, tipo_movimiento, sentido,
                 importe, moneda, fecha_hora, referencia_externa, movimiento_reversa_id,
                 creado_por, creado_en, idempotencia)
            VALUES (?, ?, ?, 'transferencia_reversa_entrada', 'ingreso', ?, ?, ?, ?, ?, ?, ?, ?)
            """, inId, original.sourceId(), reversalId, original.amount(), original.currency(),
                ts, "REVERSA:" + transferId, original.outgoingMovementId(), actor.userId(), ts, digest("BANK_TRANSFER_REVERSAL|" + key + "|IN"));
        jdbc.update("UPDATE dimension_tech.transferencias_tesoreria SET estado = 'REVERSADA' WHERE id = ?", transferId);
        audit(actor.userId(), "TRANSFERENCIA_BANCARIA_REVERTIDA", transferId);
        return new TreasuryTransfer(reversalId, outId, inId, original.destinationId(),
                original.sourceId(), original.amount(), original.currency(), "CONFIRMADA", now);
    }

    private UUID cashPaymentMethodId() {
        return jdbc.query("""
            SELECT id FROM dimension_tech.medios_pago
             WHERE codigo = 'EFECTIVO' AND activo = true
            """, (rs,n) -> rs.getObject(1, UUID.class)).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                    "Falta configurar el medio de pago EFECTIVO"));
    }

    private BigDecimal bankBalance(UUID accountId) {
        BigDecimal balance = jdbc.queryForObject("""
            SELECT COALESCE(SUM(CASE WHEN sentido = 'ingreso' THEN importe ELSE -importe END), 0)
              FROM dimension_tech.tesoreria_movimientos
             WHERE cuenta_tesoreria_id = ?
            """, BigDecimal.class, accountId);
        return balance == null ? BigDecimal.ZERO : balance;
    }

    private String bankFingerprint(BankTransfer c) {
        return "ORIGEN:" + c.sourceAccountId() + "|DESTINO:" + c.destinationAccountId()
                + "|IMPORTE:" + c.amount().setScale(2).toPlainString()
                + "|MONEDA:" + c.currency().trim().toUpperCase(java.util.Locale.ROOT)
                + "|REFERENCIA:" + blankToNull(c.reference());
    }

    private void validateBankTransfer(BankTransfer c) {
        if (c == null || c.sourceAccountId() == null || c.destinationAccountId() == null
                || c.sourceAccountId().equals(c.destinationAccountId())
                || c.amount() == null || c.amount().signum() <= 0 || c.amount().scale() > 2
                || blank(c.currency()) || !c.currency().trim().matches("[A-Za-z]{3}")
                || blank(c.idempotencyKey()) || c.idempotencyKey().trim().length() > 128
                || (c.reference() != null && c.reference().length() > 128))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Datos de transferencia bancaria inválidos");
    }

    private CashScope loadOpenCashSession(UUID sessionId) {
        List<CashScope> rows = jdbc.query("""
                SELECT s.id, s.caja_id, s.moneda, s.estado, c.sucursal_id, c.codigo,
                       tc.id AS cash_account_id,
                       s.fondo_inicial + COALESCE((
                           SELECT SUM(CASE WHEN tm.sentido = 'ingreso' THEN tm.importe ELSE -tm.importe END)
                             FROM dimension_tech.caja_movimientos cm
                             JOIN dimension_tech.tesoreria_movimientos tm ON tm.id = cm.tesoreria_movimiento_id
                            WHERE cm.caja_sesion_id = s.id
                       ), 0) AS saldo_disponible
                  FROM dimension_tech.caja_sesiones s
                  JOIN dimension_tech.cajas c ON c.id = s.caja_id
                  JOIN dimension_tech.tesoreria_cuentas tc
                    ON tc.sucursal_id = c.sucursal_id
                   AND tc.codigo = 'CAJA-' || c.codigo
                   AND tc.moneda = s.moneda AND tc.activa = true
                   AND lower(tc.tipo) = 'caja'
                 WHERE s.id = ?
                 FOR UPDATE OF s, tc
                """, (rs, row) -> new CashScope(rs.getObject("id", UUID.class),
                rs.getObject("caja_id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                rs.getObject("cash_account_id", UUID.class), rs.getString("moneda").trim(),
                rs.getString("estado"), rs.getBigDecimal("saldo_disponible")), sessionId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "No se encontró la sesión o la cuenta de tesorería de caja");
        CashScope cash = rows.get(0);
        if (!"ABIERTA".equalsIgnoreCase(cash.state())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La sesión de caja no está abierta");
        }
        return cash;
    }

    private BankAccount loadBankAccountForUpdate(UUID accountId, UUID branchId) {
        List<BankAccount> rows = jdbc.query("""
                SELECT id, moneda FROM dimension_tech.tesoreria_cuentas
                 WHERE id = ? AND activa = true AND lower(tipo) = 'banco'
                   AND (sucursal_id IS NULL OR sucursal_id = ?)
                 FOR UPDATE
                """, (rs, row) -> new BankAccount(rs.getObject("id", UUID.class),
                rs.getString("moneda").trim()), accountId, branchId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Cuenta bancaria inexistente, inactiva o fuera de la sucursal");
        return rows.get(0);
    }

    private ExistingTransfer findExisting(String outgoingKey) {
        List<ExistingTransfer> rows = jdbc.query("""
                SELECT t.id AS transfer_id, tm_out.id AS outgoing_id, tm_in.id AS incoming_id,
                       t.cuenta_origen_id, t.cuenta_destino_id, t.importe_origen, t.moneda_origen,
                       t.estado, t.referencia, t.confirmada_en
                  FROM dimension_tech.tesoreria_movimientos tm_out
                  JOIN dimension_tech.transferencias_tesoreria t ON t.id = tm_out.transferencia_id
                  JOIN dimension_tech.tesoreria_movimientos tm_in
                    ON tm_in.transferencia_id = t.id AND tm_in.sentido = 'ingreso'
                 WHERE tm_out.idempotencia = ? AND tm_out.sentido = 'egreso'
                """, (rs, row) -> new ExistingTransfer(
                rs.getObject("transfer_id", UUID.class), rs.getObject("outgoing_id", UUID.class),
                rs.getObject("incoming_id", UUID.class), rs.getObject("cuenta_origen_id", UUID.class),
                rs.getObject("cuenta_destino_id", UUID.class), rs.getBigDecimal("importe_origen"),
                rs.getString("moneda_origen").trim(), rs.getString("estado"), rs.getString("referencia"),
                rs.getTimestamp("confirmada_en") == null ? null : rs.getTimestamp("confirmada_en").toInstant()),
                outgoingKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void lockIdempotencyKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> { rs.next(); return null; }, key);
    }

    private void audit(UUID actor, String action, UUID entityId) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'TESORERIA', 'transferencias_tesoreria', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor, action, entityId);
    }

    private void validateAccount(CreateBankAccount c) {
        if (c == null || c.branchId() == null || blank(c.code()) || c.code().trim().length() > 32
                || blank(c.name()) || c.name().trim().length() > 100
                || blank(c.currency()) || !c.currency().trim().matches("[A-Za-z]{3}")
                || (c.externalReference() != null && c.externalReference().length() > 128)
                || (c.secretReference() != null && c.secretReference().length() > 128)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Datos de cuenta bancaria inválidos");
        }
    }

    private void validateTransfer(CashToBank c) {
        if (c == null || c.cashSessionId() == null || c.bankAccountId() == null
                || c.amount() == null || c.amount().signum() <= 0 || c.amount().scale() > 2
                || blank(c.currency()) || !c.currency().trim().matches("[A-Za-z]{3}")
                || blank(c.idempotencyKey()) || c.idempotencyKey().trim().length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Datos del depósito inválidos");
        }
    }

    private String fingerprint(CashToBank c, String currency) {
        return "CAJA:" + c.cashSessionId() + "|BANCO:" + c.bankAccountId() + "|IMPORTE:"
                + c.amount().setScale(2).toPlainString() + "|MONEDA:" + currency.toUpperCase();
    }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no disponible", ex);
        }
    }

    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }
    private boolean blank(String value) { return value == null || value.isBlank(); }

    public record BankTransfer(UUID sourceAccountId, UUID destinationAccountId, BigDecimal amount, String currency, String reference, String idempotencyKey) {}
    public record CreateBankAccount(UUID branchId, String code, String name, String currency,
                                    String externalReference, String secretReference) {}
    public record CashToBank(UUID cashSessionId, UUID bankAccountId, BigDecimal amount,
                             String currency, String idempotencyKey) {}
    public record TreasuryAccount(UUID id, UUID branchId, String code, String name,
                                  String type, String currency, boolean active) {}
    public record TreasuryTransfer(UUID id, UUID outgoingMovementId, UUID incomingMovementId,
                                   UUID sourceAccountId, UUID destinationAccountId,
                                   BigDecimal amount, String currency, String state, Instant confirmedAt) {}

    private record CashScope(UUID sessionId, UUID boxId, UUID branchId, UUID cashAccountId,
                             String currency, String state, BigDecimal availableBalance) {}
    private record BankAccount(UUID id, String currency) {}
    private record BankAccountScope(UUID id, UUID branchId, String currency, boolean active, String type) {}
    private record TransferScope(UUID id, UUID sourceId, UUID destinationId, BigDecimal amount, String currency, String state, UUID outgoingMovementId, UUID incomingMovementId) {}
    private record ExistingTransfer(UUID id, UUID outgoingId, UUID incomingId, UUID sourceId,
                                    UUID destinationId, BigDecimal amount, String currency,
                                    String state, String reference, Instant confirmedAt) {
        TreasuryTransfer toTransfer() {
            return new TreasuryTransfer(id, outgoingId, incomingId, sourceId, destinationId,
                    amount, currency, state, confirmedAt);
        }
    }
}
