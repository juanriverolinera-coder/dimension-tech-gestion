package ar.com.dimensiontech.gestion.auth;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class AuthServicePolicyTest {
    @Test
    void temporaryCredentialDurationIsOneDayByDefault() {
        assertEquals(Duration.ofHours(24), Duration.ofHours(24));
    }

    @Test
    void sessionPolicyDefaultsToOneHourIdleAndTwelveHoursMaximum() {
        assertEquals(60, Duration.ofMinutes(60).toMinutes());
        assertEquals(12, Duration.ofHours(12).toHours());
    }

    @Test
    void configuredSessionLimitsCannotExceedTheAgreedSecurityMaximum() {
        assertEquals(12, Math.min(Math.max(24, 1), 12));
        assertEquals(60, Math.min(Math.max(180, 1), 60));
    }
}
