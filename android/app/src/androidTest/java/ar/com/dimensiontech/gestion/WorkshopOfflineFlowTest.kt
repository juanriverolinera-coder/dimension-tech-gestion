package ar.com.dimensiontech.gestion

import androidx.test.core.app.ApplicationProvider
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import ar.com.dimensiontech.gestion.data.remote.AuthApi
import ar.com.dimensiontech.gestion.data.remote.BranchDto
import ar.com.dimensiontech.gestion.data.remote.InterventionDto
import ar.com.dimensiontech.gestion.data.remote.OperationsApi
import ar.com.dimensiontech.gestion.data.remote.OrderCatalogDto
import ar.com.dimensiontech.gestion.data.remote.WorkshopOrderDto
import ar.com.dimensiontech.gestion.data.session.TokenStore
import ar.com.dimensiontech.gestion.ui.WorkshopScreen
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED

@RunWith(AndroidJUnit4::class)
class WorkshopOfflineFlowTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun branchSwitchOfflineUsesIsolatedCacheThenReconnectsWithoutReplayingWrites() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val nonce = UUID.randomUUID().toString()
        val tokenStore = TokenStore(context)
        tokenStore.save("offline-flow-token-$nonce", "offline-flow-account-$nonce")

        val offline = AtomicBoolean(false)
        val reconnected = AtomicBoolean(false)
        val writeCalls = CopyOnWriteArrayList<String>()
        val api = proxy<OperationsApi> { method, args ->
            when (method) {
                "orderCatalog" -> OrderCatalogDto(
                    listOf(
                        BranchDto("branch-a-$nonce", "A", "Sucursal A", "America/Argentina/Buenos_Aires"),
                        BranchDto("branch-b-$nonce", "B", "Sucursal B", "America/Argentina/Buenos_Aires")
                    ), emptyList()
                )
                "workshopOrders" -> {
                    if (offline.get()) throw IOException("Sin conexión simulada")
                    val branchId = args[0] as String
                    listOf(
                        WorkshopOrderDto(
                            id = if (branchId.contains("branch-a")) "order-a-$nonce" else "order-b-$nonce",
                            number = when {
                                branchId.contains("branch-a") -> "A-CACHED"
                                reconnected.get() -> "B-UPDATED"
                                else -> "B-CACHED"
                            },
                            statusCode = "EN_TALLER",
                            priority = "NORMAL",
                            receivedAt = "2026-11-20T10:00:00",
                            promisedAt = null
                        )
                    )
                }
                "interventionsForOrder" -> {
                    if (offline.get()) throw IOException("Sin conexión simulada")
                    val orderId = args[0] as String
                    listOf(
                        InterventionDto(
                            id = "intervention-$nonce",
                            orderId = orderId,
                            type = "REPARACION",
                            description = if (orderId.contains("order-b")) {
                                if (reconnected.get()) "B-INTERVENTION-UPDATED" else "B-INTERVENTION-CACHED"
                            } else "A-INTERVENTION",
                            state = "PENDIENTE",
                            priority = "NORMAL",
                            startedAt = null,
                            completedAt = null
                        )
                    )
                }
                else -> {
                    if (method in setOf(
                            "createIntervention", "assignEmployee", "startIntervention",
                            "pauseIntervention", "completeIntervention", "createBudget",
                            "authorizeBudget", "reserveStock", "consumeReservation",
                            "releaseReservation", "createQualityControl",
                            "recordQualityResult", "finalizeQualityControl", "adjustStock"
                        )) writeCalls += method
                    emptyList<Any>()
                }
            }
        }
        val auth = proxy<AuthApi> { method, _ ->
            if (method == "permissions") listOf("intervenciones.ver") else emptyList<Any>()
        }

        try {
            composeRule.setContent {
                MaterialTheme {
                    WorkshopScreen(api, auth, listOf("intervenciones.ver")) {}
                }
            }

            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("Sucursal A").fetchSemanticsNodes().isNotEmpty()
            }
            selectCurrentDropdownOption("Seleccionar", "A-CACHED · EN_TALLER")
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("A-CACHED · EN_TALLER").fetchSemanticsNodes().isNotEmpty()
            }

            selectCurrentDropdownOption("Sucursal A", "Sucursal B")
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("Sucursal B").fetchSemanticsNodes().isNotEmpty()
            }
            selectCurrentDropdownOption("Seleccionar", "B-CACHED · EN_TALLER")
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("B-CACHED · EN_TALLER").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("B-INTERVENTION-CACHED").fetchSemanticsNodes().isNotEmpty()
            }

            // Return to branch A while online, then disconnect and switch to branch B.
            selectCurrentDropdownOption("Sucursal B", "Sucursal A")
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("Sucursal A").fetchSemanticsNodes().isNotEmpty()
            }
            offline.set(true)
            selectCurrentDropdownOption("Sucursal A", "Sucursal B")
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("Modo sin conexión · cola, intervenciones y calidad son datos guardados de solo lectura; pueden estar desactualizados.")
                    .fetchSemanticsNodes().isNotEmpty()
            }

            selectCurrentDropdownOption("Seleccionar", "B-CACHED · EN_TALLER")
            composeRule.onNodeWithText("B-INTERVENTION-CACHED").performScrollTo().assertIsDisplayed()
            assertTrue("La intervención de la sucursal A no debe filtrarse en la sucursal B",\n                composeRule.onAllNodesWithText("A-INTERVENTION").fetchSemanticsNodes().isEmpty())

            // Explicit retry is the only transition back to live data.
            offline.set(false)
            reconnected.set(true)
            composeRule.onNodeWithText("Reintentar conexión y actualizar").performScrollTo().performClick()
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithText("Conexión restablecida. Datos actualizados desde el servidor.")
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("B-UPDATED · EN_TALLER").assertIsDisplayed()
            composeRule.onNodeWithText("B-INTERVENTION-UPDATED").performScrollTo().assertIsDisplayed()
            assertTrue("No se deben ejecutar escrituras al reconectar: $writeCalls", writeCalls.isEmpty())
        } finally {
            composeRule.setContent { }
            tokenStore.clear()
        }
    }

    private fun selectCurrentDropdownOption(current: String, option: String) {
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText(current).fetchSemanticsNodes()
                .any { !it.config.contains(SemanticsProperties.Disabled) }
        }
        composeRule.onNodeWithText(current).performClick()
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodesWithText(option).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText(option).performClick()
    }

    @Suppress("UNCHECKED_CAST")
    private inline fun <reified T> proxy(
        crossinline answer: (String, Array<out Any?>) -> Any?
    ): T {
        val handler = InvocationHandler { _, method, rawArgs ->
            val args = rawArgs ?: emptyArray()
            if (method.name == "toString") return@InvocationHandler "OfflineFlowFake"
            if (method.name == "hashCode") return@InvocationHandler System.identityHashCode(this)
            if (method.name == "equals") return@InvocationHandler false
            val continuation = args.lastOrNull() as? Continuation<Any?>
            if (continuation == null) {
                answer(method.name, args)
            } else {
                try {
                    continuation.resumeWith(Result.success(answer(method.name, args.dropLast(1).toTypedArray())))
                } catch (error: Throwable) {
                    continuation.resumeWith(Result.failure(error))
                }
                COROUTINE_SUSPENDED
            }
        }
        return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java), handler) as T
    }
}
