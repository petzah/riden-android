package uk.znik.ridenpsu.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The same colours as on the dongle's web page. */
@Immutable
data class Signals(
    val voltage: Color, val current: Color, val power: Color,
    val on: Color, val limiting: Color, val bad: Color, val off: Color,
)

private val LightSignals = Signals(
    Color(0xFF2563EB), Color(0xFFB45309), Color(0xFF7C3AED),
    Color(0xFF15803D), Color(0xFFB45309), Color(0xFFDC2626), Color(0xFF6B7280),
)
private val DarkSignals = Signals(
    Color(0xFF60A5FA), Color(0xFFFBBF24), Color(0xFFC084FC),
    Color(0xFF15803D), Color(0xFFB45309), Color(0xFFDC2626), Color(0xFF6B7280),
)

private val Light = lightColorScheme(
    primary = Color(0xFF2563EB), onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE6FE), onPrimaryContainer = Color(0xFF172554),
    secondaryContainer = Color(0xFFDBE6FE), onSecondaryContainer = Color(0xFF172554),
    background = Color(0xFFF4F5F7), onBackground = Color(0xFF1D2330),
    surface = Color(0xFFF4F5F7), onSurface = Color(0xFF1D2330), onSurfaceVariant = Color(0xFF5B6270),
    surfaceContainerLow = Color.White, surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFE9ECF1),
    outline = Color(0xFF8B93A1), outlineVariant = Color(0xFFE3E6EB), error = Color(0xFFDC2626),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF60A5FA), onPrimary = Color(0xFF0B1B33),
    primaryContainer = Color(0xFF1E3A5F), onPrimaryContainer = Color(0xFFDBE6FE),
    secondaryContainer = Color(0xFF1E3A5F), onSecondaryContainer = Color(0xFFDBE6FE),
    background = Color(0xFF111418), onBackground = Color(0xFFE6E9EE),
    surface = Color(0xFF111418), onSurface = Color(0xFFE6E9EE), onSurfaceVariant = Color(0xFF9AA3AF),
    surfaceContainerLow = Color(0xFF1B2027), surfaceContainer = Color(0xFF1B2027),
    surfaceContainerHigh = Color(0xFF232A33), surfaceContainerHighest = Color(0xFF2B323C),
    outline = Color(0xFF6B7480), outlineVariant = Color(0xFF2B323C), error = Color(0xFFF87171),
)

val LocalSignals = staticCompositionLocalOf { LightSignals }

@Composable
fun RidenTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSignals provides if (dark) DarkSignals else LightSignals) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, content = content)
    }
}
