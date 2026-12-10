package ar.com.dimensiontech.gestion.branding

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.ExperimentalTextApi
import ar.com.dimensiontech.gestion.R

internal val BrandSurface = Color(0xFF0B111E)
private val colors = darkColorScheme(
    primary = Color(0xFF0A84FF), secondary = Color(0xFF00C8FF),
    background = Color.Black, surface = BrandSurface, surfaceVariant = BrandSurface,
    onPrimary = Color.Black, onSecondary = Color.Black, onBackground = Color.White,
    onSurface = Color.White, onSurfaceVariant = Color(0xFFBDC9DA),
)

@OptIn(ExperimentalTextApi::class)
private fun fontFamily(resource: Int): FontFamily {
    val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
    return FontFamily(weights.map { weight ->
        Font(resource, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    })
}
private val headings = fontFamily(R.font.exo2)
private val text = fontFamily(R.font.montserrat)

@Composable
internal fun DimensionTheme(content: @Composable () -> Unit) {
    val defaults = Typography()
    fun TextStyle.heading() = copy(fontFamily = headings)
    fun TextStyle.body() = copy(fontFamily = text)
    MaterialTheme(colorScheme = colors, typography = Typography(
        displayLarge = defaults.displayLarge.heading(), displayMedium = defaults.displayMedium.heading(),
        displaySmall = defaults.displaySmall.heading(), headlineLarge = defaults.headlineLarge.heading(),
        headlineMedium = defaults.headlineMedium.heading(), headlineSmall = defaults.headlineSmall.heading(),
        titleLarge = defaults.titleLarge.heading(), titleMedium = defaults.titleMedium.heading(),
        titleSmall = defaults.titleSmall.heading(), bodyLarge = defaults.bodyLarge.body(),
        bodyMedium = defaults.bodyMedium.body(), bodySmall = defaults.bodySmall.body(),
        labelLarge = defaults.labelLarge.body(), labelMedium = defaults.labelMedium.body(),
        labelSmall = defaults.labelSmall.body(),
    ), content = content)
}
