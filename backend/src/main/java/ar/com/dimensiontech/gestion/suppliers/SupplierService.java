package ar.com.dimensiontech.gestion.suppliers;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.inventory.InventoryService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SupplierService {
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final InventoryService inventory;

    public SupplierService(JdbcTemplate jdbc, AuthService auth, InventoryService inventory) {
        this.jdbc = jdbc;
        this.auth = auth;
        this.inventory = inventory;
    }

    @Transactional
    public Supplier create(SessionUser actor, CreateSupplier c) {
        if (c == null || blank(c.code()) || c.code().trim().length() > 24
                || (c.personId() == null) == (c.organizationId() == null)) {
            throw bad("Código y exactamente una persona u organización son obligatorios");
        }
        auth.requirePermission(actor, "compras.crear", null);
        String code = c.code().trim().toUpperCase(java.util.Locale.ROOT);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                INSERT INTO dimension_tech.proveedores
                    (id, persona_id, organizacion_id, codigo_proveedor, estado,
                     condicion_pago, plazo_pago_dias, moneda_preferida, observaciones,
                     creado_en, actualizado_en)
                VALUES (?, ?, ?, ?, 'ACTIVO', ?, ?, ?, ?, now(), now())
                """, id, c.personId(), c.organizationId(), code, blankNull(c.paymentTerms()),
                    c.paymentDays(), currencyOrNull(c.preferredCurrency()), blankNull(c.notes()));
        } catch (DuplicateKeyException ex) {
            throw conflict("El código de proveedor ya existe");
        }
        audit(actor, "PROVEEDOR_CREADO", "proveedores", id);
        return getInternal(id);
    }

    @Transactional
    public Supplier createCommercial(SessionUser actor, CommercialSupplier data) {
        auth.requirePermission(actor, "compras.crear", null);
        if (blank(data.name())) throw bad("Ingresá el nombre o la razón social del proveedor");
        String cuit = blankNull(data.cuit());
        if (cuit != null) {
            cuit = cuit.replaceAll("[ -]", "");
            if (!cuit.matches("[0-9]{11}")) throw bad("El CUIT debe tener 11 dígitos");
        }
        UUID organizationId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.organizaciones
                    (id, razon_social, tipo_organizacion, cuit, telefono_general, email_general,
                     direccion_linea, pais, estado, creado_en, actualizado_en)
                VALUES (?, ?, 'PROVEEDOR', ?, ?, ?, ?, 'AR', 'ACTIVA', now(), now())
                """, organizationId, data.name().strip(), cuit, blankNull(data.phone()), blankNull(data.email()),
                blankNull(data.address()));
        String code = blank(data.code()) ? "PROV-" + organizationId.toString().replace("-", "").substring(0, 16) : data.code();
        Supplier supplier = create(actor, new CreateSupplier(null, organizationId, code, "CONTADO", 0, "ARS", null));
        jdbc.update("""
                INSERT INTO dimension_tech.proveedor_contactos
                    (proveedor_id, nombre_contacto, email, telefono, es_principal, estado, creado_en)
                VALUES (?, left(?, 160), ?, ?, true, 'ACTIVO', now())
                """, supplier.id(), data.name().strip(), blankNull(data.email()), blankNull(data.phone()));
        return supplier;
    }

    @Transactional(readOnly = true)
    public List<Supplier> list(SessionUser actor) {
        auth.requirePermission(actor, "compras.ver", null);
        return jdbc.query("""
            SELECT p.id, p.codigo_proveedor, p.estado, p.persona_id, p.organizacion_id,
                   COALESCE(NULLIF(trim(o.nombre_fantasia), ''), o.razon_social,
                            trim(pe.nombres || ' ' || pe.apellidos)) AS nombre,
                   p.condicion_pago, p.plazo_pago_dias, p.moneda_preferida
              FROM dimension_tech.proveedores p
              LEFT JOIN dimension_tech.organizaciones o ON o.id = p.organizacion_id
              LEFT JOIN dimension_tech.personas pe ON pe.id = p.persona_id
             ORDER BY nombre, p.codigo_proveedor
            """, (rs, n) -> new Supplier(rs.getObject("id", UUID.class),
                rs.getString("codigo_proveedor"), rs.getString("estado"),
                rs.getObject("persona_id", UUID.class), rs.getObject("organizacion_id", UUID.class),
                rs.getString("nombre"), rs.getString("condicion_pago"),
                optionalInt(rs, "plazo_pago_dias"), rs.getString("moneda_preferida")));
    }

    @Transactional(readOnly = true)
    public Supplier get(SessionUser actor, UUID id) {
        auth.requirePermission(actor, "compras.ver", null);
        return getInternal(id);
    }

    @Transactional
    public Invoice createInvoice(SessionUser actor, UUID supplierId, CreateInvoice c) {
        if (c == null || c.issueDate() == null || blank(c.type()) || blank(c.currency())
                || c.net() == null || c.tax() == null || c.total() == null
                || c.net().signum() < 0 || c.tax().signum() < 0 || c.total().signum() <= 0
                || c.net().scale() > 2 || c.tax().scale() > 2 || c.total().scale() > 2
                || c.total().compareTo(c.net().add(c.tax())) != 0
                || (c.dueDate() != null && c.dueDate().isBefore(c.issueDate()))
                || blank(c.idempotencyKey()) || c.idempotencyKey().trim().length() > 128) {
            throw bad("Datos de factura inválidos: importes, moneda y fechas deben ser coherentes");
        }
        auth.requirePermission(actor, "compras.crear", null);
        ensureSupplier(supplierId);
        String currency = currency(c.currency());
        String idempotencyKey = c.idempotencyKey().trim();
        String requestHash = hash(supplierId + "|" + c.purchaseOrderId() + "|" + c.receiptId()
                + "|" + c.type().trim().toUpperCase() + "|" + c.pointOfSale() + "|" + blankNull(c.number())
                + "|" + c.issueDate() + "|" + c.dueDate() + "|" + currency + "|"
                + c.net().toPlainString() + "|" + c.tax().toPlainString() + "|"
                + c.total().toPlainString() + "|" + c.fileId());
        lockKey(idempotencyKey);
        List<UUID> replay = jdbc.query("""
            SELECT id FROM dimension_tech.proveedor_facturas
             WHERE idempotencia = ? AND payload_hash = ?
            """, (rs,n) -> rs.getObject(1, UUID.class), idempotencyKey, requestHash);
        if (!replay.isEmpty()) return getInvoiceInternal(replay.get(0));
        Integer reusedKey = jdbc.queryForObject(
            "SELECT count(*) FROM dimension_tech.proveedor_facturas WHERE idempotencia = ?",
            Integer.class, idempotencyKey);
        if (reusedKey != null && reusedKey > 0) throw conflict("La clave de idempotencia ya fue usada con otros datos");
        if (c.purchaseOrderId() != null) {
            PurchaseScope order = jdbc.query("""
                SELECT proveedor_id, moneda FROM dimension_tech.ordenes_compra WHERE id = ?
                """, (rs,n) -> new PurchaseScope(rs.getObject(1, UUID.class), rs.getString(2).trim()),
                c.purchaseOrderId()).stream().findFirst()
                .orElseThrow(() -> notFound("Orden de compra no encontrada"));
            if (!order.supplierId().equals(supplierId) || !order.currency().equalsIgnoreCase(currency))
                throw conflict("La orden de compra no corresponde al proveedor o moneda de la factura");
        }
        UUID linkedPurchaseOrderId = c.purchaseOrderId();
        if (c.receiptId() != null) {
            ReceiptInvoiceScope receipt = jdbc.query("""
                SELECT oc.id AS orden_compra_id, oc.proveedor_id, oc.moneda, r.estado
                  FROM dimension_tech.compras_recepciones r
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = r.orden_compra_id
                 WHERE r.id = ?
                """, (rs,n) -> new ReceiptInvoiceScope(rs.getObject("orden_compra_id", UUID.class),
                    rs.getObject("proveedor_id", UUID.class), rs.getString("moneda").trim(),
                    rs.getString("estado")), c.receiptId())
                .stream().findFirst().orElseThrow(() -> notFound("Recepción no encontrada"));
            if (!receipt.supplierId().equals(supplierId))
                throw conflict("La recepción pertenece a otro proveedor");
            if (!"CONFIRMADA".equalsIgnoreCase(receipt.state()))
                throw conflict("La factura solo puede vincularse a una recepción confirmada");
            if (!receipt.currency().equalsIgnoreCase(currency))
                throw conflict("La moneda de la recepción no coincide con la factura");
            if (linkedPurchaseOrderId != null && !linkedPurchaseOrderId.equals(receipt.purchaseOrderId()))
                throw conflict("La recepción no pertenece a la orden de compra indicada");
            linkedPurchaseOrderId = receipt.purchaseOrderId();
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                INSERT INTO dimension_tech.proveedor_facturas
                    (id, proveedor_id, orden_compra_id, recepcion_id, tipo_comprobante,
                     punto_venta, numero_comprobante, fecha_emision, fecha_vencimiento,
                     moneda, neto, impuestos, total, archivo_id, estado_validacion, creado_en,
                     idempotencia, payload_hash)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDIENTE', now(), ?, ?)
                """, id, supplierId, linkedPurchaseOrderId, c.receiptId(), c.type().trim().toUpperCase(),
                c.pointOfSale(), blankNull(c.number()), c.issueDate(), c.dueDate(), currency,
                c.net(), c.tax(), c.total(), c.fileId(), idempotencyKey, requestHash);
        } catch (DuplicateKeyException ex) {
            throw conflict("El comprobante ya está registrado para este proveedor");
        }
        audit(actor, "FACTURA_PROVEEDOR_CREADA", "proveedor_facturas", id);
        return getInvoiceInternal(id);
    }

    @Transactional
    public Invoice validateInvoice(SessionUser actor, UUID invoiceId) {
        InvoiceScope invoice = loadInvoiceForUpdate(invoiceId);
        auth.requirePermission(actor, "compras.aprobar", null);
        if (!"PENDIENTE".equals(invoice.validationState()))
            throw conflict("La factura no está pendiente de validación");
        jdbc.update("""
            UPDATE dimension_tech.proveedor_facturas
               SET estado_validacion = 'VALIDADA', validada_por = ?, validada_en = now()
             WHERE id = ?
            """, actor.userId(), invoiceId);
        UUID documentId = UUID.randomUUID();
        String payableDocumentNumber = "PF-" + invoiceId.toString().replace("-", "").substring(0, 29);
        jdbc.update("""
            INSERT INTO dimension_tech.documentos_cuenta_corriente
                (id, tipo, proveedor_id, proveedor_factura_id, numero_documento,
                 creado_por, fecha_emision, fecha_vencimiento, importe_original,
                 moneda, estado, creado_en)
            VALUES (?, 'deuda_proveedor', ?, ?, ?, ?, ?, ?, ?, ?, 'PENDIENTE', now())
            """, documentId, invoice.supplierId(), invoiceId, payableDocumentNumber,
                actor.userId(), invoice.issueDate(), invoice.dueDate(), invoice.total(), invoice.currency());
        audit(actor, "FACTURA_PROVEEDOR_VALIDADA", "proveedor_facturas", invoiceId);
        return getInvoiceInternal(invoiceId);
    }

    @Transactional
    public SupplierCreditNote createSupplierCreditNote(SessionUser actor, UUID supplierId, UUID returnId,
                                                        CreateSupplierCreditNote command) {
        if (command == null || command.invoiceId() == null || command.issueDate() == null
                || blank(command.number()) || command.number().trim().length() > 32
                || command.pointOfSale() != null && (command.pointOfSale() < 0 || command.pointOfSale() > 99999)
                || command.amount() == null || command.amount().signum() <= 0
                || command.amount().scale() > 2 || blank(command.currency())
                || blank(command.idempotencyKey()) || command.idempotencyKey().trim().length() > 128) {
            throw bad("Factura, fecha, número, importe, moneda y clave idempotente son obligatorios");
        }
        String key = command.idempotencyKey().trim();
        String noteCurrency = currency(command.currency());
        String payload = supplierId + "|" + returnId + "|" + command.invoiceId() + "|"
                + command.issueDate() + "|" + command.number().trim() + "|"
                + command.pointOfSale() + "|" + noteCurrency + "|" + command.amount().toPlainString()
                + "|" + command.fileId();
        String payloadHash = hash(payload);
        auth.requirePermission(actor, "compras.aprobar", null);
        auth.requireAdministrator(actor);
        lockKey(key);
        List<SupplierCreditNote> replay = supplierCreditNoteByKey(key);
        if (!replay.isEmpty()) {
            SupplierCreditNote prior = replay.get(0);
            if (!prior.supplierId().equals(supplierId) || !prior.supplierReturnId().equals(returnId)
                    || !prior.invoiceId().equals(command.invoiceId()) || !prior.payloadHash().equals(payloadHash)) {
                throw conflict("La clave idempotente ya fue utilizada con otros datos");
            }
            return prior;
        }
        SupplierReturnCreditScope returned = jdbc.query("""
                SELECT d.proveedor_id, d.estado, oc.sucursal_id
                  FROM dimension_tech.proveedor_devoluciones d
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = d.orden_compra_id
                 WHERE d.id = ? FOR UPDATE OF d
                """, (rs,n) -> new SupplierReturnCreditScope(rs.getObject(1, UUID.class),
                rs.getString(2), rs.getObject(3, UUID.class)), returnId).stream().findFirst()
                .orElseThrow(() -> notFound("Devolución al proveedor no encontrada"));
        if (!supplierId.equals(returned.supplierId())) throw conflict("La devolución pertenece a otro proveedor");
        if (!"CONFIRMADA".equals(returned.state())) {
            throw conflict("La nota de crédito solo puede registrarse cuando el proveedor confirmó la devolución");
        }
        auth.requirePermission(actor, "compras.aprobar", returned.branchId());
        auth.requireAdministrator(actor);
        InvoiceScope invoice = loadInvoiceForUpdate(command.invoiceId());
        if (!supplierId.equals(invoice.supplierId()) || !"VALIDADA".equals(invoice.validationState())
                || !noteCurrency.equalsIgnoreCase(invoice.currency())) {
            throw conflict("La factura debe estar validada y corresponder al mismo proveedor y moneda");
        }
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("""
                INSERT INTO dimension_tech.proveedor_notas_credito
                    (id, proveedor_id, proveedor_devolucion_id, proveedor_factura_id,
                     tipo_comprobante, punto_venta, numero_comprobante, fecha_emision,
                     moneda, importe_total, archivo_id, estado, idempotencia, payload_hash,
                     creado_por, creado_en)
                VALUES (?, ?, ?, ?, 'NOTA_CREDITO', ?, ?, ?, ?, ?, ?, 'PENDIENTE', ?, ?, ?, now())
                """, id, supplierId, returnId, command.invoiceId(), command.pointOfSale(),
                command.number().trim(), command.issueDate(), noteCurrency, command.amount(),
                command.fileId(), key, payloadHash, actor.userId());
        } catch (DuplicateKeyException ex) {
            throw conflict("La nota de crédito ya fue registrada para este proveedor");
        }
        audit(actor, "NOTA_CREDITO_PROVEEDOR_CREADA", "proveedor_notas_credito", id);
        return supplierCreditNoteInternal(id);
    }

    @Transactional
    public SupplierCreditNote validateSupplierCreditNote(SessionUser actor, UUID creditNoteId) {
        auth.requirePermission(actor, "compras.aprobar", null);
        auth.requireAdministrator(actor);
        UUID supplierReturnId = jdbc.query("""
                SELECT proveedor_devolucion_id FROM dimension_tech.proveedor_notas_credito WHERE id = ?
                """, (rs,n) -> rs.getObject(1, UUID.class), creditNoteId).stream().findFirst()
                .orElseThrow(() -> notFound("Nota de crédito no encontrada"));
        String returnState = jdbc.queryForObject(
                "SELECT estado FROM dimension_tech.proveedor_devoluciones WHERE id = ? FOR UPDATE",
                String.class, supplierReturnId);
        UUID invoiceId = jdbc.query(
                "SELECT proveedor_factura_id FROM dimension_tech.proveedor_notas_credito WHERE id = ?",
                (rs,n) -> rs.getObject(1, UUID.class), creditNoteId).stream().findFirst()
                .orElseThrow(() -> notFound("Nota de crédito no encontrada"));
        loadInvoiceForUpdate(invoiceId);
        SupplierCreditNoteScope note = jdbc.query("""
                SELECT n.proveedor_id, n.proveedor_devolucion_id, n.proveedor_factura_id,
                       n.fecha_emision, n.moneda, n.importe_total, n.estado,
                       f.total, f.estado_validacion
                  FROM dimension_tech.proveedor_notas_credito n
                  JOIN dimension_tech.proveedor_facturas f ON f.id = n.proveedor_factura_id
                 WHERE n.id = ? FOR UPDATE OF n
                """, (rs,n) -> new SupplierCreditNoteScope(rs.getObject("proveedor_id", UUID.class),
                rs.getObject("proveedor_devolucion_id", UUID.class),
                rs.getObject("proveedor_factura_id", UUID.class), rs.getDate("fecha_emision").toLocalDate(),
                rs.getString("moneda").trim(), rs.getBigDecimal("importe_total"), rs.getString("estado"),
                rs.getBigDecimal("total"), rs.getString("estado_validacion")), creditNoteId)
                .stream().findFirst().orElseThrow(() -> notFound("Nota de crédito no encontrada"));
        if (!"PENDIENTE".equals(note.state()) || !"VALIDADA".equals(note.invoiceValidationState())) {
            throw conflict("La nota debe estar pendiente y su factura asociada validada");
        }
        if (!"CONFIRMADA".equals(returnState)) {
            throw conflict("La devolución todavía no está confirmada por el proveedor");
        }
        BigDecimal paid = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN a.reversa_de_id IS NULL THEN a.importe_aplicado
                                         ELSE -original.importe_aplicado END), 0)
                  FROM dimension_tech.proveedor_pagos_aplicaciones a
                  LEFT JOIN dimension_tech.proveedor_pagos_aplicaciones original
                    ON original.id = a.reversa_de_id
                 WHERE a.proveedor_factura_id = ?
                """, BigDecimal.class, note.invoiceId());
        BigDecimal credited = jdbc.queryForObject("""
                SELECT COALESCE(SUM(importe_total), 0)
                  FROM dimension_tech.proveedor_notas_credito
                 WHERE proveedor_factura_id = ? AND estado = 'VALIDADA'
                """, BigDecimal.class, note.invoiceId());
        BigDecimal available = note.invoiceTotal().subtract(paid).subtract(credited).max(BigDecimal.ZERO);
        if (note.amount().compareTo(available) > 0) {
            throw conflict("El importe de la nota supera el saldo pendiente de la factura");
        }
        UUID debtDocumentId = jdbc.query("""
                SELECT id FROM dimension_tech.documentos_cuenta_corriente
                 WHERE proveedor_factura_id = ? AND tipo = 'deuda_proveedor'
                 FOR UPDATE
                """, (rs,n) -> rs.getObject(1, UUID.class), note.invoiceId()).stream().findFirst()
                .orElseThrow(() -> conflict("La factura no tiene documento de deuda en cuenta corriente"));
        UUID creditDocumentId = UUID.randomUUID();
        String creditDocumentNumber = "NCP-" + creditNoteId.toString().replace("-", "").substring(0, 28);
        jdbc.update("""
                INSERT INTO dimension_tech.documentos_cuenta_corriente
                    (id, tipo, proveedor_id, numero_documento, creado_por,
                     documento_relacionado_id, fecha_emision, importe_original,
                     moneda, estado, creado_en)
                VALUES (?, 'credito_proveedor', ?, ?, ?, ?, ?, ?, ?, 'PENDIENTE', now())
                """, creditDocumentId, note.supplierId(), creditDocumentNumber, actor.userId(),
                debtDocumentId, note.issueDate(), note.amount(), note.currency());
        jdbc.update("""
                UPDATE dimension_tech.proveedor_notas_credito
                   SET estado = 'VALIDADA', documento_cc_id = ?, validado_por = ?, validado_en = now()
                 WHERE id = ? AND estado = 'PENDIENTE'
                """, creditDocumentId, actor.userId(), creditNoteId);
        refreshSupplierInvoiceDocumentState(note.invoiceId());
        audit(actor, "NOTA_CREDITO_PROVEEDOR_VALIDADA", "proveedor_notas_credito", creditNoteId);
        return supplierCreditNoteInternal(creditNoteId);
    }

    @Transactional
    public SupplierCreditNote reverseSupplierCreditNote(SessionUser actor, UUID creditNoteId, String idempotencyKey) {
        auth.requirePermission(actor, "compras.aprobar", null);
        auth.requireAdministrator(actor);
        if (blank(idempotencyKey) || idempotencyKey.trim().length() > 128)
            throw bad("Clave de idempotencia obligatoria");
        String key = idempotencyKey.trim();
        lockKey(key);
        UUID supplierReturnId = jdbc.query("""
                SELECT proveedor_devolucion_id FROM dimension_tech.proveedor_notas_credito WHERE id = ?
                """, (rs,n) -> rs.getObject(1, UUID.class), creditNoteId).stream().findFirst()
                .orElseThrow(() -> notFound("Nota de crédito no encontrada"));
        jdbc.queryForObject("SELECT id FROM dimension_tech.proveedor_devoluciones WHERE id = ? FOR UPDATE",
                UUID.class, supplierReturnId);
        UUID invoiceId = jdbc.query("""
                SELECT proveedor_factura_id FROM dimension_tech.proveedor_notas_credito WHERE id = ?
                """, (rs,n) -> rs.getObject(1, UUID.class), creditNoteId).stream().findFirst()
                .orElseThrow(() -> notFound("Nota de crédito no encontrada"));
        InvoiceScope invoice = loadInvoiceForUpdate(invoiceId);
        SupplierCreditNoteScope note = jdbc.query("""
                SELECT n.proveedor_id, n.proveedor_devolucion_id, n.proveedor_factura_id,
                       n.fecha_emision, n.moneda, n.importe_total, n.estado,
                       f.total, f.estado_validacion
                  FROM dimension_tech.proveedor_notas_credito n
                  JOIN dimension_tech.proveedor_facturas f ON f.id = n.proveedor_factura_id
                 WHERE n.id = ? FOR UPDATE OF n
                """, (rs,n) -> new SupplierCreditNoteScope(rs.getObject("proveedor_id", UUID.class),
                rs.getObject("proveedor_devolucion_id", UUID.class),
                rs.getObject("proveedor_factura_id", UUID.class), rs.getDate("fecha_emision").toLocalDate(),
                rs.getString("moneda").trim(), rs.getBigDecimal("importe_total"), rs.getString("estado"),
                rs.getBigDecimal("total"), rs.getString("estado_validacion")), creditNoteId)
                .stream().findFirst().orElseThrow(() -> notFound("Nota de crédito no encontrada"));
        List<CreditNoteReversal> replay = jdbc.query("""
                SELECT id, reversa_idempotencia FROM dimension_tech.proveedor_notas_credito
                 WHERE id = ? AND estado = 'REVERSADA'
                """, (rs,n) -> new CreditNoteReversal(rs.getObject(1, UUID.class), rs.getString(2)), creditNoteId);
        if (!replay.isEmpty()) {
            if (!key.equals(replay.get(0).idempotencyKey()))
                throw conflict("La nota ya fue reversada con otra operación");
            return supplierCreditNoteInternal(creditNoteId);
        }
        if (!"VALIDADA".equals(note.state()))
            throw conflict("Solo se puede reversar una nota de crédito validada");
        List<CreditNoteReversal> keyReplay = jdbc.query("""
                SELECT id, reversa_idempotencia FROM dimension_tech.proveedor_notas_credito
                 WHERE reversa_idempotencia = ?
                """, (rs,n) -> new CreditNoteReversal(rs.getObject(1, UUID.class), rs.getString(2)), key);
        if (!keyReplay.isEmpty())
            throw conflict("La clave idempotente ya fue utilizada para otra nota de crédito");
        BigDecimal paid = jdbc.queryForObject("""
                SELECT COALESCE(SUM(CASE WHEN a.reversa_de_id IS NULL THEN a.importe_aplicado
                                         ELSE -original.importe_aplicado END), 0)
                  FROM dimension_tech.proveedor_pagos_aplicaciones a
                  LEFT JOIN dimension_tech.proveedor_pagos_aplicaciones original
                    ON original.id = a.reversa_de_id
                 WHERE a.proveedor_factura_id = ?
                """, BigDecimal.class, invoiceId);
        BigDecimal otherCredits = jdbc.queryForObject("""
                SELECT COALESCE(SUM(importe_total), 0)
                  FROM dimension_tech.proveedor_notas_credito
                 WHERE proveedor_factura_id = ? AND estado = 'VALIDADA' AND id <> ?
                """, BigDecimal.class, invoiceId, creditNoteId);
        if (paid.add(otherCredits).compareTo(invoice.total()) > 0)
            throw conflict("No se puede reversar: existen pagos o créditos posteriores que exceden el saldo recuperable");
        UUID originalCreditDocumentId = jdbc.query("""
                SELECT documento_cc_id FROM dimension_tech.proveedor_notas_credito WHERE id = ?
                """, (rs,n) -> rs.getObject(1, UUID.class), creditNoteId).stream().findFirst()
                .orElseThrow(() -> conflict("La nota no tiene documento contable original"));
        UUID reversalDocumentId = UUID.randomUUID();
        String reversalNumber = "RNC-" + creditNoteId.toString().replace("-", "").substring(0, 28);
        jdbc.update("""
                INSERT INTO dimension_tech.documentos_cuenta_corriente
                    (id, tipo, proveedor_id, numero_documento, creado_por,
                     documento_relacionado_id, fecha_emision, importe_original,
                     moneda, estado, creado_en)
                VALUES (?, 'debito_proveedor', ?, ?, ?, ?, CURRENT_DATE, ?, ?, 'PENDIENTE', now())
                """, reversalDocumentId, note.supplierId(), reversalNumber, actor.userId(),
                originalCreditDocumentId, note.amount(), note.currency());
        jdbc.update("""
                UPDATE dimension_tech.proveedor_notas_credito
                   SET estado = 'REVERSADA', reversa_documento_cc_id = ?,
                       reversada_por = ?, reversada_en = now(), reversa_idempotencia = ?
                 WHERE id = ? AND estado = 'VALIDADA'
                """, reversalDocumentId, actor.userId(), key, creditNoteId);
        refreshSupplierInvoiceDocumentState(invoiceId);
        audit(actor, "NOTA_CREDITO_PROVEEDOR_REVERSADA", "proveedor_notas_credito", creditNoteId);
        return supplierCreditNoteInternal(creditNoteId);
    }

    @Transactional(readOnly = true)
    public List<SupplierCreditNote> supplierCreditNotes(SessionUser actor, UUID supplierId) {
        auth.requirePermission(actor, "compras.ver", null);
        ensureSupplier(supplierId);
        return jdbc.query("""
                SELECT id FROM dimension_tech.proveedor_notas_credito
                 WHERE proveedor_id = ? ORDER BY creado_en DESC, id
                """, (rs,n) -> rs.getObject(1, UUID.class), supplierId).stream()
                .map(this::supplierCreditNoteInternal).toList();
    }

    @Transactional(readOnly = true)
    public List<Invoice> invoices(SessionUser actor, UUID supplierId) {
        auth.requirePermission(actor, "compras.ver", null);
        ensureSupplier(supplierId);
        return jdbc.query("""
            SELECT id, proveedor_id, orden_compra_id, recepcion_id, tipo_comprobante,
                   punto_venta, numero_comprobante, fecha_emision, fecha_vencimiento,
                   moneda, neto, impuestos, total, estado_validacion
              FROM dimension_tech.proveedor_facturas WHERE proveedor_id = ?
             ORDER BY fecha_emision DESC, creado_en DESC
            """, (rs,n) -> mapInvoice(rs), supplierId);
    }

    @Transactional(readOnly = true)
    public List<PayableBalance> account(SessionUser actor, UUID supplierId) {
        auth.requirePermission(actor, "compras.ver", null);
        ensureSupplier(supplierId);
        return jdbc.query("""
            SELECT f.id AS invoice_id, f.tipo_comprobante, f.numero_comprobante,
                   f.fecha_emision, f.fecha_vencimiento, f.moneda, f.total,
                   COALESCE((
                       SELECT SUM(CASE WHEN a.reversa_de_id IS NULL THEN a.importe_aplicado
                                       ELSE -original.importe_aplicado END)
                         FROM dimension_tech.proveedor_pagos_aplicaciones a
                         LEFT JOIN dimension_tech.proveedor_pagos_aplicaciones original
                           ON original.id = a.reversa_de_id
                        WHERE a.proveedor_factura_id = f.id
                   ), 0) AS paid,
                   COALESCE((
                       SELECT SUM(n.importe_total)
                         FROM dimension_tech.proveedor_notas_credito n
                        WHERE n.proveedor_factura_id = f.id AND n.estado = 'VALIDADA'
                   ), 0) AS credited
              FROM dimension_tech.proveedor_facturas f
             WHERE f.proveedor_id = ? AND f.estado_validacion = 'VALIDADA'
             ORDER BY f.fecha_vencimiento NULLS LAST, f.fecha_emision
            """, (rs,n) -> {
                BigDecimal total = rs.getBigDecimal("total");
                BigDecimal paid = rs.getBigDecimal("paid");
                BigDecimal credited = rs.getBigDecimal("credited");
                return new PayableBalance(rs.getObject("invoice_id", UUID.class),
                    rs.getString("tipo_comprobante"), rs.getString("numero_comprobante"),
                    rs.getDate("fecha_emision").toLocalDate(),
                    rs.getDate("fecha_vencimiento") == null ? null : rs.getDate("fecha_vencimiento").toLocalDate(),
                    rs.getString("moneda").trim(), total, paid, credited,
                    total.subtract(paid).subtract(credited).max(BigDecimal.ZERO));
            }, supplierId);
    }

    @Transactional
    public SupplierPayment requestPayment(SessionUser actor, UUID supplierId, CreatePayment c) {
        if (c == null || c.amount() == null || c.amount().signum() <= 0 || c.amount().scale() > 2
                || c.scheduledDate() == null || blank(c.currency())
                || blank(c.idempotencyKey()) || c.idempotencyKey().trim().length() > 128)
            throw bad("Importe, moneda, fecha programada y clave idempotente son obligatorios");
        auth.requirePermission(actor, "compras.crear", null);
        ensureSupplier(supplierId);
        String paymentCurrency = currency(c.currency());
        String key = c.idempotencyKey().trim();
        String requestHash = hash(supplierId + "|" + c.amount().toPlainString() + "|"
                + paymentCurrency + "|" + c.scheduledDate() + "|" + blankNull(c.notes()));
        lockKey(key);
        List<UUID> replay = jdbc.query("""
            SELECT id FROM dimension_tech.proveedor_pagos WHERE idempotencia = ? AND payload_hash = ?
            """, (rs,n) -> rs.getObject(1, UUID.class), key, requestHash);
        if (!replay.isEmpty()) return paymentInternal(replay.get(0));
        Integer reusedKey = jdbc.queryForObject(
            "SELECT count(*) FROM dimension_tech.proveedor_pagos WHERE idempotencia = ?",
            Integer.class, key);
        if (reusedKey != null && reusedKey > 0) throw conflict("La clave de idempotencia ya fue usada con otros datos");
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO dimension_tech.proveedor_pagos
                (id, proveedor_id, estado, importe, moneda, fecha_programada, solicitado_por,
                 observaciones, idempotencia, payload_hash)
            VALUES (?, ?, 'SOLICITADO', ?, ?, ?, ?, ?, ?, ?)
            """, id, supplierId, c.amount(), paymentCurrency, c.scheduledDate(),
                actor.userId(), blankNull(c.notes()), key, requestHash);
        audit(actor, "PAGO_PROVEEDOR_SOLICITADO", "proveedor_pagos", id);
        return paymentInternal(id);
    }

    @Transactional
    public SupplierPayment approvePayment(SessionUser actor, UUID paymentId) {
        auth.requireAdministrator(actor);
        PaymentScope p = loadPaymentForUpdate(paymentId);
        if (!"SOLICITADO".equals(p.state())) throw conflict("Solo se puede aprobar un pago solicitado");
        jdbc.update("""
            UPDATE dimension_tech.proveedor_pagos SET estado = 'APROBADO', aprobado_por = ?
             WHERE id = ?
            """, actor.userId(), paymentId);
        audit(actor, "PAGO_PROVEEDOR_APROBADO", "proveedor_pagos", paymentId);
        return paymentInternal(paymentId);
    }

    /** Records a payment already executed and verified by an administrator; it does not initiate a bank transfer. */
    @Transactional
    public SupplierPayment confirmPayment(SessionUser actor, UUID paymentId, ConfirmPayment c) {
        auth.requireAdministrator(actor);
        if (c == null || c.treasuryAccountId() == null || blank(c.externalReference())
                || c.externalReference().trim().length() > 128
                || blank(c.idempotencyKey()) || c.idempotencyKey().trim().length() > 128)
            throw bad("Cuenta de tesorería, referencia externa y clave idempotente son obligatorias");
        String externalReference = c.externalReference().trim();
        String confirmationKey = c.idempotencyKey().trim();
        lockKey("SUPPLIER_PAYMENT_CONFIRM|" + confirmationKey);
        PaymentScope p = loadPaymentForUpdate(paymentId);
        String currency = p.currency().trim();
        List<ExistingPaymentOperation> existing = jdbc.query("""
            SELECT id, tipo_operacion, cuenta_tesoreria_id, id_externo, importe, moneda
              FROM dimension_tech.operaciones_pago
             WHERE clave_idempotencia = ?
            """, (rs,n) -> new ExistingPaymentOperation(rs.getObject("id", UUID.class),
                rs.getString("tipo_operacion"), rs.getObject("cuenta_tesoreria_id", UUID.class),
                rs.getString("id_externo"), rs.getBigDecimal("importe"), rs.getString("moneda").trim()),
            confirmationKey);
        if (!existing.isEmpty()) {
            ExistingPaymentOperation prior = existing.get(0);
            boolean sameOperation = matchesConfirmationReplay(p.operationId(), prior.id(),
                    prior.type(), c.treasuryAccountId(), prior.accountId(), externalReference,
                    prior.externalReference(), p.amount(), prior.amount(), currency, prior.currency());
            if ("CONFIRMADO".equals(p.state()) && sameOperation) return paymentInternal(paymentId);
            throw conflict("La clave idempotente ya fue utilizada o el pago fue confirmado con otros datos");
        }
        if ("CONFIRMADO".equals(p.state()))
            throw conflict("El pago ya fue confirmado con otra clave idempotente");
        if (!"APROBADO".equals(p.state())) throw conflict("El pago debe estar aprobado");
        TreasuryAccount account = jdbc.query("""
            SELECT id, moneda FROM dimension_tech.tesoreria_cuentas
             WHERE id = ? AND activa = true AND lower(tipo) = 'banco' FOR UPDATE
            """, (rs,n) -> new TreasuryAccount(rs.getObject(1, UUID.class), rs.getString(2).trim()),
            c.treasuryAccountId()).stream().findFirst().orElseThrow(() -> notFound("Cuenta bancaria no encontrada o inactiva"));
        if (!account.currency().equalsIgnoreCase(currency)) throw conflict("La cuenta bancaria y el pago deben tener la misma moneda");
        UUID operationId = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
            INSERT INTO dimension_tech.operaciones_pago
                (id, tipo_operacion, estado, cuenta_tesoreria_id, proveedor, ambiente,
                 id_externo, referencia_interna, clave_idempotencia, importe, moneda,
                 iniciado_en, confirmado_en, creado_por, creado_en, actualizado_en)
            VALUES (?, 'PAGO_PROVEEDOR', 'CONFIRMADA', ?, 'manual', 'produccion',
                    ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, operationId, account.id(), externalReference, "PP-" + paymentId,
                confirmationKey, p.amount(), currency, Timestamp.from(now), Timestamp.from(now),
                actor.userId(), Timestamp.from(now), Timestamp.from(now));
        UUID movementId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO dimension_tech.tesoreria_movimientos
                (id, cuenta_tesoreria_id, operacion_pago_id, tipo_movimiento, sentido,
                 importe, moneda, fecha_hora, referencia_externa, creado_por, creado_en, idempotencia)
            VALUES (?, ?, ?, 'pago_proveedor', 'egreso', ?, ?, ?, ?, ?, ?, ?)
            """, movementId, account.id(), operationId, p.amount(), currency,
                Timestamp.from(now), externalReference, actor.userId(), Timestamp.from(now), "supplier-payment-" + paymentId);
        jdbc.update("""
            UPDATE dimension_tech.proveedor_pagos
               SET estado = 'CONFIRMADO', operacion_pago_id = ?, confirmado_en = now()
             WHERE id = ?
            """, operationId, paymentId);
        audit(actor, "PAGO_PROVEEDOR_CONFIRMADO", "proveedor_pagos", paymentId);
        return paymentInternal(paymentId);
    }

    @Transactional(readOnly = true)
    public List<ReturnableReceiptLine> returnableReceiptLines(SessionUser actor, UUID supplierId) {
        auth.requirePermission(actor, "compras.ver", null);
        ensureSupplier(supplierId);
        List<ReturnableReceiptLine> candidates = jdbc.query("""
                SELECT r.id AS receipt_id, r.numero_recepcion, r.recibida_en,
                       oc.id AS purchase_order_id, oc.sucursal_id,
                       rd.id AS receipt_detail_id, p.sku, p.nombre,
                       rd.cantidad_rechazada,
                       COALESCE((SELECT sum(dd.cantidad)
                                   FROM dimension_tech.proveedor_devoluciones_detalles dd
                                   JOIN dimension_tech.proveedor_devoluciones d
                                     ON d.id = dd.proveedor_devolucion_id
                                  WHERE dd.recepcion_detalle_id = rd.id
                                    AND dd.inventario_devolucion_id IS NULL
                                    AND d.estado <> 'CANCELADA'), 0) AS returned_quantity
                  FROM dimension_tech.compras_recepciones r
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = r.orden_compra_id
                  JOIN dimension_tech.compras_recepciones_detalles rd ON rd.recepcion_id = r.id
                  JOIN dimension_tech.ordenes_compra_detalles od ON od.id = rd.orden_compra_detalle_id
                  JOIN dimension_tech.productos p ON p.id = od.producto_id
                 WHERE oc.proveedor_id = ? AND upper(r.estado) = 'CONFIRMADA'
                   AND rd.cantidad_rechazada > 0
                 ORDER BY r.recibida_en DESC, r.numero_recepcion, p.nombre
                """, (rs, row) -> {
                    BigDecimal rejected = rs.getBigDecimal("cantidad_rechazada");
                    BigDecimal returned = rs.getBigDecimal("returned_quantity");
                    return new ReturnableReceiptLine(rs.getObject("receipt_id", UUID.class),
                            rs.getString("numero_recepcion"), rs.getTimestamp("recibida_en").toInstant(),
                            rs.getObject("purchase_order_id", UUID.class), rs.getObject("sucursal_id", UUID.class),
                            rs.getObject("receipt_detail_id", UUID.class), rs.getString("sku"),
                            rs.getString("nombre"), rejected, returned, rejected.subtract(returned));
                }, supplierId);
        AuthService.WorkContext context = auth.workContext(actor);
        return candidates.stream()
                .filter(line -> context.isAdministrator() || line.branchId().equals(context.branchId()))
                .filter(line -> {
                    List<String> effective = auth.effectivePermissions(actor, line.branchId());
                    return effective.contains("*") || effective.contains("compras.recibir");
                })
                .filter(line -> line.remainingQuantity().signum() > 0).toList();
    }

    @Transactional
    public SupplierReturn createSupplierReturn(SessionUser actor, UUID supplierId, CreateSupplierReturn command) {
        if (command == null || command.receiptId() == null || blank(command.reason())
                || blank(command.idempotencyKey()) || command.idempotencyKey().trim().length() > 128
                || command.lines() == null || command.lines().isEmpty()) {
            throw bad("Recepción, motivo, clave idempotente y al menos un renglón son obligatorios");
        }
        String key = command.idempotencyKey().trim();
        StringBuilder payload = new StringBuilder(supplierId + "|" + command.receiptId()
                + "|" + command.reason().trim());
        java.util.Set<UUID> lineIds = new java.util.HashSet<>();
        for (SupplierReturnLineInput line : command.lines()) {
            if (line == null || line.receiptDetailId() == null || line.quantity() == null
                    || line.quantity().signum() <= 0 || line.quantity().scale() > 4
                    || !lineIds.add(line.receiptDetailId())) {
                throw bad("Cada renglón debe tener un detalle único y una cantidad positiva válida");
            }
            payload.append("|").append(line.receiptDetailId()).append(":")
                    .append(line.quantity().stripTrailingZeros().toPlainString())
                    .append(":").append(blankNull(line.reason()));
        }
        String payloadHash = hash(payload.toString());
        SupplierReturnScope scope = jdbc.query("""
                SELECT oc.id, oc.sucursal_id, oc.proveedor_id, r.estado
                  FROM dimension_tech.compras_recepciones r
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = r.orden_compra_id
                 WHERE r.id = ?
                 FOR UPDATE OF r, oc
                """, (rs, row) -> new SupplierReturnScope(rs.getObject("id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getObject("proveedor_id", UUID.class),
                rs.getString("estado")), command.receiptId()).stream().findFirst()
                .orElseThrow(() -> notFound("Recepción de compra no encontrada"));
        if (!supplierId.equals(scope.supplierId())) throw conflict("La recepción pertenece a otro proveedor");
        if (!"CONFIRMADA".equalsIgnoreCase(scope.state())) {
            throw conflict("Solo se pueden devolver unidades de una recepción confirmada");
        }
        auth.requirePermission(actor, "compras.recibir", scope.branchId());
        lockKey(key);
        List<SupplierReturn> replay = supplierReturnByKey(key);
        if (!replay.isEmpty()) {
            SupplierReturn prior = replay.get(0);
            if (!prior.supplierId().equals(supplierId) || !prior.receiptId().equals(command.receiptId())
                    || !prior.payloadHash().equals(payloadHash)) {
                throw conflict("La clave idempotente ya fue utilizada con otros datos");
            }
            return prior;
        }
        for (SupplierReturnLineInput line : command.lines()) {
            RejectedReceiptLine rejected = jdbc.query("""
                    SELECT rd.id, rd.cantidad_rechazada
                      FROM dimension_tech.compras_recepciones_detalles rd
                     WHERE rd.id = ? AND rd.recepcion_id = ?
                     FOR UPDATE
                    """, (rs, row) -> new RejectedReceiptLine(rs.getObject("id", UUID.class),
                    rs.getBigDecimal("cantidad_rechazada")), line.receiptDetailId(), command.receiptId())
                    .stream().findFirst().orElseThrow(() -> bad(
                            "El renglón indicado no pertenece a la recepción seleccionada"));
            BigDecimal alreadyReturned = jdbc.queryForObject("""
                    SELECT COALESCE(sum(dd.cantidad), 0)
                      FROM dimension_tech.proveedor_devoluciones_detalles dd
                      JOIN dimension_tech.proveedor_devoluciones d
                        ON d.id = dd.proveedor_devolucion_id
                     WHERE dd.recepcion_detalle_id = ?
                       AND dd.inventario_devolucion_id IS NULL
                       AND d.estado <> 'CANCELADA'
                    """, BigDecimal.class, line.receiptDetailId());
            BigDecimal remaining = rejected.rejectedQuantity().subtract(alreadyReturned);
            if (line.quantity().compareTo(remaining) > 0) {
                throw conflict("La cantidad a devolver supera las unidades rechazadas aún no devueltas");
            }
        }
        UUID id = UUID.randomUUID();
        String number = "DP-" + id.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.proveedor_devoluciones
                    (id, proveedor_id, orden_compra_id, recepcion_id, numero_devolucion,
                     estado, motivo, idempotencia, payload_hash, creado_por, creado_en)
                VALUES (?, ?, ?, ?, ?, 'PREPARADA', ?, ?, ?, ?, ?)
                """, id, supplierId, scope.purchaseOrderId(), command.receiptId(), number,
                command.reason().trim(), key, payloadHash, actor.userId(), Timestamp.from(now));
        for (SupplierReturnLineInput line : command.lines()) {
            jdbc.update("""
                    INSERT INTO dimension_tech.proveedor_devoluciones_detalles
                        (id, proveedor_devolucion_id, recepcion_id, recepcion_detalle_id, cantidad, motivo)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), id, command.receiptId(), line.receiptDetailId(),
                    line.quantity(), blankNull(line.reason()));
        }
        audit(actor, "DEVOLUCION_PROVEEDOR_PREPARADA", "proveedor_devoluciones", id);
        return supplierReturnInternal(id);
    }

    @Transactional
    public SupplierReturn createSupplierReturnFromQuarantine(SessionUser actor, UUID supplierId,
                                                              CreateQuarantineSupplierReturn command) {
        if (command == null || command.receiptId() == null || blank(command.reason())
                || command.reason().trim().length() > 1000
                || blank(command.idempotencyKey()) || command.idempotencyKey().trim().length() > 128
                || command.inventoryReturnIds() == null || command.inventoryReturnIds().isEmpty()
                || command.inventoryReturnIds().size() > 100
                || command.inventoryReturnIds().stream().anyMatch(java.util.Objects::isNull)
                || command.inventoryReturnIds().stream().distinct().count() != command.inventoryReturnIds().size()) {
            throw bad("Recepción, motivo, clave y unidades de cuarentena únicas son obligatorios");
        }
        String key = command.idempotencyKey().trim();
        String payload = supplierId + "|" + command.receiptId() + "|" + command.reason().trim()
                + "|" + command.inventoryReturnIds().stream().map(UUID::toString).sorted()
                        .collect(java.util.stream.Collectors.joining("|"));
        String payloadHash = hash(payload);
        SupplierReturnScope scope = jdbc.query("""
                SELECT oc.id, oc.sucursal_id, oc.proveedor_id, r.estado
                  FROM dimension_tech.compras_recepciones r
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = r.orden_compra_id
                 WHERE r.id = ?
                 FOR UPDATE OF r, oc
                """, (rs, row) -> new SupplierReturnScope(rs.getObject("id", UUID.class),
                rs.getObject("sucursal_id", UUID.class), rs.getObject("proveedor_id", UUID.class),
                rs.getString("estado")), command.receiptId()).stream().findFirst()
                .orElseThrow(() -> notFound("Recepción de compra no encontrada"));
        if (!supplierId.equals(scope.supplierId())) throw conflict("La recepción pertenece a otro proveedor");
        if (!"CONFIRMADA".equalsIgnoreCase(scope.state())) {
            throw conflict("Solo se pueden devolver unidades de una recepción confirmada");
        }
        auth.requirePermission(actor, "compras.recibir", scope.branchId());
        lockKey(key);
        List<SupplierReturn> replay = supplierReturnByKey(key);
        if (!replay.isEmpty()) {
            SupplierReturn prior = replay.get(0);
            if (!prior.supplierId().equals(supplierId) || !prior.receiptId().equals(command.receiptId())
                    || !prior.payloadHash().equals(payloadHash)) {
                throw conflict("La clave idempotente ya fue utilizada con otros datos");
            }
            return prior;
        }
        List<SupplierQuarantineLine> lines = new java.util.ArrayList<>();
        for (UUID inventoryReturnId : command.inventoryReturnIds()) {
            SupplierQuarantineLine line = jdbc.query("""
                    SELECT d.id, d.recepcion_compra_detalle_id, d.cantidad, d.estado,
                           rd.recepcion_id, oc.proveedor_id, oc.sucursal_id
                      FROM dimension_tech.inventario_devoluciones d
                      JOIN dimension_tech.depositos q ON q.id = d.deposito_cuarentena_id
                      JOIN dimension_tech.compras_recepciones_detalles rd
                        ON rd.id = d.recepcion_compra_detalle_id
                      JOIN dimension_tech.compras_recepciones r ON r.id = rd.recepcion_id
                      JOIN dimension_tech.ordenes_compra oc ON oc.id = r.orden_compra_id
                      JOIN dimension_tech.ordenes_compra_detalles od ON od.id = rd.orden_compra_detalle_id
                     WHERE d.id = ? AND d.tipo_devolucion = 'proveedor'
                       AND (d.ubicacion_cuarentena_id IS NOT NULL OR upper(q.tipo) = 'CUARENTENA')
                       AND od.producto_id = d.producto_id
                     FOR UPDATE OF d, rd
                    """, (rs, row) -> new SupplierQuarantineLine(
                    rs.getObject("id", UUID.class), rs.getObject("recepcion_compra_detalle_id", UUID.class),
                    rs.getBigDecimal("cantidad"), rs.getString("estado"),
                    rs.getObject("recepcion_id", UUID.class), rs.getObject("proveedor_id", UUID.class),
                    rs.getObject("sucursal_id", UUID.class)), inventoryReturnId).stream().findFirst()
                    .orElseThrow(() -> conflict("La unidad seleccionada no pertenece a una cuarentena de proveedor"));
            if (!command.receiptId().equals(line.receiptId()) || !supplierId.equals(line.supplierId())
                    || !scope.branchId().equals(line.branchId())
                    || !List.of("cuarentena", "evaluacion").contains(line.state())) {
                throw conflict("Cada unidad debe permanecer en cuarentena y pertenecer al proveedor, recepción y sucursal seleccionados");
            }
            Integer linked = jdbc.queryForObject("""
                    SELECT count(*)
                      FROM dimension_tech.proveedor_devoluciones_detalles dd
                      JOIN dimension_tech.proveedor_devoluciones d
                        ON d.id = dd.proveedor_devolucion_id
                     WHERE dd.inventario_devolucion_id = ? AND d.estado <> 'CANCELADA'
                    """, Integer.class, inventoryReturnId);
            if (linked != null && linked > 0) {
                throw conflict("Una unidad en cuarentena ya está incluida en otra devolución a proveedor");
            }
            lines.add(line);
        }
        if (lines.stream().map(SupplierQuarantineLine::receiptDetailId).distinct().count() != lines.size()) {
            throw bad("Prepará una devolución por unidad de cuarentena cuando varias unidades provienen del mismo renglón de compra");
        }
        UUID id = UUID.randomUUID();
        String number = "DP-" + id.toString().substring(0, 8).toUpperCase(java.util.Locale.ROOT);
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.proveedor_devoluciones
                    (id, proveedor_id, orden_compra_id, recepcion_id, numero_devolucion,
                     estado, motivo, idempotencia, payload_hash, creado_por, creado_en)
                VALUES (?, ?, ?, ?, ?, 'PREPARADA', ?, ?, ?, ?, ?)
                """, id, supplierId, scope.purchaseOrderId(), command.receiptId(), number,
                command.reason().trim(), key, payloadHash, actor.userId(), Timestamp.from(now));
        for (SupplierQuarantineLine line : lines) {
            jdbc.update("""
                    INSERT INTO dimension_tech.proveedor_devoluciones_detalles
                        (id, proveedor_devolucion_id, recepcion_id, recepcion_detalle_id,
                         inventario_devolucion_id, cantidad, motivo)
                    VALUES (?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), id, command.receiptId(), line.receiptDetailId(),
                    line.id(), line.quantity(), command.reason().trim());
        }
        audit(actor, "DEVOLUCION_PROVEEDOR_CUARENTENA_PREPARADA", "proveedor_devoluciones", id);
        return supplierReturnInternal(id);
    }

    @Transactional
    public SupplierReturn markSupplierReturnSent(SessionUser actor, UUID returnId, String supplierDispatchNote) {
        if (blank(supplierDispatchNote) || supplierDispatchNote.trim().length() > 100) {
            throw bad("El remito de salida es obligatorio (máximo 100 caracteres)");
        }
        SupplierReturnScope scope = loadSupplierReturnScopeForUpdate(returnId);
        auth.requirePermission(actor, "compras.aprobar", scope.branchId());
        auth.requireAdministrator(actor);
        if (!"PREPARADA".equals(scope.state())) throw conflict("Solo se puede despachar una devolución preparada");
        inventory.dispatchSupplierReturnStock(actor, returnId, supplierDispatchNote);
        Instant now = Instant.now();
        int updated = jdbc.update("""
                UPDATE dimension_tech.proveedor_devoluciones
                   SET estado = 'ENVIADA', remito_salida = ?, enviado_por = ?, enviado_en = ?
                 WHERE id = ? AND estado = 'PREPARADA'
                """, supplierDispatchNote.trim(), actor.userId(), Timestamp.from(now), returnId);
        if (updated != 1) throw conflict("La devolución cambió mientras se registraba el despacho");
        audit(actor, "DEVOLUCION_PROVEEDOR_ENVIADA", "proveedor_devoluciones", returnId);
        return supplierReturnInternal(returnId);
    }

    @Transactional
    public SupplierReturn confirmSupplierReturn(SessionUser actor, UUID returnId, String supplierReference) {
        if (blank(supplierReference) || supplierReference.trim().length() > 100) {
            throw bad("La constancia o referencia del proveedor es obligatoria (máximo 100 caracteres)");
        }
        SupplierReturnScope scope = loadSupplierReturnScopeForUpdate(returnId);
        auth.requirePermission(actor, "compras.aprobar", scope.branchId());
        auth.requireAdministrator(actor);
        if (!"ENVIADA".equals(scope.state())) throw conflict("Solo se puede confirmar una devolución ya enviada");
        Instant now = Instant.now();
        int updated = jdbc.update("""
                UPDATE dimension_tech.proveedor_devoluciones
                   SET estado = 'CONFIRMADA', referencia_proveedor = ?,
                       confirmado_por = ?, confirmado_en = ?
                 WHERE id = ? AND estado = 'ENVIADA'
                """, supplierReference.trim(), actor.userId(), Timestamp.from(now), returnId);
        if (updated != 1) throw conflict("La devolución cambió mientras se confirmaba");
        audit(actor, "DEVOLUCION_PROVEEDOR_CONFIRMADA", "proveedor_devoluciones", returnId);
        return supplierReturnInternal(returnId);
    }

    @Transactional(readOnly = true)
    public List<SupplierQuarantineCandidate> supplierQuarantineCandidates(SessionUser actor, UUID supplierId) {
        auth.requirePermission(actor, "compras.ver", null);
        ensureSupplier(supplierId);
        AuthService.WorkContext context = auth.workContext(actor);
        List<SupplierQuarantineCandidate> candidates = jdbc.query("""
                SELECT d.id, rd.recepcion_id, r.numero_recepcion, oc.sucursal_id,
                       d.producto_id, p.sku, p.nombre, d.cantidad, d.estado,
                       COALESCE(d.nota_vinculacion_proveedor, d.observaciones_evaluacion) AS observaciones_evaluacion
                  FROM dimension_tech.inventario_devoluciones d
                  JOIN dimension_tech.depositos q ON q.id = d.deposito_cuarentena_id
                  JOIN dimension_tech.compras_recepciones_detalles rd
                    ON rd.id = d.recepcion_compra_detalle_id
                  JOIN dimension_tech.compras_recepciones r ON r.id = rd.recepcion_id
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = r.orden_compra_id
                  JOIN dimension_tech.ordenes_compra_detalles od ON od.id = rd.orden_compra_detalle_id
                  JOIN dimension_tech.productos p ON p.id = d.producto_id
                 WHERE oc.proveedor_id = ? AND d.tipo_devolucion = 'proveedor'
                   AND od.producto_id = d.producto_id
                   AND (d.ubicacion_cuarentena_id IS NOT NULL OR upper(q.tipo) = 'CUARENTENA')
                   AND d.estado IN ('cuarentena', 'evaluacion')
                   AND NOT EXISTS (
                       SELECT 1
                         FROM dimension_tech.proveedor_devoluciones_detalles dd
                         JOIN dimension_tech.proveedor_devoluciones pr
                           ON pr.id = dd.proveedor_devolucion_id
                        WHERE dd.inventario_devolucion_id = d.id AND pr.estado <> 'CANCELADA'
                   )
                 ORDER BY r.recibida_en, p.nombre, d.id
                 LIMIT 250
                """, (rs, row) -> new SupplierQuarantineCandidate(
                rs.getObject("id", UUID.class), rs.getObject("recepcion_id", UUID.class),
                rs.getString("numero_recepcion"), rs.getObject("sucursal_id", UUID.class),
                rs.getObject("producto_id", UUID.class), rs.getString("sku"), rs.getString("nombre"),
                rs.getBigDecimal("cantidad"), rs.getString("estado"),
                rs.getString("observaciones_evaluacion")), supplierId);
        return candidates.stream()
                .filter(item -> context.isAdministrator() || item.branchId().equals(context.branchId()))
                .filter(item -> {
                    List<String> effective = auth.effectivePermissions(actor, item.branchId());
                    return effective.contains("*") || effective.contains("compras.ver");
                }).toList();
    }

    @Transactional(readOnly = true)
    public List<SupplierReturn> supplierReturns(SessionUser actor, UUID supplierId) {
        auth.requirePermission(actor, "compras.ver", null);
        ensureSupplier(supplierId);
        AuthService.WorkContext context = auth.workContext(actor);
        List<SupplierReturnScopedId> candidates = jdbc.query("""
                SELECT d.id, oc.sucursal_id
                  FROM dimension_tech.proveedor_devoluciones d
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = d.orden_compra_id
                 WHERE d.proveedor_id = ?
                 ORDER BY d.creado_en DESC, d.id
                """, (rs, row) -> new SupplierReturnScopedId(
                rs.getObject("id", UUID.class), rs.getObject("sucursal_id", UUID.class)), supplierId);
        return candidates.stream()
                .filter(item -> context.isAdministrator() || item.branchId().equals(context.branchId()))
                .filter(item -> {
                    List<String> effective = auth.effectivePermissions(actor, item.branchId());
                    return effective.contains("*") || effective.contains("compras.ver");
                })
                .map(item -> supplierReturnInternal(item.id())).toList();
    }

    private List<SupplierReturn> supplierReturnByKey(String key) {
        List<UUID> ids = jdbc.query("SELECT id FROM dimension_tech.proveedor_devoluciones WHERE idempotencia = ?",
                (rs, row) -> rs.getObject("id", UUID.class), key);
        return ids.stream().map(this::supplierReturnInternal).toList();
    }

    private SupplierReturn supplierReturnInternal(UUID id) {
        SupplierReturn header = jdbc.query("""
                SELECT id, proveedor_id, orden_compra_id, recepcion_id, numero_devolucion,
                       estado, motivo, remito_salida, referencia_proveedor, creado_en, payload_hash
                  FROM dimension_tech.proveedor_devoluciones WHERE id = ?
                """, (rs, row) -> new SupplierReturn(rs.getObject("id", UUID.class),
                rs.getObject("proveedor_id", UUID.class), rs.getObject("orden_compra_id", UUID.class),
                rs.getObject("recepcion_id", UUID.class), rs.getString("numero_devolucion"),
                rs.getString("estado"), rs.getString("motivo"), rs.getString("remito_salida"),
                rs.getString("referencia_proveedor"), rs.getTimestamp("creado_en").toInstant(),
                rs.getString("payload_hash"), List.of()), id).stream().findFirst()
                .orElseThrow(() -> notFound("Devolución a proveedor no encontrada"));
        List<SupplierReturnLine> lines = jdbc.query("""
                SELECT dd.id, dd.recepcion_detalle_id, dd.inventario_devolucion_id,
                       dd.cantidad, dd.motivo, p.sku, p.nombre
                  FROM dimension_tech.proveedor_devoluciones_detalles dd
                  JOIN dimension_tech.compras_recepciones_detalles rd ON rd.id = dd.recepcion_detalle_id
                  JOIN dimension_tech.ordenes_compra_detalles od ON od.id = rd.orden_compra_detalle_id
                  JOIN dimension_tech.productos p ON p.id = od.producto_id
                 WHERE dd.proveedor_devolucion_id = ?
                 ORDER BY dd.id
                """, (rs, row) -> new SupplierReturnLine(rs.getObject("id", UUID.class),
                rs.getObject("recepcion_detalle_id", UUID.class),
                rs.getObject("inventario_devolucion_id", UUID.class), rs.getBigDecimal("cantidad"),
                rs.getString("motivo"), rs.getString("sku"), rs.getString("nombre")), id);
        return new SupplierReturn(header.id(), header.supplierId(), header.purchaseOrderId(),
                header.receiptId(), header.number(), header.state(), header.reason(), header.dispatchNote(),
                header.supplierReference(), header.createdAt(), header.payloadHash(), lines);
    }

    private SupplierReturnScope loadSupplierReturnScopeForUpdate(UUID id) {
        return jdbc.query("""
                SELECT d.proveedor_id, d.estado, oc.sucursal_id
                  FROM dimension_tech.proveedor_devoluciones d
                  JOIN dimension_tech.ordenes_compra oc ON oc.id = d.orden_compra_id
                 WHERE d.id = ? FOR UPDATE OF d
                """, (rs, row) -> new SupplierReturnScope(null, rs.getObject("sucursal_id", UUID.class),
                rs.getObject("proveedor_id", UUID.class), rs.getString("estado")), id)
                .stream().findFirst().orElseThrow(() -> notFound("Devolución a proveedor no encontrada"));
    }

    @Transactional
    public Allocation applyPayment(SessionUser actor, UUID paymentId, UUID invoiceId, ApplyPayment c) {
        if (c == null || c.amount() == null || c.amount().signum() <= 0 || c.amount().scale() > 2
                || blank(c.idempotencyKey()) || c.idempotencyKey().length() > 128)
            throw bad("Importe y clave de idempotencia son obligatorios");
        PaymentScope p = loadPaymentForUpdate(paymentId);
        auth.requirePermission(actor, "compras.aprobar", null);
        if (!"CONFIRMADO".equals(p.state())) throw conflict("Solo se aplican pagos confirmados");
        InvoiceScope f = loadInvoiceForUpdate(invoiceId);
        if (!p.supplierId().equals(f.supplierId()) || !p.currency().equalsIgnoreCase(f.currency()))
            throw conflict("El pago y la factura deben pertenecer al mismo proveedor y moneda");
        if (!"VALIDADA".equals(f.validationState())) throw conflict("La factura debe estar validada");
        lockKey(c.idempotencyKey());
        String payload = hash(paymentId + "|" + invoiceId + "|" + c.amount().toPlainString());
        List<Allocation> prior = jdbc.query("""
            SELECT id, proveedor_pago_id, proveedor_factura_id, importe_aplicado, moneda
              FROM dimension_tech.proveedor_pagos_aplicaciones WHERE idempotencia = ?
            """, (rs,n) -> new Allocation(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class), rs.getBigDecimal(4), rs.getString(5).trim()), c.idempotencyKey());
        if (!prior.isEmpty()) {
            Allocation a = prior.get(0);
            if (!a.paymentId().equals(paymentId) || !a.invoiceId().equals(invoiceId)
                    || a.amount().compareTo(c.amount()) != 0) throw conflict("Clave idempotente usada con otros datos");
            return a;
        }
        BigDecimal paidOnInvoice = sumApplications("proveedor_factura_id", invoiceId);
        BigDecimal creditedOnInvoice = sumValidatedCredits(invoiceId);
        BigDecimal appliedOnPayment = sumApplications("proveedor_pago_id", paymentId);
        BigDecimal invoiceBalance = remainingPayable(f.total(), paidOnInvoice, creditedOnInvoice);
        BigDecimal paymentBalance = p.amount().subtract(appliedOnPayment);
        if (c.amount().compareTo(invoiceBalance) > 0 || c.amount().compareTo(paymentBalance) > 0)
            throw conflict("La aplicación supera el saldo de la factura o del pago");
        UUID allocationId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO dimension_tech.proveedor_pagos_aplicaciones
                (id, proveedor_pago_id, proveedor_factura_id, importe_aplicado, moneda,
                 aplicado_en, aplicado_por, idempotencia, payload_hash)
            VALUES (?, ?, ?, ?, ?, now(), ?, ?, ?)
            """, allocationId, paymentId, invoiceId, c.amount(), p.currency(), actor.userId(),
                c.idempotencyKey(), payload);
        UUID documentId = jdbc.query("""
            SELECT id FROM dimension_tech.documentos_cuenta_corriente
             WHERE proveedor_factura_id = ?
            """, (rs,n) -> rs.getObject(1, UUID.class), invoiceId)
            .stream().findFirst().orElseThrow(() -> conflict("La factura no tiene documento de cuenta corriente"));
        UUID ccAllocationId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO dimension_tech.pagos_aplicaciones
                (id, operacion_pago_id, documento_cuenta_corriente_id,
                 importe_aplicado_pago, moneda_pago, importe_aplicado_documento,
                 moneda_documento, tipo_cambio_snapshot, aplicado_en, aplicado_por)
            VALUES (?, ?, ?, ?, ?, ?, ?, 1, now(), ?)
            """, ccAllocationId, p.operationId(), documentId, c.amount(), p.currency(),
                c.amount(), p.currency(), actor.userId());
        jdbc.update("UPDATE dimension_tech.proveedor_pagos_aplicaciones SET cuenta_corriente_aplicacion_id = ? WHERE id = ?",
                ccAllocationId, allocationId);
        refreshSupplierInvoiceDocumentState(invoiceId);
        audit(actor, "PAGO_PROVEEDOR_APLICADO", "proveedor_pagos_aplicaciones", allocationId);
        return new Allocation(allocationId, paymentId, invoiceId, c.amount(), p.currency());
    }

    @Transactional
    public Allocation reverseAllocation(SessionUser actor, UUID allocationId, String idempotencyKey) {
        auth.requireAdministrator(actor);
        if (blank(idempotencyKey) || idempotencyKey.trim().length() > 128)
            throw bad("Clave de idempotencia obligatoria");
        String reversalKey = idempotencyKey.trim();
        lockKey(reversalKey);
        List<ExistingReversal> replay = jdbc.query("""
            SELECT id, proveedor_pago_id, proveedor_factura_id, importe_aplicado, moneda, reversa_de_id
              FROM dimension_tech.proveedor_pagos_aplicaciones WHERE idempotencia = ?
            """, (rs,n) -> new ExistingReversal(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class), rs.getBigDecimal(4), rs.getString(5).trim(),
                rs.getObject(6, UUID.class)), reversalKey);
        if (!replay.isEmpty()) {
            ExistingReversal prior = replay.get(0);
            if (!allocationId.equals(prior.reversalOf()))
                throw conflict("La clave de idempotencia ya fue utilizada para revertir otra aplicación");
            return new Allocation(prior.id(), prior.paymentId(), prior.invoiceId(),
                    prior.amount().negate(), prior.currency());
        }
        List<OriginalAllocation> rows = jdbc.query("""
            SELECT a.id, a.proveedor_pago_id, a.proveedor_factura_id, a.importe_aplicado,
                   a.moneda, a.cuenta_corriente_aplicacion_id, a.reversa_de_id
              FROM dimension_tech.proveedor_pagos_aplicaciones a
             WHERE a.id = ? FOR UPDATE
            """, (rs,n) -> new OriginalAllocation(rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBigDecimal(4),
                rs.getString(5).trim(), rs.getObject(6, UUID.class), rs.getObject(7, UUID.class)), allocationId);
        if (rows.isEmpty()) throw notFound("Aplicación no encontrada");
        OriginalAllocation original = rows.get(0);

        // Serialize reversals with new allocations on the same payment or invoice.
        // applyPayment locks these two parent rows before calculating available balances.
        PaymentScope payment = loadPaymentForUpdate(original.paymentId());
        InvoiceScope invoice = loadInvoiceForUpdate(original.invoiceId());
        if (!payment.supplierId().equals(invoice.supplierId())
                || !payment.currency().equalsIgnoreCase(invoice.currency())
                || !payment.currency().equalsIgnoreCase(original.currency())) {
            throw conflict("La aplicación no coincide con el proveedor o moneda del pago y la factura");
        }
        if (original.reversalOf() != null) throw conflict("No se puede revertir una reversa");
        Integer reversed = jdbc.queryForObject(
            "SELECT count(*) FROM dimension_tech.proveedor_pagos_aplicaciones WHERE reversa_de_id = ?",
            Integer.class, allocationId);
        if (reversed != null && reversed > 0) throw conflict("La aplicación ya fue revertida");
        UUID ccDocumentId = jdbc.query("""
            SELECT documento_cuenta_corriente_id FROM dimension_tech.pagos_aplicaciones WHERE id = ?
            """, (rs,n) -> rs.getObject(1, UUID.class), original.ccAllocationId())
            .stream().findFirst().orElseThrow(() -> conflict("No se encontró la aplicación contable vinculada"));
        UUID ccReversalId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO dimension_tech.pagos_aplicaciones
                (id, operacion_pago_id, documento_cuenta_corriente_id,
                 importe_aplicado_pago, moneda_pago, importe_aplicado_documento,
                 moneda_documento, tipo_cambio_snapshot, aplicado_en, aplicado_por, reversa_de_id)
            SELECT ?, operacion_pago_id, documento_cuenta_corriente_id,
                   importe_aplicado_pago, moneda_pago, importe_aplicado_documento,
                   moneda_documento, tipo_cambio_snapshot, now(), ?, id
              FROM dimension_tech.pagos_aplicaciones WHERE id = ?
            """, ccReversalId, actor.userId(), original.ccAllocationId());
        UUID reversalId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO dimension_tech.proveedor_pagos_aplicaciones
                (id, proveedor_pago_id, proveedor_factura_id, importe_aplicado, moneda,
                 aplicado_en, aplicado_por, reversa_de_id, idempotencia, payload_hash,
                 cuenta_corriente_aplicacion_id)
            VALUES (?, ?, ?, ?, ?, now(), ?, ?, ?, ?, ?)
            """, reversalId, original.paymentId(), original.invoiceId(), original.amount(),
                original.currency(), actor.userId(), allocationId, reversalKey,
                hash("REVERSA|" + allocationId), ccReversalId);
        refreshSupplierInvoiceDocumentState(original.invoiceId());
        audit(actor, "APLICACION_PAGO_PROVEEDOR_REVERTIDA", "proveedor_pagos_aplicaciones", reversalId);
        return new Allocation(reversalId, original.paymentId(), original.invoiceId(),
                original.amount().negate(), original.currency());
    }

    private BigDecimal sumValidatedCredits(UUID invoiceId) {
        return jdbc.queryForObject("""
            SELECT COALESCE(SUM(importe_total), 0)
              FROM dimension_tech.proveedor_notas_credito
             WHERE proveedor_factura_id = ? AND estado = 'VALIDADA'
            """, BigDecimal.class, invoiceId);
    }

    static BigDecimal remainingPayable(BigDecimal total, BigDecimal paid, BigDecimal credited) {
        return total.subtract(paid).subtract(credited).max(BigDecimal.ZERO);
    }

    private void refreshSupplierInvoiceDocumentState(UUID invoiceId) {
        BigDecimal total = jdbc.queryForObject(
            "SELECT total FROM dimension_tech.proveedor_facturas WHERE id = ?",
            BigDecimal.class, invoiceId);
        BigDecimal paid = sumApplications("proveedor_factura_id", invoiceId);
        BigDecimal credited = sumValidatedCredits(invoiceId);
        BigDecimal balance = remainingPayable(total, paid, credited);
        String state = balance.signum() == 0 ? "PAGADO"
                : balance.compareTo(total) == 0 ? "PENDIENTE" : "PARCIAL";
        jdbc.update("""
            UPDATE dimension_tech.documentos_cuenta_corriente
               SET estado = ? WHERE proveedor_factura_id = ? AND tipo = 'deuda_proveedor'
            """, state, invoiceId);
    }

    private BigDecimal sumApplications(String column, UUID id) {
        if (!"proveedor_factura_id".equals(column) && !"proveedor_pago_id".equals(column))
            throw new IllegalArgumentException("Columna no permitida");
        return jdbc.queryForObject("""
            SELECT COALESCE(SUM(CASE WHEN a.reversa_de_id IS NULL THEN a.importe_aplicado
                                     ELSE -original.importe_aplicado END), 0)
              FROM dimension_tech.proveedor_pagos_aplicaciones a
              LEFT JOIN dimension_tech.proveedor_pagos_aplicaciones original ON original.id = a.reversa_de_id
             WHERE a.%s = ?
            """.formatted(column), BigDecimal.class, id);
    }

    private Supplier getInternal(UUID id) {
        return jdbc.query("""
            SELECT p.id, p.codigo_proveedor, p.estado, p.persona_id, p.organizacion_id,
                   COALESCE(NULLIF(trim(o.nombre_fantasia), ''), o.razon_social,
                            trim(pe.nombres || ' ' || pe.apellidos)) AS nombre,
                   p.condicion_pago, p.plazo_pago_dias, p.moneda_preferida
              FROM dimension_tech.proveedores p
              LEFT JOIN dimension_tech.organizaciones o ON o.id = p.organizacion_id
              LEFT JOIN dimension_tech.personas pe ON pe.id = p.persona_id
             WHERE p.id = ?
            """, (rs,n) -> new Supplier(rs.getObject("id", UUID.class), rs.getString("codigo_proveedor"),
                rs.getString("estado"), rs.getObject("persona_id", UUID.class),
                rs.getObject("organizacion_id", UUID.class), rs.getString("nombre"),
                rs.getString("condicion_pago"), optionalInt(rs, "plazo_pago_dias"),
                rs.getString("moneda_preferida")), id).stream().findFirst()
                .orElseThrow(() -> notFound("Proveedor no encontrado"));
    }

    private List<SupplierCreditNote> supplierCreditNoteByKey(String key) {
        return jdbc.query("SELECT id FROM dimension_tech.proveedor_notas_credito WHERE idempotencia = ?",
                (rs,n) -> rs.getObject(1, UUID.class), key).stream()
                .map(this::supplierCreditNoteInternal).toList();
    }

    private SupplierCreditNote supplierCreditNoteInternal(UUID id) {
        return jdbc.query("""
                SELECT id, proveedor_id, proveedor_devolucion_id, proveedor_factura_id,
                       tipo_comprobante, punto_venta, numero_comprobante, fecha_emision,
                       moneda, importe_total, estado, documento_cc_id, reversa_documento_cc_id, payload_hash
                  FROM dimension_tech.proveedor_notas_credito WHERE id = ?
                """, (rs,n) -> new SupplierCreditNote(rs.getObject("id", UUID.class),
                rs.getObject("proveedor_id", UUID.class), rs.getObject("proveedor_devolucion_id", UUID.class),
                rs.getObject("proveedor_factura_id", UUID.class), rs.getString("tipo_comprobante"),
                optionalInt(rs, "punto_venta"), rs.getString("numero_comprobante"),
                rs.getDate("fecha_emision").toLocalDate(), rs.getString("moneda").trim(),
                rs.getBigDecimal("importe_total"), rs.getString("estado"),
                rs.getObject("documento_cc_id", UUID.class), rs.getObject("reversa_documento_cc_id", UUID.class),
                rs.getString("payload_hash")), id)
                .stream().findFirst().orElseThrow(() -> notFound("Nota de crédito no encontrada"));
    }

    private Invoice getInvoiceInternal(UUID id) {
        return jdbc.query("""
            SELECT id, proveedor_id, orden_compra_id, recepcion_id, tipo_comprobante,
                   punto_venta, numero_comprobante, fecha_emision, fecha_vencimiento,
                   moneda, neto, impuestos, total, estado_validacion
              FROM dimension_tech.proveedor_facturas WHERE id = ?
            """, (rs,n) -> mapInvoice(rs), id).stream().findFirst()
                .orElseThrow(() -> notFound("Factura no encontrada"));
    }

    private Invoice mapInvoice(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Invoice(rs.getObject("id", UUID.class), rs.getObject("proveedor_id", UUID.class),
            rs.getObject("orden_compra_id", UUID.class), rs.getObject("recepcion_id", UUID.class),
            rs.getString("tipo_comprobante"), optionalInt(rs, "punto_venta"),
            rs.getString("numero_comprobante"), rs.getDate("fecha_emision").toLocalDate(),
            rs.getDate("fecha_vencimiento") == null ? null : rs.getDate("fecha_vencimiento").toLocalDate(),
            rs.getString("moneda").trim(), rs.getBigDecimal("neto"), rs.getBigDecimal("impuestos"),
            rs.getBigDecimal("total"), rs.getString("estado_validacion"));
    }

    private InvoiceScope loadInvoiceForUpdate(UUID id) {
        return jdbc.query("""
            SELECT proveedor_id, fecha_emision, fecha_vencimiento, moneda, total, estado_validacion
              FROM dimension_tech.proveedor_facturas WHERE id = ? FOR UPDATE
            """, (rs,n) -> new InvoiceScope(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(),
                rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate(), rs.getString(4).trim(),
                rs.getBigDecimal(5), rs.getString(6)), id).stream().findFirst()
                .orElseThrow(() -> notFound("Factura no encontrada"));
    }

    static boolean matchesConfirmationReplay(UUID paymentOperationId, UUID existingOperationId,
                                              String existingType, UUID requestedAccountId,
                                              UUID existingAccountId, String requestedReference,
                                              String existingReference, BigDecimal requestedAmount,
                                              BigDecimal existingAmount, String requestedCurrency,
                                              String existingCurrency) {
        return paymentOperationId != null && paymentOperationId.equals(existingOperationId)
                && "PAGO_PROVEEDOR".equals(existingType)
                && requestedAccountId != null && requestedAccountId.equals(existingAccountId)
                && requestedReference != null && requestedReference.trim().equals(existingReference)
                && requestedAmount != null && existingAmount != null
                && requestedAmount.compareTo(existingAmount) == 0
                && requestedCurrency != null && requestedCurrency.equalsIgnoreCase(existingCurrency);
    }

    private PaymentScope loadPaymentForUpdate(UUID id) {
        return jdbc.query("""
            SELECT proveedor_id, estado, importe, moneda, operacion_pago_id
              FROM dimension_tech.proveedor_pagos WHERE id = ? FOR UPDATE
            """, (rs,n) -> new PaymentScope(rs.getObject(1, UUID.class), rs.getString(2),
                rs.getBigDecimal(3), rs.getString(4).trim(), rs.getObject(5, UUID.class)), id)
                .stream().findFirst().orElseThrow(() -> notFound("Pago no encontrado"));
    }

    private SupplierPayment paymentInternal(UUID id) {
        return jdbc.query("""
            SELECT id, proveedor_id, estado, importe, moneda, fecha_programada,
                   solicitado_por, aprobado_por, confirmado_en, operacion_pago_id
              FROM dimension_tech.proveedor_pagos WHERE id = ?
            """, (rs,n) -> new SupplierPayment(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getBigDecimal(4), rs.getString(5).trim(),
                rs.getDate(6) == null ? null : rs.getDate(6).toLocalDate(),
                rs.getObject(7, UUID.class), rs.getObject(8, UUID.class),
                rs.getTimestamp(9) == null ? null : rs.getTimestamp(9).toInstant(),
                rs.getObject(10, UUID.class)), id).stream().findFirst()
                .orElseThrow(() -> notFound("Pago no encontrado"));
    }

    private void ensureSupplier(UUID id) {
        if (jdbc.queryForObject("SELECT count(*) FROM dimension_tech.proveedores WHERE id = ?", Integer.class, id) == 0)
            throw notFound("Proveedor no encontrado");
    }
    private void lockKey(String key) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> { rs.next(); return null; }, key);
    }
    private String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
            .digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException("SHA-256 no disponible", e); }
    }
    private Integer optionalInt(java.sql.ResultSet rs, String column) throws java.sql.SQLException { int value = rs.getInt(column); return rs.wasNull() ? null : value; }
    private String currency(String c) {
        if (blank(c) || !c.trim().matches("[A-Za-z]{3}")) throw bad("Moneda inválida");
        return c.trim().toUpperCase(java.util.Locale.ROOT);
    }
    private String currencyOrNull(String c) { return blank(c) ? null : currency(c); }
    private String blankNull(String s) { return blank(s) ? null : s.trim(); }
    private boolean blank(String s) { return s == null || s.isBlank(); }
    private void audit(SessionUser actor, String action, String entity, UUID id) {
        jdbc.update("""
            INSERT INTO dimension_tech.auditoria_eventos
                (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
            VALUES (?, ?, ?, 'PROVEEDORES', ?, ?, 'EXITO', now())
            """, UUID.randomUUID(), actor.userId(), action, entity, id);
    }
    private ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }
    private ResponseStatusException conflict(String m) { return new ResponseStatusException(HttpStatus.CONFLICT, m); }
    private ResponseStatusException notFound(String m) { return new ResponseStatusException(HttpStatus.NOT_FOUND, m); }

    public record CommercialSupplier(String name, String cuit, String phone, String email, String address, String code) {}
    public record CreateSupplier(UUID personId, UUID organizationId, String code, String paymentTerms,
                                 Integer paymentDays, String preferredCurrency, String notes) {}
    public record Supplier(UUID id, String code, String state, UUID personId, UUID organizationId,
                           String name, String paymentTerms, Integer paymentDays, String preferredCurrency) {}
    public record CreateInvoice(UUID purchaseOrderId, UUID receiptId, String type, Integer pointOfSale,
                                String number, LocalDate issueDate, LocalDate dueDate, String currency,
                                BigDecimal net, BigDecimal tax, BigDecimal total, UUID fileId,
                                String idempotencyKey) {}
    public record Invoice(UUID id, UUID supplierId, UUID purchaseOrderId, UUID receiptId, String type,
                          Integer pointOfSale, String number, LocalDate issueDate, LocalDate dueDate,
                          String currency, BigDecimal net, BigDecimal tax, BigDecimal total, String validationState) {}
    public record PayableBalance(UUID invoiceId, String type, String number, LocalDate issueDate,
                                 LocalDate dueDate, String currency, BigDecimal total,
                                 BigDecimal paid, BigDecimal credited, BigDecimal balance) {}
    public record CreateSupplierCreditNote(UUID invoiceId, LocalDate issueDate, Integer pointOfSale,
            String number, String currency, BigDecimal amount, UUID fileId, String idempotencyKey) {}
    public record SupplierCreditNote(UUID id, UUID supplierId, UUID supplierReturnId, UUID invoiceId,
            String type, Integer pointOfSale, String number, LocalDate issueDate, String currency,
            BigDecimal amount, String state, UUID accountDocumentId, UUID reversalDocumentId, String payloadHash) {}
    private record SupplierReturnCreditScope(UUID supplierId, String state, UUID branchId) {}
    private record SupplierCreditNoteScope(UUID supplierId, UUID supplierReturnId, UUID invoiceId,
            LocalDate issueDate, String currency, BigDecimal amount, String state,
            BigDecimal invoiceTotal, String invoiceValidationState) {}
    private record CreditNoteReversal(UUID id, String idempotencyKey) {}
    public record CreatePayment(BigDecimal amount, String currency, LocalDate scheduledDate, String notes, String idempotencyKey) {}
    public record ConfirmPayment(UUID treasuryAccountId, String externalReference, String idempotencyKey) {}
    public record ReturnableReceiptLine(UUID receiptId, String receiptNumber, Instant receivedAt,
                                         UUID purchaseOrderId, UUID branchId, UUID receiptDetailId,
                                         String sku, String productName, BigDecimal rejectedQuantity,
                                         BigDecimal returnedQuantity, BigDecimal remainingQuantity) {}
    public record SupplierReturnLineInput(UUID receiptDetailId, BigDecimal quantity, String reason) {}
    public record CreateSupplierReturn(UUID receiptId, String reason, String idempotencyKey,
                                        List<SupplierReturnLineInput> lines) {}
    public record SupplierReturnLine(UUID id, UUID receiptDetailId, UUID inventoryReturnId,
                                     BigDecimal quantity, String reason, String sku, String productName) {}
    public record CreateQuarantineSupplierReturn(UUID receiptId, String reason, String idempotencyKey,
                                                  List<UUID> inventoryReturnIds) {}
    public record SupplierQuarantineCandidate(UUID inventoryReturnId, UUID receiptId,
            String receiptNumber, UUID branchId, UUID productId, String sku, String productName,
            BigDecimal quantity, String state, String evaluationNotes) {}
    private record SupplierQuarantineLine(UUID id, UUID receiptDetailId, BigDecimal quantity,
                                          String state, UUID receiptId, UUID supplierId, UUID branchId) {}
    public record SupplierReturn(UUID id, UUID supplierId, UUID purchaseOrderId, UUID receiptId,
                                 String number, String state, String reason, String dispatchNote,
                                 String supplierReference, Instant createdAt, String payloadHash,
                                 List<SupplierReturnLine> lines) {}
    private record SupplierReturnScope(UUID purchaseOrderId, UUID branchId, UUID supplierId, String state) {}
    private record SupplierReturnScopedId(UUID id, UUID branchId) {}
    private record RejectedReceiptLine(UUID id, BigDecimal rejectedQuantity) {}
    public record ApplyPayment(BigDecimal amount, String idempotencyKey) {}
    public record SupplierPayment(UUID id, UUID supplierId, String state, BigDecimal amount, String currency,
                                  LocalDate scheduledDate, UUID requestedBy, UUID approvedBy,
                                  Instant confirmedAt, UUID operationId) {}
    public record Allocation(UUID id, UUID paymentId, UUID invoiceId, BigDecimal amount, String currency) {}
    private record PurchaseScope(UUID supplierId, String currency) {}
    private record ReceiptInvoiceScope(UUID purchaseOrderId, UUID supplierId, String currency, String state) {}
    private record InvoiceScope(UUID supplierId, LocalDate issueDate, LocalDate dueDate, String currency,
                                BigDecimal total, String validationState) {}
    private record PaymentScope(UUID supplierId, String state, BigDecimal amount, String currency,
                                UUID operationId) {}
    private record TreasuryAccount(UUID id, String currency) {}
    private record ExistingPaymentOperation(UUID id, String type, UUID accountId,
                                            String externalReference, BigDecimal amount, String currency) {}
    private record ExistingReversal(UUID id, UUID paymentId, UUID invoiceId, BigDecimal amount,
                                    String currency, UUID reversalOf) {}
    private record OriginalAllocation(UUID id, UUID paymentId, UUID invoiceId, BigDecimal amount,
                                      String currency, UUID ccAllocationId, UUID reversalOf) {}
}
