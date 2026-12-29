package dev.alpharemote.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Amber = Color(0xFFD7A15A)
private val Ink = Color(0xFF10110F)
private val Panel = Color(0xFF181714)
private val Cream = Color(0xFFF3EFE6)

private val Colors = darkColorScheme(
    primary = Amber,
    onPrimary = Color(0xFF1A140C),
    secondary = Color(0xFFB7E0C4),
    background = Ink,
    onBackground = Cream,
    surface = Panel,
    onSurface = Cream,
    surfaceVariant = Color(0xFF24221E),
    onSurfaceVariant = Color(0xFFC9C2B4),
    outline = Color(0xFF3A3832),
    error = Color(0xFFF0A090),
)

@Composable
fun AlphaRemoteTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, content = content)
}
