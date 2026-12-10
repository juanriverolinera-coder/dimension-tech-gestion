package ar.com.dimensiontech.gestion

import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import ar.com.dimensiontech.gestion.branding.BrandHeader
import ar.com.dimensiontech.gestion.branding.Branding
import ar.com.dimensiontech.gestion.branding.LoadedBranding
import ar.com.dimensiontech.gestion.branding.LocalBranding
import org.junit.Rule
import org.junit.Test

class BrandHeaderTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun usesConfiguredNameAndThenRendersUploadedImage() {
        val state = mutableStateOf(LoadedBranding(Branding(commercialName = "Marca de prueba")))
        compose.setContent {
            CompositionLocalProvider(LocalBranding provides state.value) { BrandHeader() }
        }
        compose.onNodeWithText("Marca de prueba").assertIsDisplayed()
        compose.runOnIdle {
            state.value = state.value.copy(logo = Bitmap.createBitmap(60, 20, Bitmap.Config.ARGB_8888))
        }
        compose.onNodeWithContentDescription("Marca de prueba").assertIsDisplayed()
        compose.onNodeWithText("Marca de prueba").assertDoesNotExist()
    }
}
