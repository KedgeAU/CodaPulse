package dev.coda.android.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.coda.core.accent.*
import org.junit.Assert.*
import org.junit.Test

class EspressoRolesTest {
    /** Tokyo Storm sign-in roles (brand #7aa2f7 + cyan fallback #7dcfff over Storm base). */
    @Test fun loginUsesTheNoArtworkCyanRoles() {
        val accent = LoginAccent
        assertEquals(StormBrand, accent.accent)
        assertEquals(StormBrandFallback, accent.text)
        assertEquals(StormBrand, accent.fill)
        assertEquals(srgbLerp(Base, StormBrand, 0.16f), accent.page)
        assertEquals(srgbLerp(StormDeep, StormBrand, 0.12f), accent.surface)
        assertTrue((accent.text.luminance() + .05f) / (accent.page.luminance() + .05f) >= 6.3f)
        assertEquals(StormDeep, accent.onFill)
        assertTrue((accent.fill.luminance() + .05f) / (accent.onFill.luminance() + .05f) >= 4.9f)
    }

    @Test fun noArtworkFallbackUsesTokyoStormBlueWithDarkOnFill() {
        val page = AccentState.of(AccentDisplayModel.fallbackSelection)
        val player = AccentState.of(AccentDisplayModel.fallbackSelection, playerBackdrop = true)
        listOf(page, player).forEach { accent ->
            assertEquals(StormBrand, accent.accent)
            assertEquals(StormBrandFallback, accent.text)
            assertEquals(StormBrand, accent.fill)
            assertEquals(StormDeep, accent.onFill)
            assertTrue((accent.fill.luminance() + .05f) / (accent.onFill.luminance() + .05f) >= 6.5f)
        }
        assertEquals(srgbLerp(Base, StormBrand, 0.12f), page.page)
        assertEquals(srgbLerp(Base, StormBrand, 0.16f), player.page)
    }

    @Test fun graphiteGetsNeutralSilverFillRatherThanGreyOnGrey() {
        val accent = AccentState.of(AccentSelection(ArtworkColor(.38, .38, .38), AccentSelectionKind.neutral))
        assertTrue(accent.fill.luminance() > .6f)
        assertEquals(accent.fill.red, accent.fill.green, .001f)
        assertEquals(accent.fill.green, accent.fill.blue, .001f)
        assertEquals(StormDeep, accent.onFill)
    }
}
