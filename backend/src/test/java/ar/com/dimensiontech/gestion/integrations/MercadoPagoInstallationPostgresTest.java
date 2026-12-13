package ar.com.dimensiontech.gestion.integrations;

import ar.com.dimensiontech.gestion.integrations.mercadopago.MercadoPagoInstallation;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class MercadoPagoInstallationPostgresTest {
    @TempDir Path data;

    @Test
    void verifiesAndEnablesStoredCredentialsWithoutSerializingThem() throws Exception {
        String url = System.getenv("SCHEMA_TEST_DB_URL");
        assumeTrue(url != null && !url.isBlank());
        var source = new DriverManagerDataSource(url, System.getenv("SCHEMA_TEST_DB_USER"), System.getenv("SCHEMA_TEST_DB_PASSWORD"));
        var jdbc = new JdbcTemplate(source);
        var vault = new JceksInstallationSecretStore("", "", data.toString());
        var builder = RestClient.builder();
        var remote = MockRestServiceServer.bindTo(builder).build();
        String access = "TEST-acceso-sintetico-104";
        String publicKey = "TEST-publica-sintetica-104";
        remote.expect(requestTo("https://api.mercadopago.com/users/me"))
                .andExpect(header("Authorization", "Bearer " + access))
                .andRespond(withSuccess("{\"id\":1234104}", MediaType.APPLICATION_JSON));
        var configuration = new MercadoPagoInstallation(jdbc, vault, builder);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            assertTrue(configuration.save(access, publicKey).credentialsStored());
            assertEquals(409, assertThrows(ResponseStatusException.class, () -> configuration.enable(true, null))
                    .getStatusCode().value());
            assertTrue(configuration.verify().verified());
            assertTrue(configuration.enable(true, null).enabled());
            var effective = configuration.resolve(null);
            assertEquals("1234104", effective.accountReference());
            assertEquals(access, vault.require(effective.accessTokenSecretReference()));
            assertFalse(configuration.enable(false, null).enabled());
        });
        remote.verify();
        var status = new ObjectMapper().writeValueAsString(new MercadoPagoInstallation.Status(true, true, true));
        assertEquals("{\"credentialsStored\":true,\"verified\":true,\"enabled\":true}", status);
        assertEquals(PosixFilePermissions.fromString("rw-------"),
                Files.getPosixFilePermissions(data.resolve("secrets/integraciones.jceks")));
        assertEquals(PosixFilePermissions.fromString("rw-------"),
                Files.getPosixFilePermissions(data.resolve("secrets/.integraciones-password")));
    }
}
