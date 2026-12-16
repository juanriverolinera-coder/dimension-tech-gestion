package ar.com.dimensiontech.gestion.data.remote

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test

class ServerAddressTest {
    private val configured = "https://taller.example:8443/"

    @Test fun retainsConfiguredServerAndAllowsLocalHttps() {
        assertEquals(configured, serverAddress(configured, configured))
        assertEquals("https://dimensiontech.lan/", serverAddress("https://dimensiontech.lan", configured))
        assertEquals("https://192.168.0.31/", serverAddress(" https://192.168.0.31 ", configured))
        assertEquals("https://192.168.0.42:8443/", serverAddress("https://192.168.0.42:8443", configured))
    }

    @Test fun rejectsInsecureOrAmbiguousOverrides() {
        listOf("http://192.168.0.31", "https://192.168.0.256", "https://192.168.0.1.example",
            "https://dimensiontech.lan@other.example", "https://user@dimensiontech.lan",
            "https://dimensiontech.lan/path", "https://dimensiontech.lan?token=value",
            "https://other.example").forEach { assertNull(it, serverAddress(it, configured)) }
    }

    @Test fun bothBuildsTrustUserCaOnlyForTheTwoLocalHosts() {
        for (variant in listOf("main", "debug")) {
            val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(File("src/$variant/res/xml/network_security_config.xml"))
            val domains = xml.getElementsByTagName("domain")
            val anchors = xml.getElementsByTagName("certificates")
            assertEquals(setOf("dimensiontech.lan", "192.168.0.31"),
                (0 until domains.length).map { domains.item(it).textContent }.toSet())
            assertEquals(setOf("system", "user"),
                (0 until anchors.length).map { anchors.item(it).attributes.getNamedItem("src").nodeValue }.toSet())
            for (index in 0 until domains.length) {
                val domain = domains.item(index)
                assertEquals("false", domain.attributes.getNamedItem("includeSubdomains").nodeValue)
                assertEquals("false", domain.parentNode.attributes.getNamedItem("cleartextTrafficPermitted").nodeValue)
                for (i in 0 until anchors.length) assertSame(domain.parentNode, anchors.item(i).parentNode.parentNode)
            }
        }
    }
}
