package ar.com.dimensiontech.gestion.integrations.arca;

import ar.com.dimensiontech.gestion.integrations.arca.ArcaGateway.AuthorizeVoucher;
import ar.com.dimensiontech.gestion.integrations.arca.ArcaGateway.FiscalCatalogEntry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Short-lived in-memory cache of ARCA's authoritative fiscal catalogs; fails closed if refresh fails. */
@Service
public class ArcaFiscalCatalogService {
    private static final Duration TTL = Duration.ofHours(6);
    // RG 5616. Limit the backup to known combinations for ordinary invoices.
    private static final List<FiscalCatalogEntry> BACKUP = List.of(
            new FiscalCatalogEntry(5, "Consumidor Final", null, null, "B,C"),
            new FiscalCatalogEntry(1, "IVA Responsable Inscripto", null, null, "A,C"),
            new FiscalCatalogEntry(6, "Responsable Monotributo", null, null, "A,C"),
            new FiscalCatalogEntry(4, "IVA Sujeto Exento", null, null, "B,C"));
    private final ArcaGateway gateway;
    private volatile Snapshot snapshot;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    public ArcaFiscalCatalogService(ArcaGateway gateway) {
        this.gateway = gateway;
    }

    public List<FiscalCatalogEntry> vatRates() {
        return catalogs().vatRates();
    }

    public List<FiscalCatalogEntry> taxTypes() {
        return catalogs().taxTypes();
    }

    public List<FiscalCatalogEntry> receiverVatConditions() {
        return catalogs().receiverConditions();
    }

    public List<FiscalCatalogEntry> receiverVatConditions(String voucherClass) {
        if (voucherClass == null || voucherClass.isBlank()) return receiverVatConditions();
        return catalogs().receiverConditions().stream()
                .filter(entry -> sameVoucherClass(voucherClass, entry.voucherClass())).toList();
    }

    public void validate(AuthorizeVoucher voucher) {
        Snapshot current = catalogs();
        Set<Integer> rateIds = current.vatRates().stream().map(FiscalCatalogEntry::id).collect(Collectors.toSet());
        boolean validReceiverCondition = current.receiverConditions().stream()
                .anyMatch(entry -> entry.id() == parseId(voucher.receiverTaxCondition())
                        && sameVoucherClass(voucher.voucherClass(), entry.voucherClass()));
        if (!validReceiverCondition) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La condición IVA del receptor no figura en el catálogo vigente de ARCA");
        }
        Set<Integer> taxIds = current.taxTypes().stream().map(FiscalCatalogEntry::id).collect(Collectors.toSet());
        if (voucher.fiscalTaxes() != null) {
            for (var tax : voucher.fiscalTaxes()) {
                if (tax == null || !taxIds.contains(tax.id())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "El tipo de tributo no figura en el catálogo vigente de ARCA");
                }
            }
        }
        if (voucher.lines() != null) {
            for (var line : voucher.lines()) {
                if (line == null || !rateIds.contains(line.ivaRateId())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "La alícuota de IVA no figura en el catálogo vigente de ARCA");
                }
            }
        }
    }

    private Snapshot catalogs() {
        String environment = jdbc == null ? "HOMOLOGACION" : jdbc.queryForObject("""
                SELECT coalesce((SELECT ambiente FROM dimension_tech.arca_instalacion_configuracion WHERE id = 1), 'HOMOLOGACION')
                """, String.class);
        Snapshot current = snapshot;
        if (current != null && current.environment().equals(environment) && current.expiresAt().isAfter(Instant.now())) return current;
        synchronized (this) {
            current = snapshot;
            if (current != null && current.environment().equals(environment) && current.expiresAt().isAfter(Instant.now())) return current;
            List<FiscalCatalogEntry> rates = gateway.vatRates();
            List<FiscalCatalogEntry> remote;
            try {
                remote = gateway.receiverVatConditions(null);
            } catch (ResponseStatusException failure) {
                if (!failure.getStatusCode().is5xxServerError()) throw failure;
                remote = List.of();
            }
            var conditions = new java.util.ArrayList<FiscalCatalogEntry>();
            if (remote != null) conditions.addAll(remote);
            boolean usingBackup = false;
            for (var known : BACKUP) {
                if (conditions.stream().noneMatch(row -> row.id() == known.id()
                        && row.voucherClass() != null && !row.voucherClass().isBlank())) {
                    conditions.removeIf(row -> row.id() == known.id());
                    conditions.add(known);
                    usingBackup = true;
                }
            }
            List<FiscalCatalogEntry> taxes = gateway.taxTypes();
            if (rates == null || rates.isEmpty() || conditions == null || conditions.isEmpty()
                    || taxes == null || taxes.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "ARCA devolvió catálogos fiscales incompletos; se bloqueó la emisión");
            }
            snapshot = new Snapshot(List.copyOf(rates), List.copyOf(conditions), List.copyOf(taxes), Instant.now().plus(usingBackup ? Duration.ofMinutes(5) : TTL), environment);
            return snapshot;
        }
    }

    private boolean sameVoucherClass(String requested, String returned) {
        if (requested == null || returned == null) return false;
        for (String group : returned.toUpperCase(java.util.Locale.ROOT).split("[^A-Z0-9]+")) {
            if (requested.equalsIgnoreCase(group)
                    || ("BU".equalsIgnoreCase(requested) && "49".equals(group))
                    || ("49".equals(requested) && "BU".equals(group))) return true;
            if (group.matches("[ABCM]+") && requested.length() == 1
                    && group.contains(requested.toUpperCase(java.util.Locale.ROOT))) return true;
        }
        return false;
    }

    private int parseId(String value) {
        try {
            return Integer.parseInt(value);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El identificador de condición IVA del receptor es inválido");
        }
    }

    private record Snapshot(List<FiscalCatalogEntry> vatRates,
            List<FiscalCatalogEntry> receiverConditions, List<FiscalCatalogEntry> taxTypes, Instant expiresAt, String environment) {}
}
