package ar.com.dimensiontech.gestion.budgets;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import ar.com.dimensiontech.gestion.budgets.TariffService.*;
import ar.com.dimensiontech.gestion.equipment.EquipmentService;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.*;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class LaborImportService {
    private final AuthService auth;
    private final JdbcTemplate jdbc;
    private final TariffService tariffs;
    private final EquipmentService equipment;

    public LaborImportService(AuthService auth, JdbcTemplate jdbc, TariffService tariffs, EquipmentService equipment) {
        this.auth = auth;
        this.jdbc = jdbc;
        this.tariffs = tariffs;
        this.equipment = equipment;
    }

    public record Summary(int created, int updated, int unchanged, int omitted, int repeated,
                          List<String> newTypes, String revision) {}
    private record Key(String service, String type) {}
    private record Type(UUID id, String code, String name) {}

    @Transactional
    public Summary process(SessionUser actor, MultipartFile file, String confirmation) {
        auth.requireAdministrator(actor);
        if (file.isEmpty() || file.getSize() > 5 * 1024 * 1024)
            throw LaborSheet.error("Seleccioná un archivo de hasta 5 MB con datos.");
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw LaborSheet.error("No se pudo leer el archivo adjunto.");
        }
        var sheet = LaborSheet.read(Objects.toString(file.getOriginalFilename(), ""), bytes);
        boolean apply = confirmation != null;
        if (apply) {
            jdbc.query("SELECT pg_advisory_xact_lock(hashtext('labor-import'))", rs -> null);
            jdbc.query("SELECT id FROM dimension_tech.tarifas ORDER BY id FOR UPDATE", (rs, n) -> rs.getObject(1));
        }
        var catalog = tariffs.administration(actor);
        var types = jdbc.query("""
                SELECT id, codigo, nombre FROM dimension_tech.tipos_equipo
                 WHERE upper(estado) IN ('ACTIVO', 'ACTIVA') ORDER BY id
                """, (rs, n) -> new Type(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)));
        var aliases = new HashMap<String, String>();
        for (Type type : types) {
            String id = type.id().toString();
            aliases.putIfAbsent(LaborSheet.normalize(type.code()), id);
            for (String alias : type.name().split("/")) aliases.putIfAbsent(LaborSheet.normalize(alias), id);
        }
        for (Type type : types) aliases.put(LaborSheet.normalize(type.name()), type.id().toString());

        long last = jdbc.queryForObject("""
                SELECT coalesce(max(substring(upper(codigo_trabajo) from 4)::bigint), 0)
                  FROM dimension_tech.tarifas_detalles WHERE upper(codigo_trabajo) ~ '^MO-[0-9]{1,15}$'
                """, Long.class);
        String revision = DigestUtils.sha256Hex(DigestUtils.sha256Hex(bytes) + types + last + catalog.stream()
                .map(t -> t.id() + ":" + (t.currentVersion() == null ? "" : t.currentVersion().id())).sorted().toList());
        if (apply && !revision.equals(confirmation))
            throw conflict("La planilla o el tarifario cambió. Volvé a generar la vista previa.");

        Map<Key, LaborSheet.Line> rows = new LinkedHashMap<>();
        Map<String, String> newTypes = new LinkedHashMap<>();
        for (var row : sheet.lines()) {
            String name = LaborSheet.normalize(row.equipment());
            String type = switch (name) {
                case "", "general", "todos", "todos los equipos" -> "";
                default -> aliases.getOrDefault(name, "new:" + name);
            };
            if (type.startsWith("new:")) newTypes.putIfAbsent(type, row.equipment());
            var previous = rows.putIfAbsent(new Key(LaborSheet.normalize(row.service()), type), row);
            if (previous != null && !previous.prices().equals(row.prices()))
                throw LaborSheet.error("Las filas " + previous.number() + " y " + row.number()
                        + " repiten servicio y equipo con importes distintos.");
        }
        if (apply && !catalog.stream().map(TariffView::code).toList().containsAll(LaborSheet.CODES))
            catalog = tariffs.initializeCatalog(actor);

        Map<String, Map<Key, TariffDetailView>> byList = new HashMap<>();
        Map<Key, String> codes = new HashMap<>();
        for (var list : catalog) {
            if (!LaborSheet.CODES.contains(list.code()) || list.currentVersion() == null) continue;
            var version = list.currentVersion();
            if (!"ARS".equals(version.currency()) || !"IMPORTE_DIRECTO".equals(version.formulaType()))
                throw conflict("La lista " + list.name() + " no utiliza importes directos en ARS.");
            var index = new HashMap<Key, TariffDetailView>();
            byList.put(list.code(), index);
            for (var item : version.details()) {
                if (item.brandId() != null || item.modelId() != null) continue;
                Key key = new Key(LaborSheet.normalize(item.description()), Objects.toString(item.equipmentTypeId(), ""));
                if (index.put(key, item) != null && rows.containsKey(key))
                    throw conflict("Hay más de un servicio equivalente en " + list.name() + " para " + item.description());
                codes.putIfAbsent(key, item.workCode());
            }
        }
        int created = 0, updated = 0;
        var changedLists = new HashSet<String>();
        for (var entry : rows.entrySet()) {
            Key key = entry.getKey();
            boolean changed = false;
            for (String list : LaborSheet.CODES) {
                var item = byList.getOrDefault(list, Map.of()).get(key);
                var price = entry.getValue().prices().get(LaborSheet.CODES.indexOf(list));
                if (item == null || item.amount() == null || item.amount().compareTo(price) != 0) {
                    changedLists.add(list);
                    changed = true;
                }
            }
            if (!codes.containsKey(key)) {
                codes.put(key, String.format(Locale.ROOT, "MO-%03d", ++last));
                created++;
            } else if (changed) updated++;
        }
        if (apply) {
            Map<String, UUID> added = new HashMap<>();
            newTypes.forEach((key, value) -> added.put(key, equipment.createType(actor, value, false).id()));
            for (var list : catalog) {
                if (!changedLists.contains(list.code())) continue;
                int column = LaborSheet.CODES.indexOf(list.code());
                Map<UUID, BigDecimal> replacements = new HashMap<>();
                List<TariffDetailInput> details = new ArrayList<>();
                for (var entry : rows.entrySet()) {
                    var key = entry.getKey();
                    var row = entry.getValue();
                    var existing = byList.getOrDefault(list.code(), Map.of()).get(key);
                    if (existing != null) replacements.put(existing.id(), row.prices().get(column));
                    else {
                        UUID typeId = key.type().isEmpty() ? null : key.type().startsWith("new:")
                                ? added.get(key.type()) : UUID.fromString(key.type());
                        details.add(new TariffDetailInput(codes.get(key), row.service(), typeId, null, null,
                                row.prices().get(column)));
                    }
                }
                if (list.currentVersion() != null) {
                    for (var item : list.currentVersion().details()) {
                        details.add(new TariffDetailInput(item.workCode(), item.description(), item.equipmentTypeId(),
                                item.brandId(), item.modelId(), replacements.getOrDefault(item.id(), item.amount()), item.active()));
                    }
                }
                tariffs.createVersion(actor, list.id(), new CreateTariffVersion("ARS", "IMPORTE_DIRECTO",
                        null, "Importación de planilla de mano de obra", details));
            }
        }
        return new Summary(created, updated, rows.size() - created - updated, sheet.omitted(),
                sheet.lines().size() - rows.size(), List.copyOf(newTypes.values()), revision);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
