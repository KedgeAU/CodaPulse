package dev.coda.android.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import dev.coda.core.accent.DisplayedAccent


/** Tokyo Storm palette tokens shared across CodaPulse UI surfaces. */
internal val StormDeep = Color(0xFF1A1B26)
internal val StormSurface = Color(0xFF292E42)
internal val StormOutline = Color(0xFF414868)
internal val StormText1 = Color(0xFFC0CAF5)
internal val StormText2 = Color(0xFFA9B1D6)
internal val StormText3 = Color(0xFF565F89)
internal val StormBrand = Color(0xFF7AA2F7)
internal val StormBrandFallback = Color(0xFF7DCFFF)
internal val StormOnline = Color(0xFF9ECE6A)
internal val StormCaution = Color(0xFFFF9E64)
internal val StormDanger = Color(0xFFF7768E)

/**
 * The fixed, neutral part of the Material scheme in Tokyo Storm. Every accent slot (primary, secondary, tertiary, their
 * containers, surface tint) comes from an [AccentState] through [withAccent], so no surface picks up legacy gold or
 * Material's default lavender through a component default.
 */
internal fun codaColorScheme(accent: AccentState): ColorScheme = darkColorScheme(
    background = Base, onBackground = StormText1,
    surface = StormSurface, onSurface = StormText1, onSurfaceVariant = StormText2,
    surfaceVariant = StormSurface, surfaceDim = StormDeep, surfaceBright = StormSurface,
    surfaceContainerLowest = StormDeep, surfaceContainerLow = StormDeep, surfaceContainer = StormSurface,
    surfaceContainerHigh = StormSurface, surfaceContainerHighest = StormSurface,
    inverseSurface = StormText1, inverseOnSurface = StormDeep,
    outline = StormOutline, outlineVariant = StormOutline.copy(alpha = .5f), scrim = StormDeep,
    error = StormDanger, onError = StormDeep, errorContainer = srgbLerp(StormDeep, StormDanger, .25f), onErrorContainer = StormText1,
).withAccent(accent)

/** All accent slots of the scheme from one accent's roles: the text tone for content, the container for fills. */
internal fun ColorScheme.withAccent(accent: AccentState): ColorScheme {
    val onText = StormDeep
    return copy(
        primary = accent.text, onPrimary = onText, primaryContainer = accent.container, onPrimaryContainer = StormText1,
        inversePrimary = accent.accent,
        secondary = accent.text, onSecondary = onText, secondaryContainer = accent.container, onSecondaryContainer = StormText1,
        tertiary = accent.text, onTertiary = onText, tertiaryContainer = accent.container, onTertiaryContainer = StormText1,
        surfaceTint = accent.surface,
        primaryFixed = accent.text, primaryFixedDim = accent.text, onPrimaryFixed = onText, onPrimaryFixedVariant = onText,
        secondaryFixed = accent.text, secondaryFixedDim = accent.text, onSecondaryFixed = onText, onSecondaryFixedVariant = onText,
        tertiaryFixed = accent.text, tertiaryFixedDim = accent.text, onTertiaryFixed = onText, onTertiaryFixedVariant = onText,
    )
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
@Composable
fun CodaTheme(content: @Composable () -> Unit) {
    val family = androidx.compose.ui.text.font.FontFamily(
        *listOf(400, 500, 600, 650, 700, 800).map { weight ->
            androidx.compose.ui.text.font.Font(dev.coda.android.R.font.google_sans_flex,
                weight = androidx.compose.ui.text.font.FontWeight(weight),
                variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(
                    androidx.compose.ui.text.font.FontVariation.weight(weight)))
        }.toTypedArray())
    val base = androidx.compose.material3.Typography()
    // Without a session the scheme follows the resolver's brand theme (the fallback teal), not brand gold.
    MaterialTheme(colorScheme = codaColorScheme(AccentState.of(DisplayedAccent.brandSelection)), typography = androidx.compose.material3.Typography(
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family)), content = content)
}

/** Material defaults inside [content] follow [accent], one of the resolver's accents (page or playback). */
@Composable
fun AccentTheme(accent: AccentState, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.withAccent(accent), typography = MaterialTheme.typography, content = content)

/** [AccentTheme] over a cross-fading accent ([rememberAccentStateOf]): only this theme's content follows the fade. */
@Composable
fun AccentTheme(accent: State<AccentState>, content: @Composable () -> Unit) = AccentTheme(accent.value, content)

/** Sign-in and re-login always wear the fixed cyan [LoginAccent], independent of artwork. */
@Composable
fun LoginTheme(content: @Composable () -> Unit) {
    val accent = LoginAccent
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.withAccent(accent), content = content)
}
