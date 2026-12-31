package dev.coda.android.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import dev.coda.android.R
import dev.coda.core.accent.DisplayedAccent

enum class AppThemePreset(val key: String, val label: String) {
    TOKYO_STORM("tokyo_storm", "Tokyo Storm"),
    BASALT("basalt", "Basalt");

    companion object {
        fun fromKey(key: String?): AppThemePreset =
            entries.firstOrNull { it.key == key } ?: TOKYO_STORM
    }
}

val LocalAppTheme = staticCompositionLocalOf { AppThemePreset.TOKYO_STORM }

@Volatile
internal var activeAppTheme: AppThemePreset = AppThemePreset.TOKYO_STORM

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

/** Basalt Dark UI palette tokens (~/design-systems/basalt.md). */
internal val BasaltCanvas = Color(0xFF11161D)
internal val BasaltSurface = Color(0xFF171E27)
internal val BasaltRaised = Color(0xFF1F2833)
internal val BasaltBorder = Color(0xFF2D3745)
internal val BasaltText1 = Color(0xFFE6ECF2)
internal val BasaltText2 = Color(0xFFA7B4C4)
internal val BasaltText3 = Color(0xFF788699)
internal val BasaltPrimary = Color(0xFFB0936A)
internal val BasaltInfo = Color(0xFF6EA0BC)
internal val BasaltOk = Color(0xFF6D9C7E)
internal val BasaltWarn = Color(0xFFC2955B)
internal val BasaltError = Color(0xFFBE6B6B)

internal fun basaltColorScheme(): ColorScheme = darkColorScheme(
    background = BasaltCanvas, onBackground = BasaltText1,
    surface = BasaltSurface, onSurface = BasaltText1, onSurfaceVariant = BasaltText2,
    surfaceVariant = BasaltRaised, surfaceDim = BasaltCanvas, surfaceBright = BasaltRaised,
    surfaceContainerLowest = BasaltCanvas, surfaceContainerLow = BasaltSurface, surfaceContainer = BasaltSurface,
    surfaceContainerHigh = BasaltRaised, surfaceContainerHighest = BasaltRaised,
    inverseSurface = BasaltText1, inverseOnSurface = BasaltCanvas,
    outline = BasaltBorder, outlineVariant = BasaltBorder.copy(alpha = 0.6f), scrim = BasaltCanvas,
    primary = BasaltPrimary, onPrimary = BasaltCanvas,
    primaryContainer = srgbLerp(BasaltRaised, BasaltPrimary, 0.22f), onPrimaryContainer = BasaltText1,
    inversePrimary = BasaltPrimary,
    secondary = BasaltInfo, onSecondary = BasaltCanvas,
    secondaryContainer = srgbLerp(BasaltRaised, BasaltInfo, 0.22f), onSecondaryContainer = BasaltText1,
    tertiary = BasaltInfo, onTertiary = BasaltCanvas,
    tertiaryContainer = srgbLerp(BasaltRaised, BasaltInfo, 0.18f), onTertiaryContainer = BasaltText1,
    surfaceTint = Color.Transparent,
    error = BasaltError, onError = BasaltCanvas,
    errorContainer = srgbLerp(BasaltCanvas, BasaltError, 0.25f), onErrorContainer = BasaltText1,
)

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
private fun tokyoStormTypography(): Typography {
    val family = FontFamily(
        *listOf(400, 500, 600, 650, 700, 800).map { weight ->
            Font(
                R.font.google_sans_flex,
                weight = FontWeight(weight),
                variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
            )
        }.toTypedArray(),
    )
    val base = Typography()
    return Typography(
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
        labelSmall = base.labelSmall.copy(fontFamily = family),
    )
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun basaltTypography(): Typography {
    val display = FontFamily(
        *listOf(500, 600, 700).map { weight ->
            Font(
                R.font.plus_jakarta_sans,
                weight = FontWeight(weight),
                variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
            )
        }.toTypedArray(),
    )
    val body = FontFamily(
        Font(R.font.ibm_plex_sans_regular, FontWeight.Normal),
        Font(R.font.ibm_plex_sans_medium, FontWeight.Medium),
        Font(R.font.ibm_plex_sans_semibold, FontWeight.SemiBold),
        Font(R.font.ibm_plex_sans_bold, FontWeight.Bold),
    )
    val mono = FontFamily(
        Font(R.font.ibm_plex_mono_regular, FontWeight.Normal),
        Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
        Font(R.font.ibm_plex_mono_semibold, FontWeight.SemiBold),
        Font(R.font.ibm_plex_mono_bold, FontWeight.Bold),
    )
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = display),
        displayMedium = base.displayMedium.copy(fontFamily = display),
        displaySmall = base.displaySmall.copy(fontFamily = display),
        headlineLarge = base.headlineLarge.copy(fontFamily = display),
        headlineMedium = base.headlineMedium.copy(fontFamily = display),
        headlineSmall = base.headlineSmall.copy(fontFamily = display),
        titleLarge = base.titleLarge.copy(fontFamily = display),
        titleMedium = base.titleMedium.copy(fontFamily = display),
        titleSmall = base.titleSmall.copy(fontFamily = body),
        bodyLarge = base.bodyLarge.copy(fontFamily = body),
        bodyMedium = base.bodyMedium.copy(fontFamily = body),
        bodySmall = base.bodySmall.copy(fontFamily = body),
        labelLarge = base.labelLarge.copy(fontFamily = mono, fontFeatureSettings = "tnum"),
        labelMedium = base.labelMedium.copy(fontFamily = mono, fontFeatureSettings = "tnum"),
        labelSmall = base.labelSmall.copy(fontFamily = mono, fontFeatureSettings = "tnum"),
    )
}

@Composable
fun CodaTheme(
    theme: AppThemePreset = AppThemePreset.TOKYO_STORM,
    content: @Composable () -> Unit,
) {
    activeAppTheme = theme
    val colorScheme = if (theme == AppThemePreset.BASALT) {
        basaltColorScheme()
    } else {
        codaColorScheme(AccentState.of(DisplayedAccent.brandSelection))
    }
    val typography = if (theme == AppThemePreset.BASALT) {
        basaltTypography()
    } else {
        tokyoStormTypography()
    }
    CompositionLocalProvider(LocalAppTheme provides theme) {
        MaterialTheme(colorScheme = colorScheme, typography = typography, content = content)
    }
}

/** Material defaults inside [content] follow [accent], one of the resolver's accents (page or playback). */
@Composable
fun AccentTheme(accent: AccentState, content: @Composable () -> Unit) {
    if (LocalAppTheme.current == AppThemePreset.BASALT) {
        content()
    } else {
        MaterialTheme(colorScheme = MaterialTheme.colorScheme.withAccent(accent), typography = MaterialTheme.typography, content = content)
    }
}

/** [AccentTheme] over a cross-fading accent ([rememberAccentStateOf]): only this theme's content follows the fade. */
@Composable
fun AccentTheme(accent: State<AccentState>, content: @Composable () -> Unit) = AccentTheme(accent.value, content)

/** Sign-in and re-login always wear the fixed cyan [LoginAccent], independent of artwork. */
@Composable
fun LoginTheme(content: @Composable () -> Unit) {
    if (LocalAppTheme.current == AppThemePreset.BASALT) {
        content()
    } else {
        val accent = LoginAccent
        MaterialTheme(colorScheme = MaterialTheme.colorScheme.withAccent(accent), content = content)
    }
}
