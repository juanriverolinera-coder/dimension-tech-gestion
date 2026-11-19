package ar.com.dimensiontech.gestion.auth;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AuthServicePolicyTest {
    @Test
    void sessionPolicyDefaultsToOneHourIdleAndTwelveHoursMaximum() {
        assertEquals(Duration.ofMinutes(60), AuthService.idleTimeout(60));
        assertEquals(Duration.ofHours(12), AuthService.sessionMaximumDuration(12));
    }

    @Test
    void sessionSettingsCanBeMadeStricterButNeverWeakerThanTheAgreedMaximum() {
        assertEquals(Duration.ofMinutes(15), AuthService.idleTimeout(15));
        assertEquals(Duration.ofHours(4), AuthService.sessionMaximumDuration(4));
        assertEquals(Duration.ofMinutes(60), AuthService.idleTimeout(180));
        assertEquals(Duration.ofHours(12), AuthService.sessionMaximumDuration(24));
        assertEquals(Duration.ofMinutes(1), AuthService.idleTimeout(0));
        assertEquals(Duration.ofHours(1), AuthService.sessionMaximumDuration(0));
    }
}
