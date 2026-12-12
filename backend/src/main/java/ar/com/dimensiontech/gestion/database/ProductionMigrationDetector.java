package ar.com.dimensiontech.gestion.database;

import java.util.Set;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.sql.init.dependency.DatabaseInitializerDetector;

public class ProductionMigrationDetector implements DatabaseInitializerDetector {
    @Override
    public Set<String> detect(ConfigurableListableBeanFactory factory) {
        return Set.of(factory.getBeanNamesForType(ProductionMigrations.class, false, false));
    }
}
