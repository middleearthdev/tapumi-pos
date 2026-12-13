package id.tapumi.pos.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Tapumi brand tokens (../cafely/docs/DESIGN_SYSTEM.md); register screens favour contrast over decoration. */
object PosColors {
    val primary = Color(0xFF271B71)
    val highlight = Color(0xFFFFC83D)
    val surface = Color(0xFFF6F4FF)
    val ink = Color(0xFF0F172A)
    val unavailable = Color(0xFFC4291C)
    val success = Color(0xFF1E7B3C)
}

private val scheme = lightColorScheme(
    primary = PosColors.primary,
    onPrimary = Color.White,
    secondary = PosColors.highlight,
    onSecondary = PosColors.ink,
    background = PosColors.surface,
    onBackground = PosColors.ink,
    surface = Color.White,
    onSurface = PosColors.ink,
    error = PosColors.unavailable
)

@Composable
fun PosTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, content = content)
}
