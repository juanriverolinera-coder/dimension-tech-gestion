package ar.com.dimensiontech.gestion

import android.content.Context
import android.os.ParcelFileDescriptor
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import ar.com.dimensiontech.gestion.data.remote.NetworkModule
import ar.com.dimensiontech.gestion.data.session.TokenStore
import ar.com.dimensiontech.gestion.ui.WorkshopScreen
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class WorkshopOfflineFlowTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun branchSwitchOfflineUsesPostgresSnapshotsThenRefreshesRealBackendWithoutReplayingWrites() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tokenStore = TokenStore(context)
        val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()
        val fixture = postJson(http, "__test/offline-workshop/fixture", ByteArray(0))
            .let { Gson().fromJson(it, FixtureResponse::class.java) }
        tokenStore.save(fixture.accessToken, fixture.accountScope)
        val api = NetworkModule.operationsApi(tokenStore)
        val auth = NetworkModule.authApi(tokenStore)
        val branches = runBlocking { api.orderCatalog().branches }
        val branchAName = branches.single { it.id == fixture.branchA }.name
        val branchBName = branches.single { it.id == fixture.branchB }.name

        try {
            composeRule.setContent {
                MaterialTheme { WorkshopScreen(api, auth, listOf("intervenciones.ver")) {} }
            }

            // Warm both branch-specific snapshots from the real Spring Boot API/PostgreSQL.
            composeRule.waitUntil(20_000) {
                composeRule.onAllNodesWithText(branchAName).fetchSemanticsNodes().isNotEmpty()
            }
            selectCurrentDropdownOption("Seleccionar", fixture.orderANumber)
            composeRule.waitUntil(20_000) {
                composeRule.onAllNodesWithText(fixture.interventionADescription).fetchSemanticsNodes().isNotEmpty()
            }
            selectCurrentDropdownOption(branchAName, branchBName)
            composeRule.waitUntil(20_000) {
                composeRule.onAllNodesWithText(branchBName).fetchSemanticsNodes().isNotEmpty()
            }
            selectCurrentDropdownOption("Seleccionar", fixture.orderBNumber)
            composeRule.waitUntil(20_000) {
                composeRule.onAllNodesWithText(fixture.interventionBDescription).fetchSemanticsNodes().isNotEmpty()
            }
            selectCurrentDropdownOption(branchBName, branchAName)
            composeRule.waitUntil(20_000) {
                composeRule.onAllNodesWithText(fixture.orderANumber).fetchSemanticsNodes().isNotEmpty()
            }

            // Disable the emulator's network stack: no fake OperationsApi and no mocked responses.
            shell("cmd connectivity airplane-mode enable")
            composeRule.waitUntil(20_000) {
                runCatching { runBlocking { api.workshopOrders(fixture.branchA) } }.isFailure
            }
            selectCurrentDropdownOption(branchAName, branchBName)
            composeRule.waitUntil(20_000) {
                composeRule.onAllNodesWithText("Modo sin conexión", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            selectCurrentDropdownOption("Seleccionar", fixture.orderBNumber)
            composeRule.onNodeWithText(fixture.interventionBDescription).performScrollTo().assertIsDisplayed()
            assertTrue(
                "La intervención de sucursal A no debe filtrarse en sucursal B",
                composeRule.onAllNodesWithText(fixture.interventionADescription).fetchSemanticsNodes().isEmpty()
            )
            assertTrue(
                "No deben mostrarse controles de escritura mientras se usan snapshots offline",
                composeRule.onAllNodesWithText("Crear intervención").fetchSemanticsNodes().isEmpty()
            )

            // Restore connectivity, mutate the real PostgreSQL fixture, then request explicit refresh.
            shell("cmd connectivity airplane-mode disable")
            composeRule.waitUntil(30_000) {
                runCatching { runBlocking { api.workshopOrders(fixture.branchB) } }.isSuccess
            }
            postJson(http, "__test/offline-workshop/fixture/${fixture.fixtureId}/refresh", ByteArray(0))
            composeRule.onNodeWithText("Reintentar conexión y actualizar")
                .performScrollTo().performClick()
            composeRule.waitUntil(30_000) {
                composeRule.onAllNodesWithText("Conexión restablecida. Datos actualizados desde el servidor.")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText(fixture.updatedOrderBNumber, substring = true).assertIsDisplayed()
            composeRule.onNodeWithText(fixture.updatedInterventionBDescription).performScrollTo().assertIsDisplayed()

            // The backend still has exactly the original intervention: no offline command was replayed.
            val persisted = runBlocking { api.interventionsForOrder(fixture.orderB) }
            assertEquals(1, persisted.size)
            assertEquals(fixture.updatedInterventionBDescription, persisted.single().description)
        } finally {
            runCatching { shell("cmd connectivity airplane-mode disable") }
            composeRule.setContent { }
            tokenStore.clear()
        }
    }

    private fun selectCurrentDropdownOption(current: String, option: String) {
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(current, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(current, substring = true).performClick()
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText(option, substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(option, substring = true).performClick()
    }

    private fun shell(command: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText() }
    }

    private fun postJson(client: OkHttpClient, path: String, body: ByteArray): String {
        val request = Request.Builder()
            .url(BuildConfig.API_BASE_URL + path)
            .post(RequestBody.create(MediaType.parse("application/json"), body))
            .build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code()} en $path: ${response.body()?.string()}" }
            return response.body()?.string().orEmpty()
        }
    }

    private data class FixtureResponse(
        val fixtureId: String,
        val accessToken: String,
        val accountScope: String,
        val branchA: String,
        val branchB: String,
        val orderA: String,
        val orderB: String,
        val orderANumber: String,
        val orderBNumber: String,
        val interventionADescription: String,
        val interventionBDescription: String,
        val updatedOrderBNumber: String,
        val updatedInterventionBDescription: String
    )
}
