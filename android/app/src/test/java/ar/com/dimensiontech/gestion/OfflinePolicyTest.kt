package ar.com.dimensiontech.gestion

import ar.com.dimensiontech.gestion.data.offline.OfflinePolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePolicyTest {
    @Test
    fun permitsOnlyReadOnlyOperationalSnapshots() {
        assertTrue(OfflinePolicy.canCacheRead("session-permissions"))
        assertTrue(OfflinePolicy.canCacheRead("customers"))
        assertTrue(OfflinePolicy.canCacheRead("equipment"))
        assertTrue(OfflinePolicy.canCacheRead("orders"))
        assertTrue(OfflinePolicy.canCacheRead("workshop-orders"))
        assertTrue(OfflinePolicy.canCacheRead("workshop-interventions:order-123"))
        assertTrue(OfflinePolicy.canCacheRead("workshop-quality-controls:order-123"))
        assertFalse(OfflinePolicy.canCacheRead("stock"))
        assertFalse(OfflinePolicy.canCacheRead("cash"))
        assertFalse(OfflinePolicy.canCacheRead("payments"))
        assertFalse(OfflinePolicy.canCacheRead("treasury"))
        assertFalse(OfflinePolicy.canCacheRead("inventory-reservations"))
        assertFalse(OfflinePolicy.canCacheRead("workshop-stock"))
        assertFalse(OfflinePolicy.canCacheRead("workshop-budget"))
    }

    @Test
    fun permitsOnlyReceptionDraftAndNeverFinancialOrStockCommands() {
        assertTrue(OfflinePolicy.canSaveDraft("order-intake"))
        assertFalse(OfflinePolicy.canSaveDraft("sale"))
        assertFalse(OfflinePolicy.canSaveDraft("payment"))
        assertFalse(OfflinePolicy.canSaveDraft("stock-adjustment"))
        assertFalse(OfflinePolicy.canSaveDraft("reservation"))
    }
}
