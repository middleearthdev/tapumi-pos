package id.tapumi.pos.designsystem

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** POS palette (docs/ANDROID.md → Warna); register screens favour contrast over decoration. */
object PosColors {
    val primary = Color(0xFF1769E0)

    /** Large panels that carry highlight or soft text, which primary is too light for. */
    val primaryDeep = Color(0xFF0F4DA8)
    val primaryTint = Color(0xFFECF3FE)
    val highlight = Color(0xFFFFC83D)

    /** Text and icons on highlight. */
    val onHighlight = Color(0xFF0B2A5B)
    val surface = Color(0xFFF4F8FE)
    val ink = Color(0xFF0F172A)
    val muted = Color(0xFF52607A)
    val line = Color(0xFFDDE6F3)
    val divider = Color(0xFFE9F0F9)
    val unavailable = Color(0xFFC4291C)
    val success = Color(0xFF1E7B3C)
    val okBg = Color(0xFFE3F7EC)
    val okFg = Color(0xFF14603A)
    val warnBg = Color(0xFFFFF4D6)
    val warnFg = Color(0xFF7A5300)
    val dangerBg = Color(0xFFFDE3E0)
    val dangerFg = Color(0xFFA1231A)
}

/** One accent per category, picked by its position so owners need not choose colours. */
data class CategoryTint(val band: Color, val bg: Color, val fg: Color)

private val tints = listOf(
    CategoryTint(Color(0xFF1769E0), Color(0xFFE3EEFD), Color(0xFF0F4DA8)),
    CategoryTint(Color(0xFF2BB3A3), Color(0xFFDDF4F1), Color(0xFF16675E)),
    CategoryTint(Color(0xFFF08A3C), Color(0xFFFDE9D9), Color(0xFF9A4A0F)),
    CategoryTint(Color(0xFFD9467A), Color(0xFFFBE3EC), Color(0xFF9C1F4D)),
    CategoryTint(Color(0xFF7A5AE0), Color(0xFFECE7FC), Color(0xFF4A30C2)),
    CategoryTint(Color(0xFF7FA32B), Color(0xFFEAF3D6), Color(0xFF4A6313)),
    CategoryTint(Color(0xFFE0A100), Color(0xFFFFF1C7), Color(0xFF7A5300)),
    CategoryTint(Color(0xFF8C5A3C), Color(0xFFF3E6DC), Color(0xFF6B3E22)),
    CategoryTint(Color(0xFF14A0C8), Color(0xFFD8F1F8), Color(0xFF0B6178))
)

val UnavailableTint = CategoryTint(Color(0xFFCFD7E3), Color(0xFFE9EEF5), Color(0xFF5F6B81))

fun categoryTint(index: Int): CategoryTint = if (index < 0) tints[0] else tints[index % tints.size]

private val scheme = lightColorScheme(
    primary = PosColors.primary,
    onPrimary = Color.White,
    primaryContainer = PosColors.primaryTint,
    onPrimaryContainer = PosColors.primary,
    secondary = PosColors.highlight,
    onSecondary = PosColors.onHighlight,
    secondaryContainer = PosColors.primaryTint,
    onSecondaryContainer = PosColors.primary,
    background = PosColors.surface,
    onBackground = PosColors.ink,
    surface = Color.White,
    onSurface = PosColors.ink,
    onSurfaceVariant = PosColors.muted,
    surfaceVariant = PosColors.surface,
    surfaceTint = Color.White,
    surfaceBright = Color.White,
    surfaceDim = PosColors.surface,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = PosColors.surface,
    outline = Color(0xFFC1CDDF),
    outlineVariant = PosColors.divider,
    scrim = Color(0xFF071A36),
    error = PosColors.unavailable
)

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp)
)

@Composable
fun PosTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, shapes = shapes, content = content)
}
