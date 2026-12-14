package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.integrations.arca.ArcaGateway.AuthorizeVoucher;
import ar.com.dimensiontech.gestion.integrations.arca.ArcaGateway.AuthorizationResult;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Instant;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

/**
 * Durable, idempotent fiscal issuance orchestration. External calls are deliberately
 * outside database transactions; an uncertain response is reconciled by consultation,
 * never by blindly repeating FECAESolicitar.
 */
@Service
public class ArcaFiscalIssuanceService {
    private static final Duration ARCA_RECONCILIATION_GRACE = Duration.ofMinutes(2);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final JdbcTemplate jdbc;
    private final ArcaGateway gateway;
    private final TransactionTemplate transactions;
    private final ArcaFiscalCatalogService catalogs;

    public ArcaFiscalIssuanceService(JdbcTemplate jdbc, ArcaGateway gateway,
            ArcaFiscalCatalogService catalogs, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.gateway = gateway;
        this.catalogs = catalogs;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public IssuanceResult issue(EmissionCommand command) {
        validate(command);
        String payloadHash = payloadHash(command.voucher());
        IssuanceResult existing = findByIdempotency(command.configurationId(), command.idempotencyKey());
        if (existing != null) {
            requireSamePayload(existing.payloadHash(), payloadHash);
            if ("INCIERTA".equals(existing.status()) || "ENVIANDO".equals(existing.status())) existing = recover(existing.fiscalDocumentId());
            if ("NO_AUTORIZADO".equals(existing.status())) {
                validateInstallationIssuanceGate(command);
                validateFiscalContext(command);
                validateAssociatedDocuments(command);
                catalogs.validate(command.voucher());
                gateway.validateVoucher(command.voucher());
                return retrySameNumber(existing, command, payloadHash);
            }
            return existing;
        }

        validateInstallationIssuanceGate(command);
        validateFiscalContext(command);
        validateAssociatedDocuments(command);
        catalogs.validate(command.voucher());
        gateway.validateVoucher(command.voucher());
        ArcaGateway.LastAuthorizedVoucher remote = gateway.lastAuthorizedVoucher(
                command.arcaPointOfSale(), command.voucher().voucherType());
        Reservation reservation = reserve(command, remote.number(), payloadHash);
        if (!reservation.created()) {
            requireSamePayload(reservation.payloadHash(), payloadHash);
            return result(reservation);
        }

        AuthorizeVoucher request = withReservedNumber(command.voucher(), reservation.number());
        try {
            // Recheck after durable reservation and immediately before the external side effect.
            validateInstallationIssuanceGate(command);
            AuthorizationResult response = gateway.authorize(request);
            persistProviderResult(reservation.id(), response, reservation.id());
            return findById(reservation.id());
        } catch (RuntimeException ex) {
            markUncertain(reservation.id(), safeError(ex), reservation.id());
            return findById(reservation.id());
        }
    }

    /** Read the durable result of a previously issued fiscal document. */
    public IssuanceResult get(UUID fiscalDocumentId) {
        IssuanceResult result = findById(fiscalDocumentId);
        if (result == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comprobante fiscal inexistente");
        }
        return result;
    }

    public FiscalDocumentDetail detail(UUID fiscalDocumentId) {
        List<FiscalDocumentDetail> rows = jdbc.query("""
                SELECT cf.id, cf.tipo_comprobante, cf.numero_comprobante, cf.estado,
                       cf.cae, cf.cae_vencimiento, pv.numero_punto_venta, cfg.ambiente,
                       latest.codigo_error, latest.detalle_error, latest.resultado_consulta,
                       latest.iniciada_en, latest.finalizada_en
                  FROM dimension_tech.comprobantes_fiscales cf
                  JOIN dimension_tech.puntos_venta_fiscales pv ON pv.id = cf.punto_venta_fiscal_id
                  JOIN dimension_tech.configuracion_fiscal cfg ON cfg.id = cf.configuracion_fiscal_id
                  LEFT JOIN LATERAL (
                      SELECT codigo_error, detalle_error, resultado_consulta, iniciada_en, finalizada_en
                        FROM dimension_tech.solicitudes_fiscales
                       WHERE comprobante_fiscal_id = cf.id
                       ORDER BY numero_intento DESC LIMIT 1
                  ) latest ON true
                 WHERE cf.id = ?
                """, (rs, n) -> new FiscalDocumentDetail(
                rs.getObject("id", UUID.class), rs.getString("ambiente"),
                rs.getInt("numero_punto_venta"), rs.getString("tipo_comprobante"),
                rs.getLong("numero_comprobante"), rs.getString("estado"), rs.getString("cae"),
                rs.getDate("cae_vencimiento") == null ? null : rs.getDate("cae_vencimiento").toLocalDate(),
                rs.getString("codigo_error"), rs.getString("detalle_error"),
                rs.getString("resultado_consulta"),
                rs.getTimestamp("iniciada_en") == null ? null : rs.getTimestamp("iniciada_en").toInstant(),
                rs.getTimestamp("finalizada_en") == null ? null : rs.getTimestamp("finalizada_en").toInstant()),
                fiscalDocumentId);
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comprobante fiscal inexistente");
        return rows.get(0);
    }

    /** Reconcile an uncertain request using FECompConsultar; this method never resends it. */
    public IssuanceResult recover(UUID fiscalDocumentId) {
        IssuanceResult current = findById(fiscalDocumentId);
        if (current == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Comprobante fiscal inexistente");
        if (!"INCIERTA".equals(current.status()) && !"ENVIANDO".equals(current.status())) return current;
        FiscalCoordinates coordinates = coordinates(fiscalDocumentId);
        UUID claim = claimRecovery(fiscalDocumentId);
        if (claim == null) return findById(fiscalDocumentId);
        try {
            AuthorizationResult response = gateway.consult(coordinates.pointOfSale(),
                    coordinates.voucherType(), coordinates.number());
            validateProviderResponse(coordinates, response);
            if ("A".equalsIgnoreCase(response.result()) && response.cae() != null
                    && response.cae().matches("[0-9]{14}") && response.caeDueDate() != null) {
                persistProviderResult(fiscalDocumentId, response, claim);
            } else if ("R".equalsIgnoreCase(response.result()) && (response.cae() == null || response.cae().isBlank())) {
                persistProviderResult(fiscalDocumentId, response, claim);
            } else {
                ArcaGateway.LastAuthorizedVoucher last = gateway.lastAuthorizedVoucher(
                        coordinates.pointOfSale(), coordinates.voucherType());
                if (last.pointOfSale() != coordinates.pointOfSale()
                        || last.voucherType() != coordinates.voucherType()) {
                    throw new IllegalStateException("ARCA devolvió coordenadas distintas al conciliar");
                }
                if (last.number() < coordinates.number() && reconciliationGraceElapsed(fiscalDocumentId)) {
                    markNotAuthorized(fiscalDocumentId, response, claim);
                } else {
                    recordConsultation(fiscalDocumentId, response, claim);
                }
            }
        } catch (RuntimeException ex) {
            scheduleRecoveryRetry(fiscalDocumentId, claim, safeError(ex));
        }
        return findById(fiscalDocumentId);
    }

    private void validateInstallationIssuanceGate(EmissionCommand c) {
        if (!installationReady(c.arcaPointOfSale())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Emisión bloqueada: la configuración de ARCA no está verificada y habilitada en el entorno elegido");
        }
    }

    public boolean installationReady(int pointOfSale) {
        Integer ready = jdbc.queryForObject("""
                SELECT count(*)
                  FROM dimension_tech.arca_instalacion_configuracion
                 WHERE id = 1

                   AND emision_habilitada = TRUE
                   AND estado = 'VERIFICADA'
                   AND certificado_verificado = TRUE
                   AND clave_verificada = TRUE
                   AND wsaa_verificado = TRUE
                   AND wsfev1_verificado = TRUE
                   AND certificado_cuit = cuit_emisor
                   AND cuit_emisor IS NOT NULL
                   AND certificado_valido_hasta > now()
                   AND certificado_secret_ref LIKE 'jceks://sha256/%'
                   AND clave_privada_secret_ref LIKE 'jceks://sha256/%'
                   AND punto_venta = ?
                """, Integer.class, pointOfSale);
        return ready != null && ready == 1;
    }

    private void validateFiscalContext(EmissionCommand c) {
        Integer matches = jdbc.queryForObject("""
                SELECT count(*)
                  FROM dimension_tech.configuracion_fiscal cf
                  JOIN dimension_tech.puntos_venta_fiscales pv
                    ON pv.configuracion_fiscal_id = cf.id
                  JOIN dimension_tech.arca_instalacion_configuracion i ON i.id = 1 AND i.cuit_emisor = cf.cuit_emisor
                 WHERE cf.id = ? AND pv.id = ?
                   AND (CASE WHEN lower(cf.ambiente) IN ('produccion','production','prod') THEN 'PRODUCCION' ELSE 'HOMOLOGACION' END) = i.ambiente
                   AND (CASE WHEN lower(pv.ambiente) IN ('produccion','production','prod') THEN 'PRODUCCION' ELSE 'HOMOLOGACION' END) = i.ambiente
                   AND upper(cf.estado) IN ('ACTIVA','ACTIVO','HABILITADA')
                   AND pv.activo = true
                   AND pv.numero_punto_venta = ?
                   AND cf.vigente_desde <= current_date
                   AND (cf.vigente_hasta IS NULL OR cf.vigente_hasta >= current_date)
                   AND pv.vigente_desde <= current_date
                   AND (pv.vigente_hasta IS NULL OR pv.vigente_hasta >= current_date)
                """, Integer.class, c.configurationId(), c.fiscalPointId(), c.arcaPointOfSale());
        if (matches == null || matches != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La configuración y el punto de venta fiscal no están activos en el entorno elegido o no coinciden");
        }
    }

    private void validateAssociatedDocuments(EmissionCommand command) {
        List<ArcaGateway.AssociatedVoucher> associated = command.voucher().associatedVouchers();
        if (associated == null || associated.isEmpty()) return;
        for (ArcaGateway.AssociatedVoucher reference : associated) {
            if (reference.originalFiscalDocumentId() == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Cada comprobante asociado debe identificar su comprobante original registrado");
            }
            Integer matches = jdbc.queryForObject("""
                    SELECT count(*)
                      FROM dimension_tech.comprobantes_fiscales original
                      JOIN dimension_tech.puntos_venta_fiscales pv
                        ON pv.id = original.punto_venta_fiscal_id
                     WHERE original.id = ?
                       AND original.configuracion_fiscal_id = ?
                       AND original.estado = 'AUTORIZADO'
                       AND original.tipo_comprobante::integer = ?
                       AND original.numero_comprobante = ?
                       AND pv.numero_punto_venta = ?
                    """, Integer.class, reference.originalFiscalDocumentId(),
                    command.configurationId(), reference.voucherType(),
                    reference.voucherNumber(), reference.pointOfSale());
            if (matches == null || matches != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "El comprobante asociado no existe, no está autorizado o no coincide con sus datos fiscales");
            }
        }
    }

    // RG 1415, anexo II (RG 5700/2025). The threshold includes the exact limit.
    public static final BigDecimal IDENTIFICATION_LIMIT_ARS = new BigDecimal("10000000");

    public static void validateBuyer(ArcaGateway.AuthorizeVoucher voucher) {
        if (!List.of(1, 6, 11).contains(voucher.voucherType())) return;
        String type = voucher.receiverDocumentType();
        String number = voucher.receiverDocumentNumber();
        boolean consumer = "5".equals(voucher.receiverTaxCondition());
        if ("99".equals(type)) {
            if (!consumer || !"0".equals(number) || voucher.voucherType() == 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Solo Consumidor Final admite documento 99 con número 0 en facturas B y C");
            }
            BigDecimal pesos = "PES".equals(voucher.currency()) ? voucher.totalAmount()
                    : voucher.totalAmount().multiply(voucher.exchangeRate());
            if (pesos.compareTo(IDENTIFICATION_LIMIT_ARS) >= 0) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Por el importe de la factura, identificá al consumidor final con DNI o CUIT");
            }
        } else if (consumer && (!("96".equals(type) && number.matches("[0-9]{7,8}")
                || "80".equals(type) && number.matches("[0-9]{11}")) || number.matches("0+"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresá el DNI o CUIT del consumidor final");
        }
    }

    private void validate(EmissionCommand c) {
        if (c == null || c.configurationId() == null || c.fiscalPointId() == null
                || c.arcaPointOfSale() < 1 || c.idempotencyKey() == null
                || !c.idempotencyKey().matches("[A-Za-z0-9._:-]{8,128}")
                || c.voucher() == null || c.voucher().pointOfSale() != c.arcaPointOfSale()
                || !c.idempotencyKey().equals(c.voucher().idempotencyReference())
                || c.voucher().issueDate() == null || c.voucher().currency() == null || c.voucher().voucherClass() == null
                || c.voucher().exchangeRate() == null || c.voucher().receiverTaxCondition() == null
                || c.voucher().receiverDocumentType() == null || c.voucher().receiverDocumentNumber() == null
                || c.voucher().netAmount() == null || c.voucher().nonTaxedAmount() == null
                || c.voucher().exemptAmount() == null || c.voucher().taxAmount() == null
                || c.voucher().otherTaxAmount() == null || c.voucher().totalAmount() == null
                || (c.voucher().lines() != null && c.voucher().lines().stream().anyMatch(line ->
                    line == null || line.quantity() == null || line.unitPrice() == null
                    || line.taxableBase() == null || line.taxAmount() == null))
                || (c.voucher().associatedVouchers() != null
                    && c.voucher().associatedVouchers().stream().anyMatch(reference ->
                        reference == null || reference.originalFiscalDocumentId() == null
                        || reference.voucherType() < 1 || reference.pointOfSale() < 1
                        || reference.voucherNumber() < 1))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La solicitud fiscal no contiene claves de idempotencia o referencias válidas");
        }
        validateBuyer(c.voucher());
    }

    private Reservation reserve(EmissionCommand c, long remoteLastNumber, String payloadHash) {
        return transactions.execute(status -> reserveInTransaction(c, remoteLastNumber, payloadHash));
    }

    private Reservation reserveInTransaction(EmissionCommand c, long remoteLastNumber, String payloadHash) {
        jdbc.query("SELECT id FROM dimension_tech.arca_instalacion_configuracion WHERE id = 1 FOR SHARE", rs -> null);
        validateInstallationIssuanceGate(c);
        validateFiscalContext(c);
        String voucherType = Integer.toString(c.voucher().voucherType());
        Reservation alreadyCreated = findReservation(c.configurationId(), c.idempotencyKey());
        if (alreadyCreated != null) { requireSamePayload(alreadyCreated.payloadHash(), payloadHash); return alreadyCreated; }
        Long localLast = jdbc.queryForObject("""
                SELECT COALESCE(MAX(numero_comprobante), 0)
                  FROM dimension_tech.comprobantes_fiscales
                 WHERE configuracion_fiscal_id = ? AND punto_venta_fiscal_id = ?
                   AND tipo_comprobante = ?
                """, Long.class, c.configurationId(), c.fiscalPointId(), voucherType);
        long baseline = Math.max(remoteLastNumber, localLast == null ? 0 : localLast);
        jdbc.update("""
                INSERT INTO dimension_tech.secuencias_fiscales
                    (id, configuracion_fiscal_id, punto_venta_fiscal_id, tipo_comprobante,
                     ultimo_numero_reservado, ultimo_numero_informado_arca, actualizado_en)
                VALUES (?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (configuracion_fiscal_id, punto_venta_fiscal_id, tipo_comprobante)
                DO UPDATE SET
                    ultimo_numero_informado_arca = GREATEST(
                        dimension_tech.secuencias_fiscales.ultimo_numero_informado_arca,
                        EXCLUDED.ultimo_numero_informado_arca),
                    ultimo_numero_reservado = GREATEST(
                        dimension_tech.secuencias_fiscales.ultimo_numero_reservado,
                        EXCLUDED.ultimo_numero_reservado),
                    actualizado_en = now()
                """, UUID.randomUUID(), c.configurationId(), c.fiscalPointId(),
                voucherType, baseline, remoteLastNumber);

        Long current = jdbc.queryForObject("""
                SELECT ultimo_numero_reservado
                  FROM dimension_tech.secuencias_fiscales
                 WHERE configuracion_fiscal_id = ? AND punto_venta_fiscal_id = ?
                   AND tipo_comprobante = ?
                 FOR UPDATE
                """, Long.class, c.configurationId(), c.fiscalPointId(), voucherType);
        if (current == null || current == Long.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No se pudo reservar un número fiscal correlativo");
        }
        Reservation afterLock = findReservation(c.configurationId(), c.idempotencyKey());
        if (afterLock != null) { requireSamePayload(afterLock.payloadHash(), payloadHash); return afterLock; }
        Integer inFlight = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.comprobantes_fiscales
                 WHERE configuracion_fiscal_id = ? AND punto_venta_fiscal_id = ?
                   AND tipo_comprobante = ? AND estado IN ('PENDIENTE','ENVIANDO','INCIERTA','RECHAZADO','NO_AUTORIZADO')
                """, Integer.class, c.configurationId(), c.fiscalPointId(), voucherType);
        if (inFlight != null && inFlight > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Hay una emisión fiscal anterior sin confirmar. Debe conciliarse antes de reservar el siguiente número");
        }
        long next = current + 1;
        jdbc.update("""
                UPDATE dimension_tech.secuencias_fiscales
                   SET ultimo_numero_reservado = ?, actualizado_en = now()
                 WHERE configuracion_fiscal_id = ? AND punto_venta_fiscal_id = ?
                   AND tipo_comprobante = ?
                """, next, c.configurationId(), c.fiscalPointId(), voucherType);

        UUID fiscalId = UUID.randomUUID();
        List<Reservation> inserted = jdbc.query("""
                INSERT INTO dimension_tech.comprobantes_fiscales
                    (id, configuracion_fiscal_id, punto_venta_fiscal_id, tipo_comprobante, venta_id,
                     numero_comprobante, fecha_emision, moneda, tipo_cambio, neto, exento,
                     no_gravado, impuestos, total, estado, creado_en,
                     clave_idempotencia, hash_solicitud, ultimo_estado_arca)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ENVIANDO', now(), ?, ?, 'ENVIANDO')
                ON CONFLICT (configuracion_fiscal_id, clave_idempotencia)
                    WHERE clave_idempotencia IS NOT NULL DO NOTHING
                RETURNING id, numero_comprobante, estado, hash_solicitud
                """, (rs, n) -> new Reservation(rs.getObject("id", UUID.class),
                rs.getLong("numero_comprobante"), rs.getString("estado"),
                rs.getString("hash_solicitud"), true),
                fiscalId, c.configurationId(), c.fiscalPointId(), voucherType, c.saleId(), next,
                c.voucher().issueDate(), c.voucher().currency(), c.voucher().exchangeRate(),
                c.voucher().netAmount(), c.voucher().exemptAmount(), c.voucher().nonTaxedAmount(),
                c.voucher().taxAmount(), c.voucher().totalAmount(),
                c.idempotencyKey(), payloadHash);
        if (inserted.isEmpty()) {
            Reservation prior = jdbc.queryForObject("""
                    SELECT id, numero_comprobante, estado, hash_solicitud
                      FROM dimension_tech.comprobantes_fiscales
                     WHERE configuracion_fiscal_id = ? AND clave_idempotencia = ?
                    """, (rs, n) -> new Reservation(rs.getObject("id", UUID.class),
                    rs.getLong("numero_comprobante"), rs.getString("estado"),
                    rs.getString("hash_solicitud"), false), c.configurationId(), c.idempotencyKey());
            return prior;
        }
        Reservation reservation = inserted.get(0);
        for (ArcaGateway.AssociatedVoucher associated : c.voucher().associatedVouchers() == null
                ? List.<ArcaGateway.AssociatedVoucher>of() : c.voucher().associatedVouchers()) {
            jdbc.update("""
                    INSERT INTO dimension_tech.comprobantes_fiscales_relaciones
                        (comprobante_nuevo_id, comprobante_original_id, tipo_comprobante_original,
                         punto_venta_original, numero_original, creado_en)
                    VALUES (?, ?, ?, ?, ?, now())
                    """, fiscalId, associated.originalFiscalDocumentId(), associated.voucherType(),
                    associated.pointOfSale(), associated.voucherNumber());
        }
        jdbc.update("""
                INSERT INTO dimension_tech.solicitudes_fiscales
                    (id, comprobante_fiscal_id, servicio, ambiente, numero_intento,
                     request_saneado, estado, iniciada_en, clave_idempotencia,
                     hash_solicitud, correlacion_id)
                VALUES (?, ?, 'WSFEV1', 'SANDBOX', 1,
                    jsonb_build_object('tipoComprobante', ?, 'puntoVenta', ?,
                        'numero', ?, 'fecha', ?, 'moneda', ?,
                        'neto', ?, 'iva', ?, 'impTrib', ?, 'exento', ?, 'noGravado', ?, 'total', ?,
                        'comprobantesAsociados', ?::jsonb, 'tributos', ?::jsonb),
                    'ENVIANDO', now(), ?, ?, ?)
                """, UUID.randomUUID(), fiscalId, voucherType, c.arcaPointOfSale(), next,
                c.voucher().issueDate().toString(), c.voucher().currency(),
                c.voucher().netAmount(), c.voucher().taxAmount(), c.voucher().otherTaxAmount(),
                c.voucher().exemptAmount(), c.voucher().nonTaxedAmount(), c.voucher().totalAmount(),
                jsonArray(c.voucher().associatedVouchers()), jsonArray(c.voucher().fiscalTaxes()),
                c.idempotencyKey(), payloadHash, UUID.randomUUID());
        jdbc.update("""
                INSERT INTO dimension_tech.arca_recuperaciones
                    (comprobante_fiscal_id, estado, intentos, proximo_intento_en,
                     lease_token, lease_hasta, actualizado_en)
                VALUES (?, 'EMISION_EN_CURSO', 0, now(), ?, now() + interval '10 minutes', now())
                ON CONFLICT (comprobante_fiscal_id) DO NOTHING
                """, fiscalId, fiscalId);
        return reservation;
    }

    private void persistProviderResult(UUID id, AuthorizationResult response) {
        persistProviderResult(id, response, null);
    }

    private void persistProviderResult(UUID id, AuthorizationResult response, UUID recoveryClaim) {
        FiscalCoordinates expected = coordinates(id);
        validateProviderResponse(expected, response);
        boolean approved = "A".equalsIgnoreCase(response.result())
                && response.cae() != null && response.cae().matches("[0-9]{14}")
                && response.caeDueDate() != null;
        boolean rejected = "R".equalsIgnoreCase(response.result()) && (response.cae() == null || response.cae().isBlank());
        String state = approved ? "AUTORIZADO" : rejected ? "RECHAZADO" : "INCIERTA";
        transactions.executeWithoutResult(tx -> {
            if (recoveryClaim != null && !lockRecoveryClaim(id, recoveryClaim)) return;
            jdbc.update("""
                    UPDATE dimension_tech.comprobantes_fiscales
                       SET estado = ?, ultimo_estado_arca = ?, cae = ?, cae_vencimiento = ?,
                           autorizado_en = CASE WHEN ? THEN now() ELSE autorizado_en END,
                           sincronizado_arca_en = now()
                     WHERE id = ?
                    """, state, state, response.cae(), response.caeDueDate(), approved, id);
            jdbc.update("""
                    UPDATE dimension_tech.solicitudes_fiscales
                       SET estado = ?, response_saneada = jsonb_build_object(
                           'resultado', ?, 'numero', ?, 'cae', CAST(? AS text), 'vencimientoCae', CAST(? AS text),
                           'codigoError', CAST(? AS text), 'mensaje', CAST(? AS text)),
                           codigo_error = ?, detalle_error = ?, finalizada_en = now()
                     WHERE comprobante_fiscal_id = ? AND numero_intento = (
                         SELECT max(numero_intento) FROM dimension_tech.solicitudes_fiscales WHERE comprobante_fiscal_id = ?)
                    """, state, response.result(), response.voucherNumber(), response.cae(),
                    response.caeDueDate() == null ? null : response.caeDueDate().toString(),
                    response.errorCode(), safeText(response.sanitizedMessage()),
                    response.errorCode(), safeText(response.sanitizedMessage()), id, id);
            jdbc.update("""
                    UPDATE dimension_tech.arca_recuperaciones
                       SET estado = ?, lease_token = NULL, lease_hasta = NULL,
                           ultimo_resultado = ?, ultimo_error = NULL,
                           proximo_intento_en = now(), actualizado_en = now()
                     WHERE comprobante_fiscal_id = ?
                    """, approved ? "CONCILIADA" : rejected ? "RECHAZADA" : "PENDIENTE",
                    response.result(), id);
        });
    }

    private IssuanceResult retrySameNumber(IssuanceResult existing, EmissionCommand command, String hash) {
        Boolean prepared = transactions.execute(tx -> {
            String state = jdbc.queryForObject("""
                    SELECT estado FROM dimension_tech.comprobantes_fiscales
                     WHERE id = ? FOR UPDATE
                    """, String.class, existing.fiscalDocumentId());
            if (!"NO_AUTORIZADO".equals(state)) return false;
            Integer attempt = jdbc.queryForObject("""
                    SELECT COALESCE(MAX(numero_intento), 0) + 1
                      FROM dimension_tech.solicitudes_fiscales WHERE comprobante_fiscal_id = ?
                    """, Integer.class, existing.fiscalDocumentId());
            jdbc.update("""
                    INSERT INTO dimension_tech.solicitudes_fiscales
                        (id, comprobante_fiscal_id, servicio, ambiente, numero_intento,
                         request_saneado, estado, iniciada_en, clave_idempotencia,
                         hash_solicitud, correlacion_id)
                    VALUES (?, ?, 'WSFEV1', 'SANDBOX', ?,
                        jsonb_build_object('tipoComprobante', ?, 'puntoVenta', ?,
                            'numero', ?, 'fecha', ?, 'moneda', ?,
                            'neto', ?, 'iva', ?, 'impTrib', ?, 'exento', ?, 'noGravado', ?, 'total', ?,
                            'comprobantesAsociados', ?::jsonb, 'tributos', ?::jsonb),
                        'ENVIANDO', now(), ?, ?, ?)
                    """, UUID.randomUUID(), existing.fiscalDocumentId(), attempt,
                    command.voucher().voucherType(), command.arcaPointOfSale(), existing.voucherNumber(),
                    command.voucher().issueDate().toString(), command.voucher().currency(),
                    command.voucher().netAmount(), command.voucher().taxAmount(), command.voucher().otherTaxAmount(),
                    command.voucher().exemptAmount(), command.voucher().nonTaxedAmount(), command.voucher().totalAmount(),
                    jsonArray(command.voucher().associatedVouchers()), jsonArray(command.voucher().fiscalTaxes()),
                    command.idempotencyKey(), hash, UUID.randomUUID());
            jdbc.update("""
                    UPDATE dimension_tech.comprobantes_fiscales
                       SET estado = 'ENVIANDO', ultimo_estado_arca = 'ENVIANDO'
                     WHERE id = ?
                    """, existing.fiscalDocumentId());
            jdbc.update("""
                    UPDATE dimension_tech.arca_recuperaciones
                       SET estado = 'EMISION_EN_CURSO', lease_token = ?,
                           lease_hasta = now() + interval '10 minutes',
                           proximo_intento_en = now(), actualizado_en = now()
                     WHERE comprobante_fiscal_id = ?
                    """, existing.fiscalDocumentId(), existing.fiscalDocumentId());
            return true;
        });
        if (!Boolean.TRUE.equals(prepared)) return findById(existing.fiscalDocumentId());
        try {
            validateInstallationIssuanceGate(command);
            AuthorizationResult immediate = gateway.authorize(
                    withReservedNumber(command.voucher(), existing.voucherNumber()));
            persistProviderResult(existing.fiscalDocumentId(), immediate, existing.fiscalDocumentId());
        } catch (RuntimeException ex) {
            markUncertain(existing.fiscalDocumentId(), safeError(ex), existing.fiscalDocumentId());
        }
        return findById(existing.fiscalDocumentId());
    }

    private boolean reconciliationGraceElapsed(UUID id) {
        java.time.OffsetDateTime started = jdbc.queryForObject("""
                SELECT max(iniciada_en) FROM dimension_tech.solicitudes_fiscales
                 WHERE comprobante_fiscal_id = ?
                """, java.time.OffsetDateTime.class, id);
        return started != null && !started.plus(ARCA_RECONCILIATION_GRACE)
                .isAfter(java.time.OffsetDateTime.now());
    }

    private void markNotAuthorized(UUID id, AuthorizationResult response, UUID recoveryClaim) {
        transactions.executeWithoutResult(tx -> {
            if (!lockRecoveryClaim(id, recoveryClaim)) return;
            jdbc.update("""
                    UPDATE dimension_tech.comprobantes_fiscales
                       SET estado = 'NO_AUTORIZADO', ultimo_estado_arca = 'NO_AUTORIZADO',
                           sincronizado_arca_en = now()
                     WHERE id = ?
                    """, id);
            jdbc.update("""
                    UPDATE dimension_tech.arca_recuperaciones
                       SET estado = 'NO_AUTORIZADA', lease_token = NULL, lease_hasta = NULL,
                           ultimo_resultado = ?, ultimo_error = NULL, actualizado_en = now()
                     WHERE comprobante_fiscal_id = ?
                    """, response.result(), id);
            jdbc.update("""
                    UPDATE dimension_tech.solicitudes_fiscales
                       SET estado = 'NO_AUTORIZADO', resultado_consulta = ?,
                           response_saneada = jsonb_build_object('resultadoConsulta', ?,
                               'numero', ?, 'codigoError', CAST(? AS text), 'mensaje', CAST(? AS text)),
                           finalizada_en = now()
                     WHERE comprobante_fiscal_id = ?
                       AND numero_intento = (SELECT max(numero_intento) FROM dimension_tech.solicitudes_fiscales WHERE comprobante_fiscal_id = ?)
                    """, response.result(), response.result(), response.voucherNumber(),
                    response.errorCode(), safeText(response.sanitizedMessage()), id, id);
        });
    }

    private void markUncertain(UUID id, String reason, UUID recoveryClaim) {
        transactions.executeWithoutResult(tx -> {
            if (!lockRecoveryClaim(id, recoveryClaim)) return;
            jdbc.update("""
                    UPDATE dimension_tech.comprobantes_fiscales
                       SET estado = 'INCIERTA', ultimo_estado_arca = 'INCIERTA'
                     WHERE id = ?
                    """, id);
            jdbc.update("""
                    INSERT INTO dimension_tech.arca_recuperaciones
                        (comprobante_fiscal_id, estado, intentos, proximo_intento_en, actualizado_en)
                    VALUES (?, 'PENDIENTE', 0, now(), now())
                    ON CONFLICT (comprobante_fiscal_id) DO UPDATE
                       SET estado = 'PENDIENTE', lease_token = NULL, lease_hasta = NULL,
                           proximo_intento_en = now(), ultimo_error = ?,
                           actualizado_en = now()
                    """, id, reason);
            jdbc.update("""
                    UPDATE dimension_tech.solicitudes_fiscales
                       SET estado = 'INCIERTA', detalle_error = ?, finalizada_en = now()
                     WHERE comprobante_fiscal_id = ? AND numero_intento = (
                         SELECT max(numero_intento) FROM dimension_tech.solicitudes_fiscales WHERE comprobante_fiscal_id = ?)
                    """, reason, id, id);
        });
    }

    private void recordConsultation(UUID id, AuthorizationResult response, UUID recoveryClaim) {
        transactions.executeWithoutResult(tx -> {
            if (!lockRecoveryClaim(id, recoveryClaim)) return;
            jdbc.update("""
                UPDATE dimension_tech.solicitudes_fiscales
                   SET resultado_consulta = ?, response_saneada = jsonb_build_object(
                       'resultado', ?, 'numero', ?, 'codigoError', CAST(? AS text), 'mensaje', CAST(? AS text))
                 WHERE comprobante_fiscal_id = ? AND numero_intento = (
                     SELECT max(numero_intento) FROM dimension_tech.solicitudes_fiscales WHERE comprobante_fiscal_id = ?)
                """, response.result(), response.result(), response.voucherNumber(),
                response.errorCode(), safeText(response.sanitizedMessage()), id, id);
            jdbc.update("""
                    UPDATE dimension_tech.arca_recuperaciones
                       SET estado = 'PENDIENTE', lease_token = NULL, lease_hasta = NULL,
                           ultimo_resultado = ?, ultimo_error = NULL,
                           proximo_intento_en = now() + interval '30 seconds',
                           actualizado_en = now()
                     WHERE comprobante_fiscal_id = ?
                    """, response.result(), id);
        });
    }

    private UUID claimRecovery(UUID id) {
        UUID token = UUID.randomUUID();
        return transactions.execute(tx -> {
            jdbc.update("""
                    INSERT INTO dimension_tech.arca_recuperaciones
                        (comprobante_fiscal_id, estado, intentos, proximo_intento_en, actualizado_en)
                    VALUES (?, 'PENDIENTE', 0, now(), now())
                    ON CONFLICT (comprobante_fiscal_id) DO NOTHING
                    """, id);
            int claimed = jdbc.update("""
                    UPDATE dimension_tech.arca_recuperaciones
                       SET estado = 'EN_PROCESO', intentos = intentos + 1,
                           ultimo_intento_en = now(), lease_token = ?,
                           lease_hasta = now() + interval '5 minutes', actualizado_en = now()
                     WHERE comprobante_fiscal_id = ?
                       AND estado IN ('PENDIENTE','EMISION_EN_CURSO','EN_PROCESO')
                       AND proximo_intento_en <= now()
                       AND (lease_hasta IS NULL OR lease_hasta < now())
                    """, token, id);
            return claimed == 1 ? token : null;
        });
    }

    private void scheduleRecoveryRetry(UUID id, UUID recoveryClaim, String error) {
        transactions.executeWithoutResult(tx -> jdbc.update("""
                UPDATE dimension_tech.arca_recuperaciones
                   SET estado = 'PENDIENTE', lease_token = NULL, lease_hasta = NULL,
                       ultimo_error = ?, proximo_intento_en = now() +
                           make_interval(secs => LEAST(1800, 30 * power(2, LEAST(intentos, 6)))::integer),
                       actualizado_en = now()
                 WHERE comprobante_fiscal_id = ? AND lease_token = ?
                """, error, id, recoveryClaim));
    }

    private boolean lockRecoveryClaim(UUID id, UUID recoveryClaim) {
        List<UUID> owners = jdbc.query("""
                SELECT lease_token FROM dimension_tech.arca_recuperaciones
                 WHERE comprobante_fiscal_id = ? FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), id);
        return !owners.isEmpty() && recoveryClaim.equals(owners.get(0));
    }

    private void validateProviderResponse(FiscalCoordinates expected, AuthorizationResult response) {
        if (response == null || response.voucherNumber() != expected.number()) {
            throw new IllegalStateException("ARCA devolvió un número de comprobante distinto al reservado");
        }
        if ("A".equalsIgnoreCase(response.result())
                && (response.cae() == null || !response.cae().matches("[0-9]{14}")
                    || response.caeDueDate() == null)) {
            throw new IllegalStateException("ARCA devolvió una autorización sin CAE o vencimiento válido");
        }
        if (!"A".equalsIgnoreCase(response.result()) && response.cae() != null
                && !response.cae().isBlank()) {
            throw new IllegalStateException("ARCA devolvió un CAE para una respuesta no autorizada");
        }
    }

    private Reservation findReservation(UUID configurationId, String key) {
        List<Reservation> rows = jdbc.query("""
                SELECT id, numero_comprobante, estado, hash_solicitud
                  FROM dimension_tech.comprobantes_fiscales
                 WHERE configuracion_fiscal_id = ? AND clave_idempotencia = ?
                """, (rs, n) -> new Reservation(rs.getObject("id", UUID.class),
                rs.getLong("numero_comprobante"), rs.getString("estado"),
                rs.getString("hash_solicitud"), false), configurationId, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private IssuanceResult findByIdempotency(UUID configurationId, String key) {
        List<IssuanceResult> rows = jdbc.query("""
                SELECT id, numero_comprobante, estado, hash_solicitud, cae, cae_vencimiento
                  FROM dimension_tech.comprobantes_fiscales
                 WHERE configuracion_fiscal_id = ? AND clave_idempotencia = ?
                """, (rs, n) -> new IssuanceResult(rs.getObject("id", UUID.class),
                rs.getLong("numero_comprobante"), rs.getString("estado"),
                rs.getString("hash_solicitud"), rs.getString("cae"),
                rs.getDate("cae_vencimiento") == null ? null : rs.getDate("cae_vencimiento").toLocalDate()),
                configurationId, key);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private IssuanceResult findById(UUID id) {
        List<IssuanceResult> rows = jdbc.query("""
                SELECT id, numero_comprobante, estado, hash_solicitud, cae, cae_vencimiento
                  FROM dimension_tech.comprobantes_fiscales WHERE id = ?
                """, (rs, n) -> new IssuanceResult(rs.getObject("id", UUID.class),
                rs.getLong("numero_comprobante"), rs.getString("estado"),
                rs.getString("hash_solicitud"), rs.getString("cae"),
                rs.getDate("cae_vencimiento") == null ? null : rs.getDate("cae_vencimiento").toLocalDate()), id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private FiscalCoordinates coordinates(UUID id) {
        return jdbc.query("""
                SELECT pv.numero_punto_venta, cf.tipo_comprobante::integer,
                       cf.numero_comprobante
                  FROM dimension_tech.comprobantes_fiscales cf
                  JOIN dimension_tech.puntos_venta_fiscales pv ON pv.id = cf.punto_venta_fiscal_id
                  JOIN dimension_tech.configuracion_fiscal cfg ON cfg.id = cf.configuracion_fiscal_id
                  JOIN dimension_tech.arca_instalacion_configuracion i ON i.id = 1 AND i.cuit_emisor = cfg.cuit_emisor
                 WHERE cf.id = ? AND (CASE WHEN lower(cfg.ambiente) IN ('produccion','production','prod') THEN 'PRODUCCION' ELSE 'HOMOLOGACION' END) = i.ambiente
                """, (rs, n) -> new FiscalCoordinates(rs.getInt(1), rs.getInt(2), rs.getLong(3)), id).stream().findFirst().orElseThrow(() ->
                new ResponseStatusException(HttpStatus.CONFLICT, "El comprobante pertenece a otro entorno o CUIT de ARCA"));
    }

    private void requireSamePayload(String existingHash, String incomingHash) {
        if (existingHash == null || !existingHash.equalsIgnoreCase(incomingHash)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La clave de idempotencia ya fue utilizada con datos fiscales diferentes");
        }
    }

    private IssuanceResult result(Reservation r) {
        return new IssuanceResult(r.id(), r.number(), r.status(), r.payloadHash(), null, null);
    }

    private AuthorizeVoucher withReservedNumber(AuthorizeVoucher v, long number) {
        return new AuthorizeVoucher(v.idempotencyReference(), v.concept(), v.pointOfSale(),
                v.voucherType(), number, v.issueDate(), v.currency(), v.exchangeRate(),
                v.voucherClass(), v.receiverTaxCondition(), v.receiverDocumentType(), v.receiverDocumentNumber(),
                v.netAmount(), v.nonTaxedAmount(), v.exemptAmount(), v.taxAmount(),
                v.otherTaxAmount(), v.totalAmount(), v.lines(), v.associatedVouchers(), v.fiscalTaxes());
    }

    private String payloadHash(AuthorizeVoucher v) {
        try {
            StringBuilder canonical = new StringBuilder()
                    .append(v.idempotencyReference()).append('|').append(v.concept()).append('|')
                    .append(v.pointOfSale()).append('|').append(v.voucherType()).append('|')
                    .append(v.issueDate()).append('|').append(v.currency()).append('|')
                    .append(v.exchangeRate().stripTrailingZeros().toPlainString()).append('|')
                    .append(v.voucherClass()).append('|').append(v.receiverTaxCondition()).append('|').append(v.receiverDocumentType()).append('|')
                    .append(v.receiverDocumentNumber()).append('|')
                    .append(v.netAmount().stripTrailingZeros().toPlainString()).append('|')
                    .append(v.nonTaxedAmount().stripTrailingZeros().toPlainString()).append('|')
                    .append(v.exemptAmount().stripTrailingZeros().toPlainString()).append('|')
                    .append(v.taxAmount().stripTrailingZeros().toPlainString()).append('|')
                    .append(v.otherTaxAmount().stripTrailingZeros().toPlainString()).append('|')
                    .append(v.totalAmount().stripTrailingZeros().toPlainString());
            if (v.associatedVouchers() != null) {
                v.associatedVouchers().stream().sorted(java.util.Comparator
                        .comparing((ArcaGateway.AssociatedVoucher a) -> a.originalFiscalDocumentId().toString()))
                        .forEach(a -> canonical.append("|ASOC|").append(a.originalFiscalDocumentId())
                                .append('|').append(a.voucherType()).append('|').append(a.pointOfSale())
                                .append('|').append(a.voucherNumber()));
            }
            if (v.fiscalTaxes() != null) {
                v.fiscalTaxes().stream().sorted(java.util.Comparator.comparingInt(ArcaGateway.FiscalTax::id))
                        .forEach(tax -> canonical.append("|TRIB|").append(tax.id()).append('|')
                                .append(tax.description()).append('|')
                                .append(tax.taxableBase().stripTrailingZeros().toPlainString()).append('|')
                                .append(tax.rate().stripTrailingZeros().toPlainString()).append('|')
                                .append(tax.amount().stripTrailingZeros().toPlainString()));
            }
            if (v.lines() != null) {
                v.lines().stream().sorted(java.util.Comparator
                        .comparingInt(ArcaGateway.VoucherLine::ivaRateId)
                        .thenComparing(line -> line.taxableBase().stripTrailingZeros().toPlainString())
                        .thenComparing(line -> line.taxAmount().stripTrailingZeros().toPlainString()))
                        .forEach(line -> canonical.append('|').append(line.description()).append('|')
                                .append(line.quantity().stripTrailingZeros().toPlainString()).append('|')
                                .append(line.unitPrice().stripTrailingZeros().toPlainString()).append('|')
                                .append(line.taxableBase().stripTrailingZeros().toPlainString()).append('|')
                                .append(line.taxAmount().stripTrailingZeros().toPlainString()).append('|')
                                .append(line.ivaRateId()));
            }
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 no está disponible", ex);
        }
    }

    private String jsonArray(Object values) {
        try {
            return JSON.writeValueAsString(values == null ? List.of() : values);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudo sanear el detalle fiscal para persistirlo", ex);
        }
    }

    private String safeError(RuntimeException ex) {
        return safeText(ex.getMessage() == null ? "Error de comunicación con ARCA" : ex.getMessage());
    }

    private String safeText(String value) {
        if (value == null) return null;
        String sanitized = value.replaceAll("[0-9]{8,11}", "[dato]")
                .replaceAll("[\\p{Cntrl}&&[^\\r\\n\\t]]", " ");
        return sanitized.substring(0, Math.min(240, sanitized.length()));
    }

    public record EmissionCommand(UUID configurationId, UUID fiscalPointId, int arcaPointOfSale,
            String idempotencyKey, AuthorizeVoucher voucher, UUID saleId) {
        public EmissionCommand(UUID configurationId, UUID fiscalPointId, int arcaPointOfSale,
                String idempotencyKey, AuthorizeVoucher voucher) {
            this(configurationId, fiscalPointId, arcaPointOfSale, idempotencyKey, voucher, null);
        }
    }
    public record IssuanceResult(UUID fiscalDocumentId, long voucherNumber, String status,
            String payloadHash, String cae, LocalDate caeDueDate) {}
    public record FiscalDocumentDetail(UUID fiscalDocumentId, String environment, int pointOfSale,
            String voucherType, long voucherNumber, String status, String cae, LocalDate caeDueDate,
            String errorCode, String detailError, String lastArcaResult, Instant requestedAt, Instant finishedAt) {}
    private record Reservation(UUID id, long number, String status, String payloadHash, boolean created) {}
    private record FiscalCoordinates(int pointOfSale, int voucherType, long number) {}
}
