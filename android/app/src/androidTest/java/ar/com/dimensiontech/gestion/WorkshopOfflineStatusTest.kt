package ar.com.dimensiontech.gestion

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import ar.com.dimensiontech.gestion.ui.WorkshopOfflineStatus
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WorkshopOfflineStatusTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun offlineModeShowsReadOnlyNoticeAndExplicitRetry() {
        var retryCount = 0
        composeRule.setContent {
            MaterialTheme {
                WorkshopOfflineStatus(
                    offlineData = true,
                    reconnecting = false,
                    onRetry = { retryCount++ }
                )
            }
        }

        composeRule.onNodeWithText("Modo sin conexión · cola, intervenciones y calidad son datos guardados de solo lectura; pueden estar desactualizados.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Reintentar conexión y actualizar")
            .assertIsDisplayed()
            .performClick()

        assertEquals(1, retryCount)
    }

    @Test
    fun retryControlIsDisabledWhileConnectionIsBeingVerified() {
        composeRule.setContent {
            MaterialTheme {
                WorkshopOfflineStatus(
                    offlineData = true,
                    reconnecting = true,
                    onRetry = {}
                )
            }
        }

        composeRule.onNodeWithText("Verificando conexión...")
            .assertIsDisplayed()
            .assertIsNotEnabled()
    }

    @Test
    fun onlineModeDoesNotShowOfflineNoticeOrRetry() {
        composeRule.setContent {
            MaterialTheme {
                WorkshopOfflineStatus(
                    offlineData = false,
                    reconnecting = false,
                    onRetry = {}
                )
            }
        }

        composeRule.onNodeWithText("Reintentar conexión y actualizar").assertDoesNotExist()
    }
}
