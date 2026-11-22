package ar.com.dimensiontech.gestion

import ar.com.dimensiontech.gestion.domain.PasswordPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordPolicyTest {
    @Test
    fun acceptsPasswordMatchingBackendRules() {
        assertTrue(PasswordPolicy.isValid("DimTech2026Secure"))
    }

    @Test
    fun rejectsShortOrIncompletePasswords() {
        assertFalse(PasswordPolicy.isValid("Short123"))
        assertFalse(PasswordPolicy.isValid("alllowercase123"))
        assertFalse(PasswordPolicy.isValid("ALLUPPERCASE123"))
        assertFalse(PasswordPolicy.isValid("NoDigitsHere!!"))
    }
}
