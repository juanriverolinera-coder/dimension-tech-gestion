package ar.com.dimensiontech.gestion.sales;

import java.util.UUID;

public final class WalkInCustomer {
    public static final UUID ID = UUID.fromString("55944170-816c-4b52-9616-935c5baf784d");

    private WalkInCustomer() {}

    public static UUID resolve(UUID requested) {
        return requested == null ? ID : requested;
    }
}
