package app.niva.vault.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * "Nocturne & Brass": warm graphite surfaces, bone-white type, one brass accent.
 * The brass is used sparingly (primary action, focus, selection) so it always means something.
 */
@Immutable
data class NivaColors(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val raised: Color,
    val overlay: Color,
    val line: Color,
    val text: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val brass: Color,
    val brassMuted: Color,
    val onBrass: Color,
    val danger: Color,
    val success: Color,
    val warning: Color,
    val scrim: Color,
    /** The viewer is always dark, in both themes. */
    val stage: Color = Color(0xFF050504),
)

val DarkNiva = NivaColors(
    isDark = true,
    background = Color(0xFF0E0D0B),
    surface = Color(0xFF161512),
    raised = Color(0xFF1F1D19),
    overlay = Color(0xFF292621),
    line = Color(0xFF35312B),
    text = Color(0xFFF1ECE2),
    textSecondary = Color(0xFFA59E92),
    textTertiary = Color(0xFF6F695F),
    brass = Color(0xFFD6A85A),
    brassMuted = Color(0x33D6A85A),
    onBrass = Color(0xFF1B1407),
    danger = Color(0xFFE6705F),
    success = Color(0xFF93B98C),
    warning = Color(0xFFE3B866),
    scrim = Color(0xB3050504),
)

val LightNiva = NivaColors(
    isDark = false,
    background = Color(0xFFF4F0E8),
    surface = Color(0xFFFAF7F1),
    raised = Color(0xFFFFFFFF),
    overlay = Color(0xFFEBE5DA),
    line = Color(0xFFDCD4C6),
    text = Color(0xFF1C1A16),
    textSecondary = Color(0xFF5E574C),
    textTertiary = Color(0xFF8E8679),
    brass = Color(0xFF946A22),
    brassMuted = Color(0x26946A22),
    onBrass = Color(0xFFFFFBF2),
    danger = Color(0xFFB4412F),
    success = Color(0xFF4C7A47),
    warning = Color(0xFF9A6B12),
    scrim = Color(0x99141310),
)

val LocalNivaColors = staticCompositionLocalOf { DarkNiva }
