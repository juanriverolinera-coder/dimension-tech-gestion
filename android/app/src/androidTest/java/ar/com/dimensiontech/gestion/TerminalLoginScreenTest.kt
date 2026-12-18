package ar.com.dimensiontech.gestion

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollTo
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

    @Test
    fun serverEditorRequiresContinuousThreeSecondLogoPress() {
        showLogin(recognized = false)
        val logo = compose.onNodeWithTag("login-logo")
        val editor = compose.onNodeWithText("URL del servidor")
        compose.onNodeWithText(BuildConfig.API_BASE_URL, substring = true).assertDoesNotExist()
        editor.assertDoesNotExist()
        compose.mainClock.autoAdvance = false
        logo.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(2800)
        editor.assertDoesNotExist()
        logo.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(400)
        editor.assertDoesNotExist()
        logo.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(3100)
        logo.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        editor.assertExists()
        compose.onNodeWithText("Cancelar").performScrollTo().performClick()
        editor.assertDoesNotExist()
        compose.onNodeWithText(BuildConfig.API_BASE_URL, substring = true).assertDoesNotExist()
    }

    private fun showLogin(recognized: Boolean) {
        compose.setContent {
            MaterialTheme {
                LoginScreen(recognized = recognized, onLogin = { _, _, _ -> })
            }
        }
    }
}
