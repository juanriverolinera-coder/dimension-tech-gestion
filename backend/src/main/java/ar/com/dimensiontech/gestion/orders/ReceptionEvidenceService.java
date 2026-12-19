package ar.com.dimensiontech.gestion.orders;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import ar.com.dimensiontech.gestion.integrations.InstallationSecretStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReceptionEvidenceService {
    static final long MAX_FILE_BYTES = 10L * 1024L * 1024L;
    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final Path storageRoot;
    private final ObjectMapper json;
    private final InstallationSecretStore secrets;

    public ReceptionEvidenceService(JdbcTemplate jdbc, AuthService auth,
            @Value("${dimension-tech.storage.root:./var/files}") String storageRoot, ObjectMapper json, InstallationSecretStore secrets) {
        this.json = json;
        this.secrets = secrets;
        this.jdbc = jdbc;
        this.auth = auth;
        this.storageRoot = Path.of(storageRoot).toAbsolutePath().normalize();
    }

    @Transactional(readOnly = true)
    public ReceptionDetail detail(SessionUser actor, UUID orderId) {
        OrderScope scope = orderScope(orderId);
        auth.requirePermission(actor, "ordenes.ver", scope.branchId());
        ReceptionHeader header = jdbc.query("""
                SELECT o.id, o.numero_orden, o.fecha_recepcion, o.fecha_prometida,
                       o.prioridad, o.canal_ingreso, o.observaciones_generales,
                       eo.codigo AS estado_codigo, eo.nombre AS estado_nombre,
                       s.nombre AS sucursal_nombre,
                       rp.nombres AS recibido_por_nombres, rp.apellidos AS recibido_por_apellidos,
                       p.nombres AS cliente_nombres, p.apellidos AS cliente_apellidos,
                       p.telefono_principal AS cliente_telefono, p.email_principal AS cliente_email,
                       b.nombre AS marca_nombre, COALESCE(m.nombre, e.fabricante_modelo_texto) AS modelo_nombre,
                       e.color, e.capacidad, e.numero_serie,
                       r.falla_declarada, r.antecedentes_declarados, r.accesorios_declarados,
                       r.patron_bloqueo_declarado, r.consentimiento_diagnostico,
                       r.consentimiento_datos, r.condiciones_aceptadas_version, r.esquema_equipo
                  FROM dimension_tech.ordenes o
                  JOIN dimension_tech.estados_orden eo ON eo.id = o.estado_orden_id
                  JOIN dimension_tech.sucursales s ON s.id = o.sucursal_id
                  JOIN dimension_tech.clientes c ON c.id = o.cliente_id
                  JOIN dimension_tech.personas p ON p.id = c.persona_id
                  JOIN dimension_tech.equipos e ON e.id = o.equipo_id
                  JOIN dimension_tech.marcas b ON b.id = e.marca_id
                  LEFT JOIN dimension_tech.modelos m ON m.id = e.modelo_id
                  JOIN dimension_tech.orden_recepciones r ON r.orden_id = o.id
                  JOIN dimension_tech.usuarios ru ON ru.id = r.recibido_por
                  JOIN dimension_tech.personas rp ON rp.id = ru.persona_id
                 WHERE o.id = ?
                """, (rs, row) -> new ReceptionHeader(
                rs.getObject("id", UUID.class), rs.getString("numero_orden"),
                rs.getTimestamp("fecha_recepcion").toInstant(), instant(rs.getTimestamp("fecha_prometida")),
                rs.getString("prioridad"), rs.getString("canal_ingreso"), rs.getString("observaciones_generales"),
                rs.getString("estado_codigo"), rs.getString("estado_nombre"), rs.getString("sucursal_nombre"),
                rs.getString("recibido_por_nombres"), rs.getString("recibido_por_apellidos"),
                rs.getString("cliente_nombres"), rs.getString("cliente_apellidos"),
                rs.getString("cliente_telefono"), rs.getString("cliente_email"),
                rs.getString("marca_nombre"), rs.getString("modelo_nombre"), rs.getString("color"),
                rs.getString("capacidad"), rs.getString("numero_serie"), rs.getString("falla_declarada"),
                rs.getString("antecedentes_declarados"), rs.getString("accesorios_declarados"),
                rs.getBoolean("patron_bloqueo_declarado"), rs.getBoolean("consentimiento_diagnostico"),
                rs.getBoolean("consentimiento_datos"), rs.getString("condiciones_aceptadas_version"), rs.getString("esquema_equipo")), orderId)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Ficha de recepción no encontrada"));

        List<ReceivedItem> items = jdbc.query("""
                SELECT id, tipo_elemento, descripcion, cantidad, estado_recibido, observaciones
                  FROM dimension_tech.orden_elementos_recibidos
                 WHERE orden_id = ? ORDER BY creado_en, id
                """, (rs, row) -> new ReceivedItem(rs.getObject("id", UUID.class),
                rs.getString("tipo_elemento"), rs.getString("descripcion"),
                rs.getBigDecimal("cantidad"), rs.getString("estado_recibido"),
                rs.getString("observaciones")), orderId);
        List<PhysicalCondition> conditions = jdbc.query("""
                SELECT id, zona, condicion, detalle, registrado_en, punto_x, punto_y
                  FROM dimension_tech.orden_condiciones_fisicas
                 WHERE orden_id = ? ORDER BY registrado_en, id
                """, (rs, row) -> new PhysicalCondition(rs.getObject("id", UUID.class),
                rs.getString("zona"), rs.getString("condicion"), rs.getString("detalle"),
                rs.getTimestamp("registrado_en").toInstant(), rs.getObject("punto_x", Integer.class),
                rs.getObject("punto_y", Integer.class)), orderId);
        List<Attachment> attachments = attachments(orderId);
        List<StatusHistory> history = jdbc.query("""
                SELECT eo.codigo, eo.nombre, h.motivo, h.ocurrido_en
                  FROM dimension_tech.orden_estados_historial h
                  JOIN dimension_tech.estados_orden eo ON eo.id = h.estado_nuevo_id
                 WHERE h.orden_id = ? ORDER BY h.ocurrido_en, h.id
                """, (rs, row) -> new StatusHistory(rs.getString("codigo"), rs.getString("nombre"),
                rs.getString("motivo"), rs.getTimestamp("ocurrido_en").toInstant()), orderId);
        ReceptionInspection.Summary inspection = jdbc.queryForObject("""
                SELECT r.inspeccion_funcional - 'additionalInfo' AS inspeccion_funcional,
                       r.inspeccion_funcional ->> 'additionalInfo' AS additional_info, r.presupuesto_estimado, r.anticipo_declarado,
                       CASE WHEN NOT e.es_final THEN r.desbloqueo_tipo END AS desbloqueo_tipo
                  FROM dimension_tech.orden_recepciones r
                  JOIN dimension_tech.ordenes o ON o.id = r.orden_id
                  JOIN dimension_tech.estados_orden e ON e.id = o.estado_orden_id
                 WHERE r.orden_id = ?
                """, (rs, row) -> {
            String type = rs.getString("desbloqueo_tipo");
            return new ReceptionInspection.Summary(
                    readJson(rs.getString("inspeccion_funcional"), new TypeReference<>() {}),
                    rs.getString("additional_info"), rs.getBigDecimal("presupuesto_estimado"), rs.getBigDecimal("anticipo_declarado"),
                    type == null ? null : ReceptionInspection.UnlockType.valueOf(type));
        }, orderId);
        return new ReceptionDetail(header, items, conditions, attachments, history, inspection);
    }

    void saveInspection(SessionUser actor, UUID orderId, ReceptionInspection inspection) {
        var unlock = inspection.unlock();
        String reference = null;
        if (unlock != null) {
            String stored = secrets.put("recepcion-" + orderId, "desbloqueo", writeJson(unlock));
            reference = stored;
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) secrets.delete(stored);
                }
            });
            audit(actor, orderId, "DESBLOQUEO_RECEPCION_REGISTRADO");
        }
        jdbc.update("""
                UPDATE dimension_tech.orden_recepciones
                   SET inspeccion_funcional = ?::jsonb || jsonb_strip_nulls(jsonb_build_object('additionalInfo', ?::text)),
                       presupuesto_estimado = ?, anticipo_declarado = ?,
                       desbloqueo_tipo = ?, desbloqueo_referencia = ?,
                       patron_bloqueo_declarado = patron_bloqueo_declarado OR CAST(? AS text) IS NOT NULL
                 WHERE orden_id = ?
                """, writeJson(inspection.checks()), inspection.additionalInfo(), inspection.estimate(),
                inspection.deposit() == null ? BigDecimal.ZERO : inspection.deposit(),
                unlock == null ? null : unlock.type().name(), reference, reference, orderId);
    }

    void verifyUnlockReplay(UUID orderId, ReceptionInspection.Unlock unlock) {
        // Comparar con el almacén cifrado para no persistir un hash verificable de un PIN corto.
        String reference = jdbc.queryForObject("""
                SELECT desbloqueo_referencia FROM dimension_tech.orden_recepciones WHERE orden_id = ?
                """, String.class, orderId);
        if (reference == null || !secrets.require(reference).equals(writeJson(unlock))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La clave de idempotencia ya fue utilizada con otros datos");
        }
    }

    @Transactional
    public Map<String, Object> revealUnlock(SessionUser actor, UUID orderId) {
        OrderScope scope = orderScope(orderId);
        auth.requirePermission(actor, "ordenes.ver", scope.branchId());
        auth.requirePermission(actor, "ordenes.crear", scope.branchId());
        String reference = jdbc.query("""
                SELECT r.desbloqueo_referencia
                  FROM dimension_tech.orden_recepciones r
                  JOIN dimension_tech.ordenes o ON o.id = r.orden_id
                  JOIN dimension_tech.estados_orden e ON e.id = o.estado_orden_id
                 WHERE r.orden_id = ? AND NOT e.es_final
                """, (rs, row) -> java.util.Optional.ofNullable(rs.getString(1)), orderId)
                .stream().findFirst().flatMap(value -> value).orElse(null);
        if (reference == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "La orden no tiene datos de desbloqueo disponibles");
        }
        Map<String, Object> unlock = readJson(secrets.require(reference), new TypeReference<>() {});
        audit(actor, orderId, "DESBLOQUEO_RECEPCION_CONSULTADO");
        return unlock;
    }

    private String writeJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudo guardar la inspección de recepción", ex);
        }
    }

    private <T> T readJson(String value, TypeReference<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("No se pudo leer la inspección de recepción", ex);
        }
    }

    @Transactional
    public ReceivedItem addReceivedItem(SessionUser actor, UUID orderId, ReceivedItemCommand command) {
        OrderScope scope = orderScope(orderId);
        auth.requirePermission(actor, "ordenes.crear", scope.branchId());
        if (command == null || blank(command.type()) || blank(command.description())
                || command.quantity() == null || command.quantity().signum() <= 0
                || blank(command.condition())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Tipo, descripción, cantidad positiva y estado del elemento son obligatorios");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.orden_elementos_recibidos
                    (id, orden_id, tipo_elemento, descripcion, cantidad, estado_recibido, observaciones, creado_en)
                VALUES (?, ?, ?, ?, ?, ?, ?, now())
                """, id, orderId, command.type().trim().toUpperCase(Locale.ROOT),
                command.description().trim(), command.quantity(),
                command.condition().trim().toUpperCase(Locale.ROOT), blankToNull(command.notes()));
        audit(actor, orderId, "ELEMENTO_RECEPCION_AGREGADO");
        return jdbc.queryForObject("""
                SELECT id, tipo_elemento, descripcion, cantidad, estado_recibido, observaciones
                  FROM dimension_tech.orden_elementos_recibidos WHERE id = ?
                """, (rs, row) -> new ReceivedItem(rs.getObject("id", UUID.class),
                rs.getString("tipo_elemento"), rs.getString("descripcion"),
                rs.getBigDecimal("cantidad"), rs.getString("estado_recibido"),
                rs.getString("observaciones")), id);
    }

    @Transactional
    public PhysicalCondition addPhysicalCondition(SessionUser actor, UUID orderId, PhysicalConditionCommand command) {
        OrderScope scope = orderScope(orderId);
        auth.requirePermission(actor, "ordenes.crear", scope.branchId());
        if (command == null || blank(command.zone()) || blank(command.condition())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Zona y condición física son obligatorias");
        }
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO dimension_tech.orden_condiciones_fisicas
                    (id, orden_id, zona, condicion, detalle, registrado_por, registrado_en, punto_x, punto_y)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, orderId, command.zone().trim().toUpperCase(Locale.ROOT),
                command.condition().trim().toUpperCase(Locale.ROOT), blankToNull(command.detail()),
                actor.userId(), Timestamp.from(now), command.x(), command.y());
        audit(actor, orderId, "CONDICION_FISICA_REGISTRADA");
        return new PhysicalCondition(id, command.zone().trim().toUpperCase(Locale.ROOT),
                command.condition().trim().toUpperCase(Locale.ROOT), blankToNull(command.detail()), now, command.x(), command.y());
    }

    @Transactional
    public Attachment upload(SessionUser actor, UUID orderId, MultipartFile file,
            String category, String description) {
        return upload(actor, orderId, file, category, description, false);
    }

    @Transactional
    public Attachment workshopPhoto(SessionUser actor, UUID orderId, MultipartFile file) {
        OrderScope scope = orderScope(orderId);
        auth.requirePermission(actor, "intervenciones.ver", scope.branchId());
        auth.requirePermission(actor, "intervenciones.trabajar", scope.branchId());
        return storeAttachment(actor, orderId, file, "FOTO", "Evidencia de reparación", false, "FOTO_TALLER_AGREGADA");
    }

    Attachment initialPhoto(SessionUser actor, UUID orderId, MultipartFile file) {
        return upload(actor, orderId, file, "FOTO", null, true);
    }

    private Attachment upload(SessionUser actor, UUID orderId, MultipartFile file, String category, String description,
                              boolean initial) {
        OrderScope scope = orderScope(orderId);
        auth.requirePermission(actor, "ordenes.crear", scope.branchId());
        return storeAttachment(actor, orderId, file, category, description, initial, "ARCHIVO_RECEPCION_AGREGADO");
    }

    private Attachment storeAttachment(SessionUser actor, UUID orderId, MultipartFile file, String category,
                                       String description, boolean initial, String action) {
        if (file == null || file.isEmpty() || file.getSize() > MAX_FILE_BYTES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El archivo está vacío o supera 10 MB");
        }
        String safeCategory = category == null ? "FOTO" : category.trim().toUpperCase(Locale.ROOT);
        if (!List.of("FOTO", "DOCUMENTO", "FIRMA").contains(safeCategory)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Categoría de archivo no válida");
        }
        byte[] bytes;
        try { bytes = file.getBytes(); }
        catch (IOException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No se pudo leer el archivo"); }
        String mime = detectMime(bytes);
        if (mime == null
                || (("FOTO".equals(safeCategory) || "FIRMA".equals(safeCategory)) && !mime.startsWith("image/"))
                || ("DOCUMENTO".equals(safeCategory) && !("application/pdf".equals(mime)
                    || mime.startsWith("image/")))) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "Solo se admiten imágenes JPEG, PNG, WebP y documentos PDF");
        }
        String original = safeFileName(file.getOriginalFilename());
        String checksum = sha256(bytes);
        UUID fileId = UUID.randomUUID();
        String storageKey = UUID.randomUUID().toString();
        Path destination = storageRoot.resolve("reception").resolve(storageKey).normalize();
        if (!destination.startsWith(storageRoot)) throw new IllegalStateException("Ruta de almacenamiento inválida");
        try {
            Files.createDirectories(destination.getParent());
            Path temporary = Files.createTempFile(destination.getParent(), "upload-", ".tmp");
            try {
                Files.write(temporary, bytes);
                try { Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE); }
                catch (AtomicMoveNotSupportedException ex) { Files.move(temporary, destination); }
            } finally {
                Files.deleteIfExists(temporary);
            }
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCompletion(int status) {
                        if (status != STATUS_COMMITTED) {
                            try { Files.deleteIfExists(destination); } catch (IOException ignored) { }
                        }
                    }
                });
            }
            Instant now = Instant.now();
            jdbc.update("""
                    INSERT INTO dimension_tech.archivos
                        (id, nombre_original, mime_type, tamano_bytes, checksum_sha256,
                         storage_key, clasificacion, subido_por, subido_en)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, fileId, original, mime, bytes.length, checksum,
                    "reception/" + storageKey, safeCategory, actor.userId(), Timestamp.from(now));
            jdbc.update("""
                    INSERT INTO dimension_tech.orden_archivos
                        (id, orden_id, archivo_id, categoria, descripcion, asociado_por, asociado_en, es_inicial)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), orderId, fileId, safeCategory,
                    blankToNull(description), actor.userId(), Timestamp.from(now), initial);
            audit(actor, orderId, action);
        } catch (IOException ex) {
            try { Files.deleteIfExists(destination); } catch (IOException ignored) { }
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo guardar el archivo");
        } catch (RuntimeException ex) {
            try { Files.deleteIfExists(destination); } catch (IOException ignored) { }
            throw ex;
        }
        return new Attachment(fileId, original, mime, bytes.length, checksum, safeCategory,
                blankToNull(description), Instant.now(), initial);
    }

    @Transactional(readOnly = true)
    public Download download(SessionUser actor, UUID orderId, UUID fileId) {
        OrderScope scope = orderScope(orderId);
        auth.requirePermission(actor, "ordenes.ver", scope.branchId());
        FileRow row = jdbc.query("""
                SELECT a.nombre_original, a.mime_type, a.storage_key
                  FROM dimension_tech.orden_archivos oa
                  JOIN dimension_tech.archivos a ON a.id = oa.archivo_id
                 WHERE oa.orden_id = ? AND oa.archivo_id = ? AND a.eliminado_logico_en IS NULL
                """, (rs, n) -> new FileRow(rs.getString("nombre_original"),
                rs.getString("mime_type"), rs.getString("storage_key")), orderId, fileId)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo no encontrado"));
        Path file = storageRoot.resolve(row.storageKey()).normalize();
        if (!file.startsWith(storageRoot) || !Files.isRegularFile(file)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Archivo no disponible en almacenamiento");
        }
        try {
            return new Download(row.name(), row.mimeType(), Files.readAllBytes(file));
        } catch (IOException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "No se pudo leer el archivo");
        }
    }

    void setDiagram(UUID orderId, String diagram) {
        jdbc.update("UPDATE dimension_tech.orden_recepciones SET esquema_equipo = ? WHERE orden_id = ?", diagram, orderId);
    }

    @Transactional
    public void addNote(SessionUser actor, UUID orderId, String note) {
        auth.requirePermission(actor, "ordenes.crear", orderScope(orderId).branchId());
        jdbc.update("""
                UPDATE dimension_tech.ordenes SET
                  observaciones_generales = concat_ws(chr(10), nullif(observaciones_generales, ''), ?),
                  actualizado_en = now()
                 WHERE id = ?
                """, note.strip(), orderId);
        audit(actor, orderId, "NOTA_RECEPCION_AGREGADA");
    }

    private List<Attachment> attachments(UUID orderId) {
        return jdbc.query("""
                SELECT a.id, a.nombre_original, a.mime_type, a.tamano_bytes, a.checksum_sha256,
                       oa.categoria, oa.descripcion, oa.asociado_en, oa.es_inicial
                  FROM dimension_tech.orden_archivos oa
                  JOIN dimension_tech.archivos a ON a.id = oa.archivo_id
                 WHERE oa.orden_id = ? AND a.eliminado_logico_en IS NULL
                 ORDER BY oa.asociado_en, oa.id
                """, (rs, row) -> new Attachment(rs.getObject("id", UUID.class),
                rs.getString("nombre_original"), rs.getString("mime_type"), rs.getLong("tamano_bytes"),
                rs.getString("checksum_sha256"), rs.getString("categoria"), rs.getString("descripcion"),
                rs.getTimestamp("asociado_en").toInstant(), rs.getBoolean("es_inicial")), orderId);
    }

    private OrderScope orderScope(UUID orderId) {
        return jdbc.query("""
                SELECT sucursal_id FROM dimension_tech.ordenes WHERE id = ?
                """, (rs, row) -> new OrderScope(rs.getObject("sucursal_id", UUID.class)), orderId)
                .stream().findFirst().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.NOT_FOUND, "Orden no encontrada"));
    }

    private void audit(SessionUser actor, UUID orderId, String action) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, ocurrido_en)
                VALUES (?, ?, ?, 'RECEPCION', 'ordenes', ?, 'EXITO', now())
                """, UUID.randomUUID(), actor.userId(), action, orderId);
    }

    private String detectMime(byte[] b) {
        if (b.length >= 3 && (b[0] & 255) == 0xff && (b[1] & 255) == 0xd8 && (b[2] & 255) == 0xff) return "image/jpeg";
        if (b.length >= 8 && (b[0] & 255) == 0x89 && b[1] == 0x50 && b[2] == 0x4e && b[3] == 0x47) return "image/png";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') return "application/pdf";
        return null;
    }

    private String safeFileName(String value) {
        String name = value == null ? "archivo" : Path.of(value.replace('\\', '/')).getFileName().toString();
        name = name.replaceAll("[^\\p{L}\\p{N}._ -]", "_").trim();
        if (name.isBlank()) name = "archivo";
        return name.length() > 180 ? name.substring(name.length() - 180) : name;
    }
    private String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }
    private Instant instant(Timestamp value) { return value == null ? null : value.toInstant(); }

    public record ReceivedItemCommand(String type, String description, java.math.BigDecimal quantity,
                                      String condition, String notes) {}
    public record PhysicalConditionCommand(String zone, String condition, String detail, Integer x, Integer y) {
        public PhysicalConditionCommand(String zone, String condition, String detail) {
            this(zone, condition, detail, null, null);
        }
    }
    public record ReceivedItem(UUID id, String type, String description, java.math.BigDecimal quantity,
                               String condition, String notes) {}
    public record PhysicalCondition(UUID id, String zone, String condition, String detail, Instant recordedAt, Integer x, Integer y) {}
    public record Attachment(UUID id, String name, String mimeType, long sizeBytes, String checksum,
                             String category, String description, Instant uploadedAt, boolean initial) {}
    public record StatusHistory(String statusCode, String statusName, String reason, Instant occurredAt) {}
    public record ReceptionHeader(UUID id, String number, Instant receivedAt, Instant promisedAt,
                                  String priority, String channel, String notes, String statusCode,
                                  String statusName, String branchName, String receivedByFirstName,
                                  String receivedByLastName, String customerFirstName, String customerLastName, String customerPhone, String customerEmail,
                                  String brandName, String modelName, String color, String capacity,
                                  String serialNumber, String declaredFault, String declaredHistory,
                                  String accessories, boolean lockPatternDeclared, boolean diagnosticConsent,
                                  boolean dataConsent, String conditionsVersion, String diagram) {}
    public record ReceptionDetail(ReceptionHeader order, List<ReceivedItem> receivedItems,
                                  List<PhysicalCondition> physicalConditions, List<Attachment> attachments,
                                  List<StatusHistory> statusHistory, ReceptionInspection.Summary inspection) {}
    public record Download(String name, String mimeType, byte[] bytes) {}
    private record OrderScope(UUID branchId) {}
    private record FileRow(String name, String mimeType, String storageKey) {}
}
