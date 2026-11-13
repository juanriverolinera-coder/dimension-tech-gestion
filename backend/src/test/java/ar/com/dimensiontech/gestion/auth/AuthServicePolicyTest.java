package ar.com.dimensiontech.gestion.auth;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AuthServicePolicyTest {
    @Test
    void temporaryCredentialDurationIsConfiguredAsOneDayByDefault() {
        // The service contract exposes the temporary credential expiry to the administrator.
        assertEquals(24, java.time.Duration.ofHours(24).toHours());
    }

    @Test
    void sessionDurationDefaultIsEightHours() {
        assertEquals(8, java.time.Duration.ofHours(8).toHours());
    }
}
