package ar.com.dimensiontech.gestion.integrations.mercadopago;

public enum PointEnvironment {
    SANDBOX("sandbox", "prueba"),
    PRODUCTION("production", "produccion");

    final String apiName;
    final String databaseName;

    PointEnvironment(String apiName, String databaseName) {
        this.apiName = apiName;
        this.databaseName = databaseName;
    }

    static PointEnvironment from(String name) {
        for (var environment : values()) {
            if (environment.apiName.equalsIgnoreCase(name) || environment.databaseName.equalsIgnoreCase(name)) {
                return environment;
            }
        }
        return null;
    }
}
