package ar.com.dimensiontech.gestion

import ar.com.dimensiontech.gestion.data.remote.AppVersion
import ar.com.dimensiontech.gestion.domain.AppUpdatePolicy
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class AppUpdatePolicyTest {
    private val version = AppVersion(8, "2.0", "Mejoras", true, 3,
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")

    @Test
    fun onlyOffersNewerVersionAndKeepsMandatoryFlag() {
        assertNull(AppUpdatePolicy.newerVersion(8, version))
        assertNull(AppUpdatePolicy.newerVersion(7, version.copy(sizeBytes = Long.MAX_VALUE)))
        assertTrue(AppUpdatePolicy.newerVersion(7, version)!!.mandatory)
    }

    @Test
    fun verifiesSizeAndDigestBeforeInstallation() {
        val output = ByteArrayOutputStream()
        AppUpdatePolicy.copyVerified("abc".byteInputStream(), output, version)
        assertArrayEquals("abc".toByteArray(), output.toByteArray())
        for (invalid in listOf("ab", "abcd", "xbc")) {
            assertThrows(IllegalStateException::class.java) {
                AppUpdatePolicy.copyVerified(invalid.byteInputStream(), ByteArrayOutputStream(), version)
            }
        }
    }
}
