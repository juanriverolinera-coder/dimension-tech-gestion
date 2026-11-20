package ar.com.dimensiontech.gestion

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import ar.com.dimensiontech.gestion.data.offline.OfflinePolicy
import ar.com.dimensiontech.gestion.data.offline.OfflineStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class OfflineStoreIsolationTest {
    @Test
    fun workshopSnapshotsDoNotCrossAccountsOrBranches() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = OfflineStore.get(context)
        val nonce = UUID.randomUUID().toString()
        val accountAbranch1 = OfflinePolicy.scopeKey("account-a-$nonce", "branch-1")
        val accountAbranch2 = OfflinePolicy.scopeKey("account-a-$nonce", "branch-2")
        val accountBbranch1 = OfflinePolicy.scopeKey("account-b-$nonce", "branch-1")
        val resource = "workshop-orders"
        val branchOnePayload = """{"marker":"branch-one-$nonce"}"""

        store.putSnapshot(accountAbranch1, resource, branchOnePayload)

        assertEquals(branchOnePayload, store.getSnapshot(accountAbranch1, resource))
        assertNull(store.getSnapshot(accountAbranch2, resource))
        assertNull(store.getSnapshot(accountBbranch1, resource))
    }

    @Test
    fun reconnectingDoesNotQueueOrReplayOfflineWrites() {
        assertFalse(OfflinePolicy.mayQueueWrite("create-intervention"))
        assertFalse(OfflinePolicy.mayQueueWrite("assign-technician"))
        assertFalse(OfflinePolicy.mayQueueWrite("record-work-period"))
        assertFalse(OfflinePolicy.mayQueueWrite("reserve-part"))
        assertFalse(OfflinePolicy.mayQueueWrite("quality-result"))
        assertFalse(OfflinePolicy.canExecuteWrite(offline = true))
        assertTrue(OfflinePolicy.canExecuteWrite(offline = false))
    }
}
