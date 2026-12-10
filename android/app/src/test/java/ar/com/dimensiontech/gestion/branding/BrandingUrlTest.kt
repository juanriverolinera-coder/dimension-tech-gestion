package ar.com.dimensiontech.gestion.branding

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class BrandingUrlTest {
    @Test
    fun downloadsOnlyMainLogoFromConfiguredOrigin() {
        val origin = "https://taller.example/".toHttpUrl()
        assertEquals("https://taller.example/api/config/branding/logos/dark?v=10",
            resolveDarkLogo(origin, "/api/config/branding/logos/dark?v=10").toString())
        assertNull(resolveDarkLogo(origin, "//other.example/api/config/branding/logos/dark?v=10"))
        assertNull(resolveDarkLogo(origin, "/api/config/branding/logos/light?v=10"))
    }
}
