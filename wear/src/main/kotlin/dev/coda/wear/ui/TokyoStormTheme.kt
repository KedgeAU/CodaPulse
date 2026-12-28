package dev.coda.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme

/** Tokyo Storm OLED palette matching RigPulse Wear & CodaPulse. */
object TokyoStormColors {
    val OledBase = Color(0xFF1A1B26)
    val SurfaceElevated = Color(0xFF24283B)
    val RingCyan = Color(0xFF7DCFFF)
    val RingBlue = Color(0xFF7AA2F7)
    val RingIdle = Color(0xFF414868)
    val TextPrimary = Color(0xFFC0CAF5)
    val TextSecondary = Color(0xFFA9B1D6)
    val HeartActive = Color(0xFFF7768E)
}

private val WearColorPalette = Colors(
    primary = TokyoStormColors.RingBlue,
    primaryVariant = TokyoStormColors.RingCyan,
    secondary = TokyoStormColors.RingCyan,
    secondaryVariant = TokyoStormColors.RingBlue,
    background = TokyoStormColors.OledBase,
    surface = TokyoStormColors.SurfaceElevated,
    onPrimary = TokyoStormColors.OledBase,
    onSecondary = TokyoStormColors.OledBase,
    onBackground = TokyoStormColors.TextPrimary,
    onSurface = TokyoStormColors.TextPrimary,
    onSurfaceVariant = TokyoStormColors.TextSecondary,
)

@Composable
fun CodaPulseWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = WearColorPalette,
        content = content,
    )
}
