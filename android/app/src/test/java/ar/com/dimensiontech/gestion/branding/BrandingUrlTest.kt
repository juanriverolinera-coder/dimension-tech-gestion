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

    @Test fun readsPublicLogoOnSelectedOrigin() {
        val origin = "https://192.168.0.31:8443/".toHttpUrl()
        val brand = loadDetails(origin) {
            assertEquals("/api/v1/branding/public", it.encodedPath)
            """{"commercialName":"Caseros","logoUrl":"/api/v1/branding/public/logo"}"""
        }
        assertEquals("Caseros", brand.commercialName)
        assertEquals("https://192.168.0.31:8443/api/v1/branding/public/logo",
            resolveDarkLogo(origin, brand.darkLogoUrl!!).toString())
        assertNull(resolveDarkLogo(origin, "https://192.168.0.31/api/v1/branding/public/logo"))
        assertNull(resolveDarkLogo(origin, "http://192.168.0.31:8443/api/v1/branding/public/logo"))
    }

    @Test fun supportsCurrentWebApiAndOfflineDefaults() {
        val origin = "https://dimensiontech.lan/".toHttpUrl()
        val brand = loadDetails(origin) {
            if (it.encodedPath != "/api/config/branding") error("404")
            """{"commercialName":"Taller","darkLogoUrl":"/api/config/branding/logos/dark?v=2"}"""
        }
        assertEquals("Taller", brand.commercialName)
        assertNotNull(resolveDarkLogo(origin, brand.darkLogoUrl!!))
        assertEquals(Branding(), loadDetails(origin) { error("offline") })
    }
}
