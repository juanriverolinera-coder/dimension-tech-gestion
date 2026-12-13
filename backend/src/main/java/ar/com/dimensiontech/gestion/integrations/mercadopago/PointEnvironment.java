package ar.com.dimensiontech.gestion.integrations.mercadopago;

enum PointEnvironment {
    SANDBOX("sandbox", "prueba", "TEST-"),
    PRODUCTION("production", "produccion", "APP_USR-");

    final String apiName;
    final String databaseName;
    final String tokenPrefix;

    PointEnvironment(String apiName, String databaseName, String tokenPrefix) {
        this.apiName = apiName;
        this.databaseName = databaseName;
        this.tokenPrefix = tokenPrefix;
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
