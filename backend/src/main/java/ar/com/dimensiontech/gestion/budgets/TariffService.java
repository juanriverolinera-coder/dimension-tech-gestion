package ar.com.dimensiontech.gestion.budgets;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TariffService {
    private static final List<Modality> MODALITIES = List.of(
            new Modality("PARTICULAR", "Particular", "Tarifa para cliente particular", false),
            new Modality("TALLER_LOCAL", "Taller/Local", "Tarifa general predeterminada", true),
            new Modality("COMISION", "Comisión", "Trabajos realizados bajo comisión", false),
            new Modality("GREMIO", "Gremio", "Trabajos recibidos de colegas", false));

    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public TariffService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional
    public List<TariffView> initializeCatalog(SessionUser actor) {
        auth.requireAdministrator(actor);
        for (Modality modality : MODALITIES) {
            jdbc.update("""
                    INSERT INTO dimension_tech.tarifas
                        (id, codigo, nombre, descripcion, es_predeterminada, activa, creada_por, creada_en)
                    VALUES (?, ?, ?, ?, ?, true, ?, now())
                    ON CONFLICT (codigo) DO UPDATE SET activa = true
                    """, UUID.randomUUID(), modality.code(), modality.name(), modality.description(),
                    false, actor.userId());
        }
        // Taller/Local is the only default. Existing tariff versions and prices are untouched.
        jdbc.update("UPDATE dimension_tech.tarifas SET es_predeterminada = false");
        jdbc.update("UPDATE dimension_tech.tarifas SET es_predeterminada = true WHERE codigo = 'TALLER_LOCAL'");
        audit(actor.userId(), "CATALOGO_TARIFARIO_INICIALIZADO", null, "Se verificaron las cuatro modalidades");
        return listCatalogInternal(Instant.now());
    }

    @Transactional(readOnly = true)
    public List<TariffView> listCatalog(SessionUser actor, UUID branchId) {
        auth.requirePermission(actor, "presupuestos.crear", branchId);
        return listCatalogInternal(Instant.now());
    }

    @Transactional(readOnly = true)
    public List<TariffView> administration(SessionUser actor) {
        auth.requireAdministrator(actor);
        return listCatalogInternal(Instant.now());
    }

    public record PriceChange(UUID tariffId, UUID versionId, UUID detailId, String workCode,
                              String description, BigDecimal amount, Boolean active) {}

    @Transactional
    public List<TariffView> savePrices(SessionUser actor, List<PriceChange> changes) {
        auth.requireAdministrator(actor);
        if (changes == null || changes.isEmpty() || changes.stream().anyMatch(c ->
                c == null || c.tariffId() == null || c.active() == null || c.amount() == null || c.amount().precision() - c.amount().scale() > 16)
                || changes.stream().map(PriceChange::tariffId).distinct().count() != changes.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Indicá un importe válido por lista");
        }
        // Lock in a stable order before reading the versions to copy.
        jdbc.query("SELECT id FROM dimension_tech.tarifas WHERE activa ORDER BY id FOR UPDATE",
                (rs, n) -> rs.getObject(1, UUID.class));
        var catalog = listCatalogInternal(Instant.now());
        for (var change : changes) {
            var tariff = catalog.stream().filter(t -> t.id().equals(change.tariffId())).findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Lista no disponible"));
            var version = tariff.currentVersion();
            if (!java.util.Objects.equals(change.versionId(), version == null ? null : version.id())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "La lista cambió. Actualizá antes de guardar.");
            }
            var details = new ArrayList<TariffDetailInput>();
            boolean found = false;
            if (version != null) {
                for (var row : version.details()) {
                    boolean edit = row.id().equals(change.detailId());
                    found |= edit;
                    if (change.detailId() == null && row.workCode().equalsIgnoreCase(
                            change.workCode() == null ? "" : change.workCode().trim()) && row.equipmentTypeId() == null) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "El código ya existe en la lista");
                    }
                    details.add(new TariffDetailInput(row.workCode(), row.description(), row.equipmentTypeId(),
                            row.brandId(), row.modelId(), edit ? change.amount() : row.amount(),
                            edit ? change.active() : row.active()));
                }
            }
            if (change.detailId() == null) {
                details.add(new TariffDetailInput(change.workCode(), change.description(), null, null, null,
                        change.amount(), change.active()));
            } else if (!found) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "El servicio no pertenece a la lista vigente");
            }
            createVersion(actor, tariff.id(), new CreateTariffVersion(version == null ? "ARS" : version.currency(),
                    version == null ? "IMPORTE_DIRECTO" : version.formulaType(), null,
                    "Actualización de mano de obra", details));
        }
        return listCatalogInternal(Instant.now());
    }

    @Transactional(readOnly = true)
    public List<TariffVersionView> listVersions(SessionUser actor, UUID tariffId) {
        auth.requireAdministrator(actor);
        requireTariff(tariffId, false);
        List<VersionRow> rows = jdbc.query("""
                SELECT id, moneda, formula_tipo, vigente_desde, vigente_hasta, creada_por, creada_en, motivo
                  FROM dimension_tech.tarifas_versiones
                 WHERE tarifa_id = ?
                 ORDER BY vigente_desde DESC, creada_en DESC
                """, (rs, row) -> new VersionRow(rs.getObject("id", UUID.class),
                rs.getString("moneda").trim(), rs.getString("formula_tipo"),
                rs.getTimestamp("vigente_desde").toInstant(),
                rs.getTimestamp("vigente_hasta") == null ? null : rs.getTimestamp("vigente_hasta").toInstant(),
                rs.getObject("creada_por", UUID.class), rs.getTimestamp("creada_en").toInstant(),
                rs.getString("motivo")), tariffId);
        return rows.stream().map(v -> new TariffVersionView(v.id(), v.currency(), v.formulaType(),
                v.start(), v.end(), v.createdBy(), v.createdAt(), v.reason(), loadDetails(v.id()))).toList();
    }

    @Transactional
    public TariffVersionView createVersion(SessionUser actor, UUID tariffId, CreateTariffVersion command) {
        auth.requireAdministrator(actor);
        if (command == null || command.details() == null || command.details().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La versión necesita al menos un trabajo tarifado");
        }
        if (command.currency() == null || !command.currency().trim().matches("[A-Za-z]{3}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La moneda debe ser un código ISO de tres letras");
        }
        String currency = command.currency().trim().toUpperCase(Locale.ROOT);
        String formula = command.formulaType() == null ? "IMPORTE_DIRECTO"
                : command.formulaType().trim().toUpperCase(Locale.ROOT);
        if (!"IMPORTE_DIRECTO".equals(formula)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Este bloque admite importes directos. Las fórmulas requieren su base de cálculo definida");
        }
        Instant start = command.effectiveFrom() == null ? Instant.now() : command.effectiveFrom();
        if (command.reason() != null && command.reason().trim().length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El motivo no puede superar 500 caracteres");
        }

        requireTariff(tariffId, true);
        // Lock the parent catalog row as well as existing versions. This serializes
        // the first version insert, where no child row exists yet to lock.
        List<UUID> locked = jdbc.query("""
                SELECT id FROM dimension_tech.tarifas
                 WHERE id = ? AND activa = true
                 FOR UPDATE
                """, (rs, row) -> rs.getObject(1, UUID.class), tariffId);
        if (locked.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tarifa no encontrada o inactiva");
        }
        String beforeSnapshot = jdbc.query("""
                SELECT jsonb_build_object(
                    'id', tv.id, 'moneda', tv.moneda, 'formulaTipo', tv.formula_tipo,
                    'vigenteDesde', tv.vigente_desde, 'vigenteHasta', tv.vigente_hasta,
                    'detalles', COALESCE((SELECT jsonb_agg(jsonb_build_object(
                        'codigo', d.codigo_trabajo, 'descripcion', d.descripcion,
                        'tipoEquipoId', d.tipo_equipo_id, 'marcaId', d.marca_id,
                        'modeloId', d.modelo_id, 'importe', d.importe, 'activo', d.activo))
                        FROM dimension_tech.tarifas_detalles d WHERE d.tarifa_version_id = tv.id), '[]'::jsonb)
                )::text
                  FROM dimension_tech.tarifas_versiones tv
                 WHERE tv.tarifa_id = ? AND tv.vigente_hasta IS NULL
                 ORDER BY tv.vigente_desde DESC LIMIT 1
                """, rs -> rs.next() ? rs.getString(1) : null, tariffId);

        List<ExistingVersion> existing = jdbc.query("""
                SELECT id, vigente_desde, vigente_hasta
                  FROM dimension_tech.tarifas_versiones
                 WHERE tarifa_id = ?
                 ORDER BY vigente_desde
                 FOR UPDATE
                """, (rs, row) -> new ExistingVersion(rs.getObject("id", UUID.class),
                rs.getTimestamp("vigente_desde").toInstant(),
                rs.getTimestamp("vigente_hasta") == null ? null : rs.getTimestamp("vigente_hasta").toInstant()),
                tariffId);
        for (ExistingVersion version : existing) {
            if (!start.isAfter(version.start())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La nueva vigencia debe comenzar después de las versiones ya registradas");
            }
            if (version.end() == null || version.end().isAfter(start)) {
                jdbc.update("""
                        UPDATE dimension_tech.tarifas_versiones
                           SET vigente_hasta = ?
                         WHERE id = ?
                        """, java.sql.Timestamp.from(start), version.id());
            }
        }

        UUID versionId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO dimension_tech.tarifas_versiones
                    (id, tarifa_id, moneda, formula_tipo, formula_config,
                     vigente_desde, vigente_hasta, creada_por, creada_en, motivo)
                VALUES (?, ?, ?, ?, '{}'::jsonb, ?, NULL, ?, now(), ?)
                """, versionId, tariffId, currency, formula, java.sql.Timestamp.from(start),
                actor.userId(), blankToNull(command.reason()));

        for (TariffDetailInput detail : command.details()) {
            validateDetail(detail);
            try {
                jdbc.update("""
                        INSERT INTO dimension_tech.tarifas_detalles
                            (id, tarifa_version_id, codigo_trabajo, descripcion,
                             tipo_equipo_id, marca_id, modelo_id, importe, porcentaje,
                             minimo, maximo, activo)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, NULL, ?)
                        """, UUID.randomUUID(), versionId, detail.workCode().trim().toUpperCase(Locale.ROOT),
                        detail.description().trim(), detail.equipmentTypeId(), detail.brandId(),
                        detail.modelId(), detail.amount().setScale(2, java.math.RoundingMode.HALF_UP), detail.active());
            } catch (org.springframework.dao.DuplicateKeyException ex) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Hay trabajos repetidos para el mismo equipo, marca y modelo en esta tarifa");
            }
        }
        String afterSnapshot = jdbc.queryForObject("""
                SELECT jsonb_build_object(
                    'id', tv.id, 'moneda', tv.moneda, 'formulaTipo', tv.formula_tipo,
                    'vigenteDesde', tv.vigente_desde, 'vigenteHasta', tv.vigente_hasta,
                    'motivo', tv.motivo,
                    'detalles', COALESCE((SELECT jsonb_agg(jsonb_build_object(
                        'codigo', d.codigo_trabajo, 'descripcion', d.descripcion,
                        'tipoEquipoId', d.tipo_equipo_id, 'marcaId', d.marca_id,
                        'modeloId', d.modelo_id, 'importe', d.importe, 'activo', d.activo))
                        FROM dimension_tech.tarifas_detalles d WHERE d.tarifa_version_id = tv.id), '[]'::jsonb)
                )::text
                  FROM dimension_tech.tarifas_versiones tv WHERE tv.id = ?
                """, String.class, versionId);
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado,
                     motivo, datos_antes, datos_despues, ocurrido_en)
                VALUES (?, ?, 'VERSION_TARIFARIA_CREADA', 'TARIFAS', 'tarifas', ?, 'EXITO',
                        ?, ?::jsonb, ?::jsonb, now())
                """, UUID.randomUUID(), actor.userId(), tariffId, blankToNull(command.reason()),
                beforeSnapshot, afterSnapshot);
        return new TariffVersionView(versionId, currency, formula, start, null, actor.userId(),
                Instant.now(), blankToNull(command.reason()), loadDetails(versionId));
    }

    @Transactional(readOnly = true)
    public UUID resolveCurrentVersion(UUID tariffId) {
        List<UUID> rows;
        if (tariffId == null) {
            rows = jdbc.query("""
                    SELECT tv.id
                      FROM dimension_tech.tarifas t
                      JOIN dimension_tech.tarifas_versiones tv ON tv.tarifa_id = t.id
                     WHERE t.activa = true AND t.es_predeterminada = true
                       AND tv.vigente_desde <= statement_timestamp()
                       AND (tv.vigente_hasta IS NULL OR tv.vigente_hasta > statement_timestamp())
                     ORDER BY tv.vigente_desde DESC
                     LIMIT 1
                    """, (rs, row) -> rs.getObject(1, UUID.class));
        } else {
            rows = jdbc.query("""
                    SELECT tv.id
                      FROM dimension_tech.tarifas t
                      JOIN dimension_tech.tarifas_versiones tv ON tv.tarifa_id = t.id
                     WHERE t.id = ? AND t.activa = true
                       AND tv.vigente_desde <= statement_timestamp()
                       AND (tv.vigente_hasta IS NULL OR tv.vigente_hasta > statement_timestamp())
                     ORDER BY tv.vigente_desde DESC
                     LIMIT 1
                    """, (rs, row) -> rs.getObject(1, UUID.class), tariffId);
        }
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "No hay una tarifa vigente cargada para la modalidad seleccionada");
        return rows.get(0);
    }

    private List<TariffView> listCatalogInternal(Instant at) {
        List<TariffRow> tariffs = jdbc.query("""
                SELECT id, codigo, nombre, descripcion, es_predeterminada, activa
                  FROM dimension_tech.tarifas
                 WHERE activa = true
                 ORDER BY CASE codigo WHEN 'TALLER_LOCAL' THEN 1 WHEN 'PARTICULAR' THEN 2
                                      WHEN 'COMISION' THEN 3 WHEN 'GREMIO' THEN 4 ELSE 5 END, nombre
                """, (rs, row) -> new TariffRow(rs.getObject("id", UUID.class), rs.getString("codigo"),
                rs.getString("nombre"), rs.getString("descripcion"), rs.getBoolean("es_predeterminada"),
                rs.getBoolean("activa")));
        List<TariffView> result = new ArrayList<>();
        for (TariffRow tariff : tariffs) {
            List<VersionRow> versions = jdbc.query("""
                    SELECT id, moneda, formula_tipo, vigente_desde, vigente_hasta, creada_por, creada_en, motivo
                      FROM dimension_tech.tarifas_versiones
                     WHERE tarifa_id = ? AND vigente_desde <= ?
                       AND (vigente_hasta IS NULL OR vigente_hasta > ?)
                     ORDER BY vigente_desde DESC LIMIT 1
                    """, (rs, row) -> new VersionRow(rs.getObject("id", UUID.class),
                    rs.getString("moneda").trim(), rs.getString("formula_tipo"),
                    rs.getTimestamp("vigente_desde").toInstant(),
                    rs.getTimestamp("vigente_hasta") == null ? null : rs.getTimestamp("vigente_hasta").toInstant(),
                    rs.getObject("creada_por", UUID.class), rs.getTimestamp("creada_en").toInstant(),
                    rs.getString("motivo")), tariff.id(), java.sql.Timestamp.from(at), java.sql.Timestamp.from(at));
            TariffVersionView current = versions.isEmpty() ? null : new TariffVersionView(
                    versions.get(0).id(), versions.get(0).currency(), versions.get(0).formulaType(),
                    versions.get(0).start(), versions.get(0).end(), versions.get(0).createdBy(),
                    versions.get(0).createdAt(), versions.get(0).reason(), loadDetails(versions.get(0).id()));
            result.add(new TariffView(tariff.id(), tariff.code(), tariff.name(), tariff.description(),
                    tariff.defaultTariff(), tariff.active(), current));
        }
        return result;
    }

    private List<TariffDetailView> loadDetails(UUID versionId) {
        return jdbc.query("""
                SELECT d.*, concat_ws(' · ', e.nombre, m.nombre, mo.nombre) AS alcance
                  FROM dimension_tech.tarifas_detalles d
                  LEFT JOIN dimension_tech.tipos_equipo e ON e.id = d.tipo_equipo_id
                  LEFT JOIN dimension_tech.marcas m ON m.id = d.marca_id
                  LEFT JOIN dimension_tech.modelos mo ON mo.id = d.modelo_id
                 WHERE d.tarifa_version_id = ?
                 ORDER BY d.codigo_trabajo, d.tipo_equipo_id NULLS FIRST, d.marca_id NULLS FIRST, d.modelo_id NULLS FIRST
                """, (rs, row) -> new TariffDetailView(rs.getObject("id", UUID.class),
                rs.getString("codigo_trabajo"), rs.getString("descripcion"),
                rs.getObject("tipo_equipo_id", UUID.class), rs.getObject("marca_id", UUID.class),
                rs.getObject("modelo_id", UUID.class), rs.getBigDecimal("importe"), rs.getBoolean("activo"), rs.getString("alcance")),
                versionId);
    }

    private void validateDetail(TariffDetailInput detail) {
        if (detail == null || detail.workCode() == null || detail.workCode().isBlank()
                || detail.workCode().trim().length() > 48 || detail.description() == null
                || detail.description().isBlank() || detail.description().trim().length() > 160
                || detail.amount() == null || detail.amount().signum() < 0 || detail.amount().scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Cada trabajo requiere código, descripción e importe válido de hasta dos decimales");
        }
        if (detail.modelId() != null && detail.brandId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un modelo tarifario debe tener una marca");
        }
        if (detail.brandId() != null && detail.equipmentTypeId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Una marca tarifaria debe indicar tipo de equipo");
        }
    }

    private void requireTariff(UUID tariffId, boolean active) {
        if (tariffId == null) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Modalidad tarifaria obligatoria");
        Integer count = jdbc.queryForObject("SELECT count(*) FROM dimension_tech.tarifas WHERE id = ? AND (? = false OR activa = true)",
                Integer.class, tariffId, active);
        if (count == null || count == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Modalidad tarifaria no encontrada o inactiva");
    }

    private void audit(UUID actor, String action, UUID tariffId, String reason) {
        jdbc.update("""
                INSERT INTO dimension_tech.auditoria_eventos
                    (id, actor_usuario_id, accion, modulo, entidad, entidad_id, resultado, motivo, ocurrido_en)
                VALUES (?, ?, ?, 'TARIFAS', 'tarifas', ?, 'EXITO', ?, now())
                """, UUID.randomUUID(), actor, action, tariffId, reason);
    }

    private boolean blank(String value) { return value == null || value.isBlank(); }
    private String blankToNull(String value) { return blank(value) ? null : value.trim(); }

    private record Modality(String code, String name, String description, boolean defaultTariff) {}
    private record ExistingVersion(UUID id, Instant start, Instant end) {}
    private record VersionRow(UUID id, String currency, String formulaType, Instant start, Instant end,
                              UUID createdBy, Instant createdAt, String reason) {}
    private record TariffRow(UUID id, String code, String name, String description,
                             boolean defaultTariff, boolean active) {}

    public record TariffDetailInput(String workCode, String description, UUID equipmentTypeId,
                                    UUID brandId, UUID modelId, BigDecimal amount, boolean active) {
        public TariffDetailInput(String code, String description, UUID type, UUID brand, UUID model, BigDecimal amount) {
            this(code, description, type, brand, model, amount, true);
        }
    }
    public record CreateTariffVersion(String currency, String formulaType, Instant effectiveFrom,
                                      String reason, List<TariffDetailInput> details) {}
    public record TariffDetailView(UUID id, String workCode, String description, UUID equipmentTypeId,
                                   UUID brandId, UUID modelId, BigDecimal amount, boolean active, String scope) {}
    public record TariffVersionView(UUID id, String currency, String formulaType, Instant effectiveFrom,
                                    Instant effectiveUntil, UUID createdBy, Instant createdAt,
                                    String reason, List<TariffDetailView> details) {}
    public record TariffView(UUID id, String code, String name, String description,
                             boolean defaultTariff, boolean active, TariffVersionView currentVersion) {}
}
