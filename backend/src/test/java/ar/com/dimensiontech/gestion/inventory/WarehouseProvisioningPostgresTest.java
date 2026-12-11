package ar.com.dimensiontech.gestion.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named = "SCHEMA_TEST_DB_URL", matches = ".+")
class WarehouseProvisioningPostgresTest {
    @Test
    void provisionsOnceAndPreservesExistingWarehouses() {
        var source = new DriverManagerDataSource(System.getenv("SCHEMA_TEST_DB_URL"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_USER", "postgres"),
                System.getenv().getOrDefault("SCHEMA_TEST_DB_PASSWORD", "postgres"));
        var jdbc = new JdbcTemplate(source);
        new TransactionTemplate(new DataSourceTransactionManager(source)).executeWithoutResult(tx -> {
            tx.setRollbackOnly();
            UUID organization = UUID.randomUUID();
            UUID branch = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO dimension_tech.organizaciones
                        (id, razon_social, tipo_organizacion, pais, estado, creado_en, actualizado_en)
                    VALUES (?, 'Prueba depósito', 'empresa', 'AR', 'activa', now(), now())
                    """, organization);
            jdbc.update("""
                    INSERT INTO dimension_tech.sucursales
                        (id, organizacion_id, codigo, nombre, tipo, pais, zona_horaria, estado, creada_en, actualizada_en)
                    VALUES (?, ?, 'DEP-TEST', 'Prueba depósito', 'principal', 'AR', 'America/Argentina/Buenos_Aires', 'activa', now(), now())
                    """, branch, organization);
            jdbc.update("""
                    INSERT INTO dimension_tech.depositos (sucursal_id, codigo, nombre, tipo, permite_venta, activo)
                    VALUES (?, 'ANTERIOR', 'Anterior', 'PRINCIPAL', false, false),
                           (?, 'CUARENTENA', 'Cuarentena', 'CUARENTENA', false, true)
                    """, branch, branch);
            jdbc.query("SELECT dimension_tech.asegurar_deposito_operativo(?)", rs -> null, branch);
            UUID principal = jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.depositos WHERE sucursal_id = ? AND activo AND tipo = 'PRINCIPAL'
                    """, UUID.class, branch);
            jdbc.query("SELECT dimension_tech.asegurar_deposito_operativo(?)", rs -> null, branch);
            assertEquals(principal, jdbc.queryForObject("""
                    SELECT id FROM dimension_tech.depositos WHERE sucursal_id = ? AND activo AND tipo = 'PRINCIPAL'
                    """, UUID.class, branch));
            assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM dimension_tech.depositos WHERE sucursal_id = ?", Integer.class, branch));
        });
    }
}
