package ar.com.dimensiontech.gestion

import ar.com.dimensiontech.gestion.data.offline.OfflinePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class OfflinePolicyTest {
    @Test
    fun permitsOnlyReadOnlyOperationalSnapshots() {
        assertTrue(OfflinePolicy.canCacheRead("session-permissions"))
        assertTrue(OfflinePolicy.canCacheRead("session-work-context"))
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
    fun onlyTransportFailuresMayFallBackToCachedReads() {
        assertTrue(OfflinePolicy.mayFallbackToSnapshot(IOException("network unavailable")))
        assertFalse(OfflinePolicy.mayFallbackToSnapshot(SecurityException("forbidden")))
        assertFalse(OfflinePolicy.mayFallbackToSnapshot(IllegalStateException("server rejected request")))
    }

    @Test
    fun offlineModeNeverQueuesOrExecutesWrites() {
        assertFalse(OfflinePolicy.canExecuteWrite(offline = true))
        assertTrue(OfflinePolicy.canExecuteWrite(offline = false))
        assertFalse(OfflinePolicy.mayQueueWrite("create-intervention"))
        assertFalse(OfflinePolicy.mayQueueWrite("reserve-stock"))
        assertFalse(OfflinePolicy.mayQueueWrite("quality-result"))
    }

    @Test
    fun accountAndBranchScopesAreIsolated() {
        val accountAbranch1 = OfflinePolicy.scopeKey("account-a-hash", "branch-1")
        val accountAbranch2 = OfflinePolicy.scopeKey("account-a-hash", "branch-2")
        val accountBbranch1 = OfflinePolicy.scopeKey("account-b-hash", "branch-1")

        assertNotEquals(accountAbranch1, accountAbranch2)
        assertNotEquals(accountAbranch1, accountBbranch1)
        assertEquals(accountAbranch1, OfflinePolicy.scopeKey("account-a-hash", "branch-1"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOfflineScopeWithoutAuthenticatedAccount() {
        OfflinePolicy.scopeKey(null, "branch-1")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOfflineScopeWithoutBranch() {
        OfflinePolicy.scopeKey("account-a-hash", "")
    }

    @Test
    fun rejectsWorkshopSnapshotKeysWithoutAnOrderIdentity() {
        assertFalse(OfflinePolicy.canCacheRead("workshop-interventions:"))
        assertFalse(OfflinePolicy.canCacheRead("workshop-quality-controls:"))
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
