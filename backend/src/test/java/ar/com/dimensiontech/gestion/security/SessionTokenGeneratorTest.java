package ar.com.dimensiontech.gestion.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SessionTokenGeneratorTest {
    private final SessionTokenGenerator generator = new SessionTokenGenerator();

    @Test
    void generatesUniqueOpaqueTokensAndFixedLengthDigests() {
        String first = generator.generate();
        String second = generator.generate();

        assertNotEquals(first, second);
        assertEquals(43, first.length());
        assertEquals(32, generator.digest(first).length);
        assertFalse(java.util.Arrays.equals(generator.digest(first), generator.digest(second)));
    }

    @Test
    void rejectsBlankTokens() {
        assertThrows(IllegalArgumentException.class, () -> generator.digest(" "));
    }
}
