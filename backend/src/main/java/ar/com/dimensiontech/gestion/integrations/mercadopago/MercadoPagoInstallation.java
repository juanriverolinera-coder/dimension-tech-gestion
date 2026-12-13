package ar.com.dimensiontech.gestion.integrations.mercadopago;

import ar.com.dimensiontech.gestion.integrations.InstallationSecretStore;
import ar.com.dimensiontech.gestion.integrations.IntegrationProperties;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MercadoPagoInstallation {
    private final JdbcTemplate jdbc;
    private final InstallationSecretStore vault;
    private final RestClient http;

    public MercadoPagoInstallation(JdbcTemplate jdbc, InstallationSecretStore vault, RestClient.Builder http) {
        this.jdbc = jdbc;
        this.vault = vault;
        this.http = http.clone().baseUrl("https://api.mercadopago.com").build();
    }

    public IntegrationProperties.MercadoPago resolve(IntegrationProperties.MercadoPago fallback) {
        var credentials = read(false);
        if (credentials == null) return fallback;
        boolean sameLegacyAccount = fallback != null && credentials.account() != null
                && credentials.account().equals(fallback.accountReference());
        return new IntegrationProperties.MercadoPago(credentials.enabled(), "sandbox", "https://api.mercadopago.com",
                credentials.access(), sameLegacyAccount ? fallback.webhookSecretReference() : null,
                credentials.account(), null);
    }

    public Status status() {
        var row = read(false);
        return row == null ? new Status(false, false, false) : new Status(true, row.verified(), row.enabled());
    }

    @Transactional
    public Status save(String access, String publicKey) {
        // The existing settlement and webhook ledger supports the sandbox only.
        if (!access.matches("TEST-[A-Za-z0-9_-]{10,508}") || !publicKey.matches("TEST-[A-Za-z0-9_-]{10,508}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ingresá un Access Token y una Public Key de prueba");
        }
        jdbc.execute("SELECT pg_advisory_xact_lock(104, 1)");
        var previous = read(true);
        requireIdle(previous == null ? null : previous.account());
        String scope = "mercado-pago-" + UUID.randomUUID();
        String accessRef;
        String publicRef;
        try {
            accessRef = vault.put(scope, "access-token", access);
            publicRef = vault.put(scope, "public-key", publicKey);
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "No se pudieron guardar las credenciales en el almacén seguro");
        }
        jdbc.update("""
                INSERT INTO dimension_tech.mercado_pago_instalacion (id, acceso_ref, publica_ref)
                VALUES (1, ?, ?)
                ON CONFLICT (id) DO UPDATE SET acceso_ref = excluded.acceso_ref, publica_ref = excluded.publica_ref,
                    verificada_en = NULL, habilitada = false
                """, accessRef, publicRef);
        if (previous != null) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() {
                            try { vault.delete(previous.access()); vault.delete(previous.publicKey()); }
                            catch (RuntimeException ignored) { /* Unreferenced credentials are never returned by the API. */ }
                        }
                    });
        }
        return status();
    }

    @Transactional
    public Status verify() {
        var row = read(false);
        if (row == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "Guardá primero las credenciales de prueba");
        String account;
        try {
            var response = http.get().uri("/users/me").headers(headers -> headers.setBearerAuth(vault.require(row.access())))
                    .retrieve().body(JsonNode.class);
            account = response == null ? "" : response.path("id").asText();
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago no pudo verificar el Access Token de prueba");
        }
        if (!account.matches("[0-9]{1,24}")) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "Mercado Pago no devolvió una cuenta válida");
        if (row.account() != null && !row.account().equals(account)) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Las credenciales nuevas deben corresponder a la misma cuenta ya vinculada");
        int updated = jdbc.update("""
                UPDATE dimension_tech.mercado_pago_instalacion SET cuenta_externa_ref = ?, verificada_en = now()
                 WHERE id = 1 AND acceso_ref = ?
                """, account, row.access());
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "Las credenciales cambiaron. Volvé a probar la conexión");
        return status();
    }

    @Transactional
    public Status enable(boolean enabled, UUID actorId) {
        jdbc.execute("SELECT pg_advisory_xact_lock(104, 1)");
        var row = read(true);
        if (row == null || (enabled && !row.verified())) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Guardá las credenciales y probá la conexión antes de activar Mercado Pago");
        if (!enabled) requireIdle(row.account());
        if (enabled) jdbc.update("""
                INSERT INTO dimension_tech.configuracion_integraciones
                    (proveedor, producto, ambiente, cuenta_externa_ref, estado, configurada_por, creada_en)
                SELECT 'MERCADO_PAGO', 'POINT', 'prueba', ?, 'ACTIVA', ?, now()
                WHERE NOT EXISTS (SELECT 1 FROM dimension_tech.configuracion_integraciones
                    WHERE upper(proveedor) = 'MERCADO_PAGO' AND upper(producto) = 'POINT'
                    AND lower(ambiente) IN ('prueba','sandbox') AND upper(estado) IN ('ACTIVO','ACTIVA')
                    AND cuenta_externa_ref = ?)
                """, row.account(), actorId, row.account());
        jdbc.update("UPDATE dimension_tech.mercado_pago_instalacion SET habilitada = ? WHERE id = 1", enabled);
        return status();
    }

    private void requireIdle(String account) {
        if (account == null) return;
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.operaciones_pago
                 WHERE proveedor = 'MERCADO_PAGO' AND cuenta_proveedor_ref = ?
                   AND estado NOT IN ('CONFIRMADA', 'RECHAZADA', 'CANCELADA', 'REVERSADA'))
                """, Boolean.class, account))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Resolvé los cobros Point pendientes antes de cambiar la integración");
        }
    }

    private Credentials read(boolean lock) {
        return jdbc.query("""
                SELECT acceso_ref, publica_ref, cuenta_externa_ref, verificada_en IS NOT NULL, habilitada
                  FROM dimension_tech.mercado_pago_instalacion WHERE id = 1
                """ + (lock ? " FOR UPDATE" : ""), (rs, n) -> new Credentials(rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getBoolean(4), rs.getBoolean(5))).stream().findFirst().orElse(null);
    }

    private record Credentials(String access, String publicKey, String account, boolean verified, boolean enabled) {}
    public record Status(boolean credentialsStored, boolean verified, boolean enabled) {}
}
