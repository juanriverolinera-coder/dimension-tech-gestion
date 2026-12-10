package ar.com.dimensiontech.gestion

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class DemoAndroidScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsNoSyntheticOperations() {
        compose.setContent { DemoAndroidScreen(onExit = {}) }
        compose.onAllNodesWithText("0").assertCountEquals(3)
        compose.onNodeWithText("ARS 0,00").assertIsDisplayed()
        compose.onNodeWithText("Órdenes", substring = false).performClick()
        compose.onNodeWithText("No hay órdenes registradas.").assertIsDisplayed()
    }
}
