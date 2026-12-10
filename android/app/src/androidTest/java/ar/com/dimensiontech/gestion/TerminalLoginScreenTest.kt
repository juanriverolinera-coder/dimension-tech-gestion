package ar.com.dimensiontech.gestion

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class TerminalLoginScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun recognizedTerminalHidesCodeUntilRequested() {
        showLogin(recognized = true)
        compose.onNodeWithText("Código de vinculación del equipo").assertDoesNotExist()
        compose.onNodeWithText("Vincular otro dispositivo").performClick()
        compose.onNodeWithText("Código de vinculación del equipo").assertIsDisplayed()
    }

    @Test
    fun unrecognizedTerminalDisplaysCodeField() {
        showLogin(recognized = false)
        compose.onNodeWithText("Código de vinculación del equipo").assertIsDisplayed()
    }

    private fun showLogin(recognized: Boolean) {
        compose.setContent {
            MaterialTheme {
                LoginScreen(recognized = recognized, onLogin = { _, _, _ -> })
            }
        }
    }
}
