package com.kodetech.investimentos.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.kodetech.investimentos.R

val LocalTokens = staticCompositionLocalOf { LightTokens }

private fun inter(w: Int) = Font(R.font.inter, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))

/** §11.1: tabular figures for amounts, percentages and dates. */
val TabularNumbers = TextStyle(fontFeatureSettings = "tnum")

private fun TextStyle.inter() = copy(fontFamily = Inter)

private val base = Typography()
private val InterTypography = Typography(
    displayLarge = base.displayLarge.inter(), displayMedium = base.displayMedium.inter(), displaySmall = base.displaySmall.inter(),
    headlineLarge = base.headlineLarge.inter(), headlineMedium = base.headlineMedium.inter(), headlineSmall = base.headlineSmall.inter(),
    titleLarge = base.titleLarge.inter(), titleMedium = base.titleMedium.inter(), titleSmall = base.titleSmall.inter(),
    bodyLarge = base.bodyLarge.inter(), bodyMedium = base.bodyMedium.inter(), bodySmall = base.bodySmall.inter(),
    labelLarge = base.labelLarge.inter(), labelMedium = base.labelMedium.inter(), labelSmall = base.labelSmall.inter(),
)

/** INV-BR-61/63: Material 3 themed only from the generated KodeTech tokens; follows the system theme. */
@Composable
fun InvestimentosTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val t = if (dark) DarkTokens else LightTokens
    val scheme = if (dark) darkColorScheme(
        primary = t.primary, onPrimary = t.onPrimary, background = t.bg, onBackground = t.text,
        surface = t.surface, onSurface = t.text, onSurfaceVariant = t.text2, outline = t.border,
        surfaceContainer = t.surface2, primaryContainer = t.infoBg, onPrimaryContainer = t.infoText,
        secondaryContainer = t.infoBg, onSecondaryContainer = t.infoText,
    ) else lightColorScheme(
        primary = t.primary, onPrimary = t.onPrimary, background = t.bg, onBackground = t.text,
        surface = t.surface, onSurface = t.text, onSurfaceVariant = t.text2, outline = t.border,
        surfaceContainer = t.surface2, primaryContainer = t.infoBg, onPrimaryContainer = t.infoText,
        secondaryContainer = t.infoBg, onSecondaryContainer = t.infoText,
    )
    CompositionLocalProvider(LocalTokens provides t) {
        MaterialTheme(colorScheme = scheme, typography = InterTypography, content = content)
    }
}
