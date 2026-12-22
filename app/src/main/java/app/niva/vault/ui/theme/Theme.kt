package app.niva.vault.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.niva.vault.storage.ThemeMode

object Niva {
    val colors: NivaColors @Composable @ReadOnlyComposable get() = LocalNivaColors.current
    val type: NivaType @Composable @ReadOnlyComposable get() = LocalNivaType.current
}

/** Spacing scale (4dp base). */
object Space {
    val xxs = 4.dp
    val xs = 8.dp
    val s = 12.dp
    val m = 16.dp
    val l = 20.dp
    val xl = 24.dp
    val xxl = 32.dp
    val huge = 48.dp
    /** Horizontal page margin. */
    val page = 20.dp
}

object Shapes {
    val small = RoundedCornerShape(10.dp)
    val medium = RoundedCornerShape(16.dp)
    val large = RoundedCornerShape(24.dp)
    val pill = RoundedCornerShape(percent = 50)
}

/** Motion language: quick, decelerating, never bouncy except for direct touch feedback. */
object Motion {
    val emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val accelerate = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    const val SHORT = 160
    const val MEDIUM = 280
    const val LONG = 440
    fun <T> enter(duration: Int = MEDIUM) = tween<T>(duration, easing = decelerate)
    fun <T> exit(duration: Int = SHORT) = tween<T>(duration, easing = accelerate)
    fun <T> standard(duration: Int = MEDIUM) = tween<T>(duration, easing = emphasized)
    val press = spring<Float>(dampingRatio = 0.55f, stiffness = 700f)
    val settle = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
    val offsetSettle = spring<IntOffset>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
}

@Composable
fun NivaTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val c = if (dark) DarkNiva else LightNiva
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.brass, onPrimary = c.onBrass, secondary = c.brass, background = c.background, onBackground = c.text,
            surface = c.surface, onSurface = c.text, surfaceVariant = c.raised, onSurfaceVariant = c.textSecondary,
            surfaceContainer = c.raised, surfaceContainerHigh = c.overlay, surfaceContainerHighest = c.overlay,
            surfaceContainerLow = c.surface, outline = c.line, outlineVariant = c.line, error = c.danger, scrim = c.scrim,
        )
    } else {
        lightColorScheme(
            primary = c.brass, onPrimary = c.onBrass, secondary = c.brass, background = c.background, onBackground = c.text,
            surface = c.surface, onSurface = c.text, surfaceVariant = c.raised, onSurfaceVariant = c.textSecondary,
            surfaceContainer = c.raised, surfaceContainerHigh = c.overlay, surfaceContainerHighest = c.overlay,
            surfaceContainerLow = c.surface, outline = c.line, outlineVariant = c.line, error = c.danger, scrim = c.scrim,
        )
    }
    CompositionLocalProvider(LocalNivaColors provides c, LocalNivaType provides NivaTypography) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
