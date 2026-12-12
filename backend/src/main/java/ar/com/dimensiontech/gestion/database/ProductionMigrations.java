package ar.com.dimensiontech.gestion.database;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "dimension-tech.database.migrate-on-start", havingValue = "true")
public class ProductionMigrations implements InitializingBean {
    private static final Logger log = LoggerFactory.getLogger(ProductionMigrations.class);
    private static final Pattern FILENAME = Pattern.compile("([0-9]{4})_[a-zA-Z0-9_-]+\\.sql");
    private static final Pattern WRAPPED = Pattern.compile(
            "\\A((?:\\s|--[^\\r\\n]*(?:\\R|$))*)BEGIN;\\s*(.*?)\\s*COMMIT;\\s*\\z",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private final DataSource dataSource;

    public ProductionMigrations(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void afterPropertiesSet() throws IOException, SQLException {
        var migrations = load();
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                apply(connection, migrations);
                connection.commit();
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollback) {
                    failure.addSuppressed(rollback);
                }
                throw failure;
            }
        }
        log.info("Esquema dimension_tech verificado hasta {}", migrations.getLast().name());
    }

    private void apply(Connection connection, List<Migration> migrations) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("SELECT pg_advisory_xact_lock(681403, 1)");
            try (var status = statement.executeQuery("""
                    SELECT current_setting('server_version_num')::int / 10000,
                           to_regnamespace('dimension_tech') IS NOT NULL,
                           to_regclass('dimension_deploy.schema_migrations') IS NOT NULL
                    """)) {
                status.next();
                if (status.getInt(1) != 16) throw new IllegalStateException("El despliegue requiere PostgreSQL 16");
                boolean schema = status.getBoolean(2);
                boolean history = status.getBoolean(3);
                if (schema != history) {
                    throw new IllegalStateException("El esquema dimension_tech y su historial no coinciden. Verificá el origen de la base antes de migrar.");
                }
                if (!history) initializeHistory(connection);
            }

            var applied = new HashMap<String, String>();
            try (var rows = statement.executeQuery("SELECT filename, checksum FROM dimension_deploy.schema_migrations")) {
                while (rows.next()) applied.put(rows.getString(1), rows.getString(2));
            }
            if (applied.size() > migrations.size()) {
                throw new IllegalStateException("La base contiene migraciones ajenas a esta versión");
            }
            // El historial existente debe ser un prefijo exacto del SQL incluido en este JAR.
            for (int i = 0; i < applied.size(); i++) {
                var migration = migrations.get(i);
                if (!migration.checksum().equals(applied.get(migration.name()))) {
                    throw new IllegalStateException("Historial o huella de migración incorrectos: " + migration.name());
                }
            }
            for (var migration : migrations.subList(applied.size(), migrations.size())) {
                applyMigration(connection, statement, migration);
            }
            if (!catalogoCompleto(statement)) {
                var repair = migrations.stream()
                        .filter(migration -> migration.name().equals("0095_rubros_y_configuracion_por_puesto.sql"))
                        .findFirst().orElseThrow();
                log.warn("Reparando deriva en categorías o permisos por puesto mediante {}", repair.name());
                statement.execute(repair.sql());
                if (!catalogoCompleto(statement)) {
                    throw new IllegalStateException("El esquema de categorías o de permisos por puesto sigue incompleto");
                }
            }
        }
    }

    private boolean catalogoCompleto(Statement statement) throws SQLException {
        try (var result = statement.executeQuery("""
                SELECT count(*) = 3 AND to_regclass('dimension_tech.puesto_permisos') IS NOT NULL
                       AND EXISTS (SELECT 1 FROM dimension_tech.permisos WHERE codigo = 'configuracion.administrar')
                  FROM information_schema.columns
                 WHERE table_schema = 'dimension_tech' AND table_name = 'categorias_productos'
                   AND column_name IN ('tipo_item', 'orden_visual', 'activa')
                """)) {
            result.next();
            return result.getBoolean(1);
        }
    }

    private void initializeHistory(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.execute("""
                    CREATE SCHEMA IF NOT EXISTS dimension_deploy;
                    CREATE TABLE dimension_deploy.schema_migrations (
                        filename text PRIMARY KEY,
                        checksum text NOT NULL,
                        applied_at timestamptz NOT NULL DEFAULT now()
                    );
                    """);
        }
    }

    private void applyMigration(Connection connection, Statement statement, Migration migration) throws SQLException {
        log.info("Aplicando {}", migration.name());
        try {
            // PostgreSQL JDBC interpreta los bloques dollar-quoted y sus puntos y coma internos.
            statement.execute(migration.sql());
            try (var register = connection.prepareStatement("""
                    INSERT INTO dimension_deploy.schema_migrations (filename, checksum) VALUES (?, ?)
                    """)) {
                register.setString(1, migration.name());
                register.setString(2, migration.checksum());
                register.executeUpdate();
            }
            statement.execute("RESET ALL");
        } catch (SQLException failure) {
            throw new SQLException("Falló la migración " + migration.name(), failure.getSQLState(), failure);
        }
    }

    private List<Migration> load() throws IOException {
        var resources = new PathMatchingResourcePatternResolver().getResources("classpath*:db/migrations/*.sql");
        var ordered = new ArrayList<>(List.of(resources));
        ordered.sort(Comparator.comparing(resource -> resource.getFilename()));
        if (ordered.isEmpty()) throw new IllegalStateException("El JAR no contiene migraciones");
        var migrations = new ArrayList<Migration>();
        for (var resource : ordered) {
            String name = resource.getFilename();
            var filename = FILENAME.matcher(name);
            if (!filename.matches() || Integer.parseInt(filename.group(1)) != migrations.size() + 1) {
                throw new IllegalStateException("Secuencia o nombre inválido de migración: " + name);
            }
            byte[] bytes;
            try (var stream = resource.getInputStream()) {
                bytes = stream.readAllBytes();
            }
            String sql = new String(bytes, StandardCharsets.UTF_8);
            var wrapped = WRAPPED.matcher(sql);
            if (wrapped.matches()) sql = wrapped.group(1) + wrapped.group(2);
            migrations.add(new Migration(name, checksum(bytes), sql));
        }
        return migrations;
    }

    private String checksum(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private record Migration(String name, String checksum, String sql) {}
}
