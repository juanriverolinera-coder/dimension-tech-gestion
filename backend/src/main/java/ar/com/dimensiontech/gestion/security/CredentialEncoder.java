package ar.com.dimensiontech.gestion.security;

import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * Encodes employee credentials with Argon2id.
 * Raw passwords must never be persisted or written to logs.
 */
@Component
public class CredentialEncoder {
    private final PasswordEncoder delegate = Argon2PasswordEncoder.defaultsForSpringSecurity_v5_8();

    public String encode(String rawCredential) {
        if (rawCredential == null || rawCredential.isBlank()) {
            throw new IllegalArgumentException("La credencial no puede estar vacía");
        }
        return delegate.encode(rawCredential);
    }

    public boolean matches(String rawCredential, String encodedCredential) {
        if (rawCredential == null || encodedCredential == null || encodedCredential.isBlank()) {
            return false;
        }
        return delegate.matches(rawCredential, encodedCredential);
    }
}
