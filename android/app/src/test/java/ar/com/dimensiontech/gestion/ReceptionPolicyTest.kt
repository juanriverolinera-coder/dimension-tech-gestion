package ar.com.dimensiontech.gestion

import ar.com.dimensiontech.gestion.domain.ReceptionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceptionPolicyTest {
    @Test
    fun ignoresIncompleteSearchAndKeepsIdentifiersFromCamera() {
        assertNull(ReceptionPolicy.searchTerm(" - 1 - "))
        assertEquals("98765-43210 12345", ReceptionPolicy.searchTerm(" 98765-43210 12345  "))
        assertEquals("Ana Pérez", ReceptionPolicy.searchTerm(" Ana Pérez "))
    }

    @Test
    fun requiresOrderCreationAndReadPermissions() {
        val reception = listOf("ordenes.crear", "ordenes.ver", "clientes.ver", "equipos.ver")
        assertTrue(ReceptionPolicy.canSearch(reception))
        assertFalse(ReceptionPolicy.canSearch(reception - "ordenes.crear"))
        assertFalse(ReceptionPolicy.canSearch(reception - "equipos.ver"))
    }
}
