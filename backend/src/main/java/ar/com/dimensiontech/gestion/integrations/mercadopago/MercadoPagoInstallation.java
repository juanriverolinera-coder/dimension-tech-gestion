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
                && credentials.account().equals(fallback.accountReference())
                && PointEnvironment.from(fallback.environment()) == credentials.environment();
        return new IntegrationProperties.MercadoPago(credentials.enabled(), credentials.environment().apiName, "https://api.mercadopago.com",
                credentials.access(), sameLegacyAccount ? fallback.webhookSecretReference() : null,
                credentials.account(), null);
    }

    public Status status() {
        var row = read(false);
        return row == null ? new Status(false, false, false, "sandbox")
                : new Status(true, row.verified(), row.enabled(), row.environment().apiName);
    }

    @Transactional
    public Status save(String access, String publicKey, String requestedEnvironment) {
        var environment = requestedEnvironment == null
                ? (access.startsWith("TEST-") ? PointEnvironment.SANDBOX : PointEnvironment.PRODUCTION)
                : PointEnvironment.from(requestedEnvironment);
        if (environment == null || !validCredential(access)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El Access Token debe comenzar con TEST- o APP_USR- y contener un valor válido");
        }
        if (environment == PointEnvironment.PRODUCTION && !access.startsWith("APP_USR-")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "El Access Token no corresponde al entorno seleccionado");
        }
        if (!validCredential(publicKey)
                || (environment == PointEnvironment.PRODUCTION && !publicKey.startsWith("APP_USR-"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Ingresá una Public Key válida para el entorno seleccionado");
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
        var previousEnvironment = previous == null ? PointEnvironment.SANDBOX : previous.environment();
        if (previousEnvironment != environment) {
            retireBindings(previousEnvironment, previous == null ? null : previous.account());
        }
        jdbc.update("""
                INSERT INTO dimension_tech.mercado_pago_instalacion (id, acceso_ref, publica_ref, ambiente)
                VALUES (1, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET acceso_ref = excluded.acceso_ref, publica_ref = excluded.publica_ref,
                    cuenta_externa_ref = CASE WHEN mercado_pago_instalacion.ambiente = excluded.ambiente
                        THEN mercado_pago_instalacion.cuenta_externa_ref ELSE NULL END,
                    ambiente = excluded.ambiente, verificada_en = NULL, habilitada = false
                """, accessRef, publicRef, environment.apiName);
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

    private boolean validCredential(String credential) {
        return credential.matches("(TEST-|APP_USR-)[A-Za-z0-9_-]{10,504}");
    }

    @Transactional
    public Status verify() {
        var row = read(false);
        if (row == null) throw new ResponseStatusException(HttpStatus.CONFLICT, "Guardá primero las credenciales de Mercado Pago");
        String account;
        String access;
        JsonNode response;
        try {
            access = vault.require(row.access());
            response = http.get().uri("/users/me").headers(headers -> headers.setBearerAuth(access))
                    .retrieve().body(JsonNode.class);
            account = response == null ? "" : response.path("id").asText();
        } catch (org.springframework.web.client.RestClientResponseException ex) {
            if (ex.getStatusCode().value() == 401 || ex.getStatusCode().value() == 403) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Mercado Pago rechazó el Access Token. Revisá que esté vigente y pertenezca al entorno seleccionado");
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Mercado Pago no pudo verificar el Access Token");
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "No se pudo conectar con Mercado Pago para verificar el Access Token");
        }
        if (response != null && response.hasNonNull("site_id") && !"MLA".equals(response.path("site_id").asText())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Point requiere una cuenta de Mercado Pago Argentina");
        }
        boolean testAccount = response != null && java.util.stream.StreamSupport.stream(
                response.path("tags").spliterator(), false).anyMatch(tag -> "test_user".equals(tag.asText()));
        if (row.environment() == PointEnvironment.SANDBOX && access.startsWith("APP_USR-") && !testAccount) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Para usar un Access Token APP_USR- en Sandbox, Mercado Pago debe identificar la cuenta como cuenta de prueba");
        }
        if (row.environment() == PointEnvironment.PRODUCTION && testAccount) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "La cuenta de prueba no puede activarse en Producción");
        }
        if (!account.matches("[0-9]{1,24}")) throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                "Mercado Pago no devolvió una cuenta válida");
        jdbc.execute("SELECT pg_advisory_xact_lock(104, 1)");
        boolean accountChanged = row.account() != null && !row.account().equals(account);
        if (accountChanged) requireIdle(row.account());
        int updated = jdbc.update("""
                UPDATE dimension_tech.mercado_pago_instalacion SET cuenta_externa_ref = ?, verificada_en = now(),
                       habilitada = habilitada AND NOT ?
                 WHERE id = 1 AND acceso_ref = ?
                """, account, accountChanged, row.access());
        if (updated != 1) throw new ResponseStatusException(HttpStatus.CONFLICT, "Las credenciales cambiaron. Volvé a probar la conexión");
        if (accountChanged) retireBindings(row.environment(), row.account());
        return status();
    }

    @Transactional
    public Status enable(boolean enabled, UUID actorId) {
        jdbc.execute("SELECT pg_advisory_xact_lock(104, 1)");
        var row = read(true);
        if (row == null) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Guardá primero las credenciales de Mercado Pago");
        if (enabled && !row.verified()) {
            verify();
            row = read(true);
        }
        if (!enabled) requireIdle(row.account());
        if (enabled) jdbc.update("""
                INSERT INTO dimension_tech.configuracion_integraciones
                    (proveedor, producto, ambiente, cuenta_externa_ref, estado, configurada_por, creada_en)
                SELECT 'MERCADO_PAGO', 'POINT', ?, ?, 'ACTIVA', ?, now()
                WHERE NOT EXISTS (SELECT 1 FROM dimension_tech.configuracion_integraciones
                    WHERE upper(proveedor) = 'MERCADO_PAGO' AND upper(producto) = 'POINT'
                    AND lower(ambiente) IN (?, ?) AND upper(estado) IN ('ACTIVO','ACTIVA')
                    AND cuenta_externa_ref = ?)
                """, row.environment().databaseName, row.account(), actorId,
                row.environment().apiName, row.environment().databaseName, row.account());
        jdbc.update("UPDATE dimension_tech.mercado_pago_instalacion SET habilitada = ? WHERE id = 1", enabled);
        return status();
    }

    private void retireBindings(PointEnvironment environment, String account) {
        jdbc.update("""
                UPDATE dimension_tech.integraciones_terminales t
                   SET activo = false, estado_vinculacion = 'DESVINCULADA'
                  FROM dimension_tech.configuracion_integraciones c
                 WHERE t.configuracion_integracion_id = c.id AND t.activo
                   AND upper(c.proveedor) = 'MERCADO_PAGO' AND upper(c.producto) = 'POINT'
                   AND lower(c.ambiente) IN (?, ?) AND (?::varchar IS NULL OR c.cuenta_externa_ref = ?)
                """, environment.apiName, environment.databaseName, account, account);
    }

    private void requireIdle(String account) {
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM dimension_tech.operaciones_pago
                 WHERE proveedor = 'MERCADO_PAGO' AND (?::varchar IS NULL OR cuenta_proveedor_ref = ?)
                   AND estado NOT IN ('CONFIRMADA', 'RECHAZADA', 'CANCELADA', 'REVERSADA'))
                """, Boolean.class, account, account))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Resolvé los cobros Point pendientes antes de cambiar la integración");
        }
    }

    private Credentials read(boolean lock) {
        return jdbc.query("""
                SELECT acceso_ref, publica_ref, cuenta_externa_ref, verificada_en IS NOT NULL, habilitada, ambiente
                  FROM dimension_tech.mercado_pago_instalacion WHERE id = 1
                """ + (lock ? " FOR UPDATE" : ""), (rs, n) -> new Credentials(rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getBoolean(4), rs.getBoolean(5), PointEnvironment.from(rs.getString(6)))).stream().findFirst().orElse(null);
    }

    private record Credentials(String access, String publicKey, String account, boolean verified, boolean enabled, PointEnvironment environment) {}
    public record Status(boolean credentialsStored, boolean verified, boolean enabled, String environment) {}
}
