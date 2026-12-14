package pl.msphotodesign.studio.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object Studio {
    val Bg = Color(0xFF121212)
    val Card = Color(0xFF1E1E1E)
    val Border = Color(0xFF2C2C2C)
    val GreenDark = Color(0xFF2E7D32)
    val Green = Color(0xFF4CAF50)
    val Orange = Color(0xFFF59E0B)
    val Red = Color(0xFFE5484D)
    val TextHi = Color(0xFFF2F2F2)
    val TextMid = Color(0xFFB5B5B5)
    val TextLo = Color(0xFF7D7D7D)
}

private val scheme = darkColorScheme(
    primary = Studio.Green,
    onPrimary = Color.Black,
    secondary = Studio.GreenDark,
    background = Studio.Bg,
    onBackground = Studio.TextHi,
    surface = Studio.Card,
    onSurface = Studio.TextHi,
    surfaceVariant = Studio.Card,
    onSurfaceVariant = Studio.TextMid,
    outline = Studio.Border,
    surfaceContainer = Studio.Card,
    surfaceContainerHigh = Color(0xFF242424)
)

@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
}
