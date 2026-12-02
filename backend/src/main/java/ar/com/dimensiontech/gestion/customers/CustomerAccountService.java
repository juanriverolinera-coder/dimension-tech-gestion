package ar.com.dimensiontech.gestion.customers;

import ar.com.dimensiontech.gestion.auth.AuthService;
import ar.com.dimensiontech.gestion.auth.AuthService.SessionUser;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CustomerAccountService {
    private static final BigDecimal ZERO = new BigDecimal("0.00");
    private final JdbcTemplate jdbc;
    private final AuthService auth;

    public CustomerAccountService(JdbcTemplate jdbc, AuthService auth) {
        this.jdbc = jdbc;
        this.auth = auth;
    }

    @Transactional(readOnly = true)
    public CustomerAccount statement(SessionUser actor, UUID customerId) {
        boolean administrator;
        try {
            auth.requireAdministrator(actor);
            administrator = true;
        } catch (ResponseStatusException notAdministrator) {
            administrator = false;
        }
        List<String> globalPermissions = administrator ? List.of() : auth.effectivePermissions(actor, null);
        if (!administrator && !hasFinancialAccountPermission(globalPermissions)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Se requiere permiso de consulta de ventas o caja para acceder al estado de cuenta");
        }
        Integer exists = jdbc.queryForObject("""
                SELECT count(*) FROM dimension_tech.clientes
                 WHERE id = ? AND upper(estado) <> 'ELIMINADO'
                """, Integer.class, customerId);
        if (exists == null || exists == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cliente no encontrado");
        }

        List<DocumentRow> source = jdbc.query("""
                SELECT d.id, d.tipo, d.numero_documento, d.fecha_emision, d.fecha_vencimiento,
                       d.importe_original, d.moneda, d.estado,
                       COALESCE(o.sucursal_id, v.sucursal_id,
                                orden_origen.sucursal_id, venta_origen.sucursal_id) AS sucursal_id,
                       COALESCE(p.aplicado, 0) AS pagos_aplicados,
                       COALESCE(c.compensado, 0) AS compensaciones_aplicadas
                  FROM dimension_tech.documentos_cuenta_corriente d
                  LEFT JOIN dimension_tech.ordenes o ON o.id = d.orden_id
                  LEFT JOIN dimension_tech.ventas v ON v.id = d.venta_id
                  LEFT JOIN dimension_tech.documentos_cuenta_corriente origen
                    ON origen.id = d.documento_relacionado_id
                  LEFT JOIN dimension_tech.ordenes orden_origen ON orden_origen.id = origen.orden_id
                  LEFT JOIN dimension_tech.ventas venta_origen ON venta_origen.id = origen.venta_id
                  LEFT JOIN LATERAL (
                      SELECT SUM(CASE WHEN pa.reversa_de_id IS NULL
                                      THEN pa.importe_aplicado_documento
                                      ELSE -pa.importe_aplicado_documento END) AS aplicado
                        FROM dimension_tech.pagos_aplicaciones pa
                       WHERE pa.documento_cuenta_corriente_id = d.id
                  ) p ON true
                  LEFT JOIN LATERAL (
                      SELECT COALESCE(SUM(cc.importe), 0) - COALESCE((
                          SELECT SUM(cr.importe)
                            FROM dimension_tech.documentos_compensaciones_reversas cr
                            JOIN dimension_tech.documentos_compensaciones cx ON cx.id = cr.compensacion_id
                           WHERE cx.documento_credito_id = d.id OR cx.documento_deuda_id = d.id
                      ), 0) AS compensado
                        FROM dimension_tech.documentos_compensaciones cc
                       WHERE cc.documento_credito_id = d.id OR cc.documento_deuda_id = d.id
                  ) c ON true
                 WHERE d.cliente_id = ?
                   AND d.tipo IN ('deuda_cliente', 'credito_cliente')
                 ORDER BY d.fecha_emision, d.creado_en, d.id
                """, (rs, row) -> new DocumentRow(
                rs.getObject("id", UUID.class), rs.getString("tipo"),
                rs.getString("numero_documento"), rs.getObject("fecha_emision", LocalDate.class),
                rs.getObject("fecha_vencimiento", LocalDate.class),
                rs.getBigDecimal("importe_original"), rs.getString("moneda").trim(),
                rs.getString("estado"), rs.getObject("sucursal_id", UUID.class),
                rs.getBigDecimal("pagos_aplicados"), rs.getBigDecimal("compensaciones_aplicadas")),
                customerId);

        List<CustomerAccountDocument> visible = new ArrayList<>();
        Map<String, CurrencyAccumulator> totals = new LinkedHashMap<>();
        boolean complete = true;
        for (DocumentRow row : source) {
            if (row.branchId() == null && !administrator) {
                complete = false;
                continue;
            }
            if (row.branchId() != null && !administrator) {
                List<String> permissions;
                try {
                    permissions = auth.effectivePermissions(actor, row.branchId());
                } catch (ResponseStatusException forbiddenBranch) {
                    complete = false;
                    continue;
                }
                if (!hasFinancialAccountPermission(permissions)) {
                    complete = false;
                    continue;
                }
            }
            BigDecimal original = money(row.originalAmount());
            BigDecimal paid = money(row.paymentsApplied()).max(ZERO);
            BigDecimal compensated = money(row.compensationsApplied()).max(ZERO);
            boolean voided = List.of("ANULADO", "ANULADA", "CANCELADO", "CANCELADA")
                    .contains(row.status().toUpperCase(java.util.Locale.ROOT));
            String kind = row.type().equalsIgnoreCase("deuda_cliente") ? "DEUDA" : "CREDITO";
            BigDecimal balance = ZERO;
            if (!voided) {
                balance = "DEUDA".equals(kind)
                        ? original.subtract(paid).subtract(compensated)
                        : original.subtract(compensated);
            }
            balance = balance.max(ZERO).setScale(2, RoundingMode.HALF_UP);
            String currency = row.currency().toUpperCase(java.util.Locale.ROOT);
            CurrencyAccumulator total = totals.computeIfAbsent(currency, ignored -> new CurrencyAccumulator());
            if ("DEUDA".equals(kind)) total.receivable = total.receivable.add(balance);
            else total.credit = total.credit.add(balance);

            visible.add(new CustomerAccountDocument(row.id(), kind, row.number(), row.issueDate(),
                    row.dueDate(), original, paid, compensated, balance, currency,
                    row.status(), row.branchId()));
        }
        List<CustomerAccountCurrencyBalance> balances = totals.entrySet().stream()
                .map(entry -> new CustomerAccountCurrencyBalance(entry.getKey(),
                        money(entry.getValue().receivable), money(entry.getValue().credit),
                        money(entry.getValue().receivable.subtract(entry.getValue().credit))))
                .toList();
        return new CustomerAccount(customerId, visible, balances, complete);
    }

    private boolean hasFinancialAccountPermission(List<String> permissions) {
        return permissions.contains("ventas.ver") || permissions.contains("ventas.crear")
                || permissions.contains("caja.ver") || permissions.contains("caja.crear")
                || permissions.contains("*");
    }

    private BigDecimal money(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2, RoundingMode.HALF_UP);
    }

    private static final class CurrencyAccumulator {
        private BigDecimal receivable = ZERO;
        private BigDecimal credit = ZERO;
    }

    private record DocumentRow(UUID id, String type, String number, LocalDate issueDate,
                               LocalDate dueDate, BigDecimal originalAmount, String currency,
                               String status, UUID branchId, BigDecimal paymentsApplied,
                               BigDecimal compensationsApplied) {}

    public record CustomerAccount(UUID customerId, List<CustomerAccountDocument> documents,
                                  List<CustomerAccountCurrencyBalance> balances, boolean complete) {}
    public record CustomerAccountCurrencyBalance(String currency, BigDecimal receivableOutstanding,
                                                  BigDecimal availableCredit, BigDecimal netBalance) {}
    public record CustomerAccountDocument(UUID id, String type, String number, LocalDate issueDate,
                                           LocalDate dueDate, BigDecimal originalAmount,
                                           BigDecimal paymentsApplied, BigDecimal compensationsApplied,
                                           BigDecimal balance, String currency, String status,
                                           UUID branchId) {}
}
