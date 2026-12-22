package sk.tiktoklive.reader2026.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import sk.tiktoklive.reader2026.model.ThemeMode

/**
 * Taktický HUD dizajn: takmer čierne pozadie, fosforovo zelená a jantárová,
 * monospace popisy, hranaté panely s rohmi. Stav je vždy aj slovom,
 * nielen farbou, a všetky prvky majú slovenské TalkBack popisy.
 */
object Tactical {
    val Bg = Color(0xFF050807)
    val Panel = Color(0xFF0B120E)
    val PanelBorder = Color(0xFF1F5C3A)
    val Phosphor = Color(0xFF39FF88)
    val Amber = Color(0xFFFFB000)
    val Cyan = Color(0xFF35E0FF)
    val Danger = Color(0xFFFF4040)
    val TextMain = Color(0xFFE8FFF0)
    val TextDim = Color(0xFF9FD8B4)
}

object Sunset {
    val Orange = Color(0xFFFF7A18)
    val Pink = Color(0xFFFF3D6E)
    val Purple = Color(0xFF7B2FF7)
    val Night = Color(0xFF14101F)
    val NightCard = Color(0xFF221A38)
    val StopRed = Color(0xFFD50000)
    val Gradient = Brush.horizontalGradient(listOf(Orange, Pink, Purple))
}

private val DarkColors = darkColorScheme(
    primary = Tactical.Phosphor, onPrimary = Color.Black,
    secondary = Tactical.Amber, onSecondary = Color.Black,
    tertiary = Tactical.Cyan, onTertiary = Color.Black,
    background = Tactical.Bg, onBackground = Tactical.TextMain,
    surface = Tactical.Panel, onSurface = Tactical.TextMain,
    surfaceVariant = Color(0xFF122018), onSurfaceVariant = Tactical.TextDim,
    primaryContainer = Color(0xFF0E3A22), onPrimaryContainer = Tactical.TextMain,
    error = Tactical.Danger, onError = Color.Black
)

private val LightColors = lightColorScheme(
    primary = Color(0xFFB34A00), onPrimary = Color.White,
    secondary = Color(0xFFC2184A), onSecondary = Color.White,
    tertiary = Color(0xFF5E17C4), onTertiary = Color.White,
    background = Color(0xFFFFF6F0), onBackground = Color(0xFF1D1030),
    surface = Color.White, onSurface = Color(0xFF1D1030),
    surfaceVariant = Color(0xFFFFE3D6), onSurfaceVariant = Color(0xFF3A2456)
)

@Composable
fun SunsetTheme(mode: ThemeMode = ThemeMode.DARK, fontScale: Float = 1.0f,
                content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO -> isSystemInDarkTheme()
        ThemeMode.AMOLED -> true
    }
    val base = Typography()
    fun scaled(t: TextStyle) = t.copy(fontSize = t.fontSize * fontScale)
    val type = Typography(
        displayLarge = scaled(base.displayLarge), headlineLarge = scaled(base.headlineLarge),
        headlineMedium = scaled(base.headlineMedium), titleLarge = scaled(base.titleLarge),
        titleMedium = scaled(base.titleMedium), bodyLarge = scaled(base.bodyLarge),
        bodyMedium = scaled(base.bodyMedium), labelLarge = scaled(base.labelLarge)
    )
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors,
        typography = type, content = content)
}
