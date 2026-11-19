package ar.com.dimensiontech.gestion.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class CredentialEncoderTest {
    private final CredentialEncoder encoder = new CredentialEncoder();

    @Test
    void storesArgon2HashAndMatchesOriginalCredential() {
        String raw = "ClavePersonal-SoloParaPrueba-2026";
        String encoded = encoder.encode(raw);

        assertNotEquals(raw, encoded);
        assertTrue(encoded.startsWith("$argon2id$"));
        assertTrue(encoder.matches(raw, encoded));
        assertFalse(encoder.matches("otra-clave", encoded));
    }

    @Test
    void rejectsEmptyCredential() {
        assertThrows(IllegalArgumentException.class, () -> encoder.encode(" "));
    }
}
