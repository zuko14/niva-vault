package app.niva.vault.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.niva.vault.ui.theme.Niva
import kotlin.math.cos
import kotlin.math.sin

/**
 * Niva's emblem: a six-blade iris. [openness] 0 = closed (locked), 1 = open (unlocked).
 * Drawn with vector paths so it stays crisp at any size and costs almost nothing to animate.
 */
@Composable
fun Aperture(
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    openness: Float = 0.25f,
    rotation: Float = 0f,
    color: Color = Niva.colors.brass,
    ring: Boolean = true,
) {
    Canvas(modifier.size(size)) {
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val outer = this.size.minDimension / 2 * 0.86f
        val inner = outer * (0.16f + 0.62f * openness.coerceIn(0f, 1f))
        val twist = 34f * (1f - openness.coerceIn(0f, 1f)) + 6f
        if (ring) {
            drawCircle(color.copy(alpha = 0.9f), radius = this.size.minDimension / 2 * 0.98f, center = c, style = Stroke(width = this.size.minDimension * 0.018f))
        }
        for (i in 0 until 6) {
            val a = i * 60f - 90f + rotation
            val p = Path().apply {
                moveTo(c, outer, a)
                lineTo(c, outer, a + 64f)
                lineTo(c, inner, a + 60f + twist)
                lineTo(c, inner, a + twist)
                close()
            }
            drawPath(p, color.copy(alpha = 1f - i * 0.11f))
        }
    }
}

private fun pt(c: Offset, r: Float, deg: Float): Offset {
    val rad = Math.toRadians(deg.toDouble())
    return Offset(c.x + r * cos(rad).toFloat(), c.y + r * sin(rad).toFloat())
}
private fun Path.moveTo(c: Offset, r: Float, deg: Float) = pt(c, r, deg).let { moveTo(it.x, it.y) }
private fun Path.lineTo(c: Offset, r: Float, deg: Float) = pt(c, r, deg).let { lineTo(it.x, it.y) }

/** Slowly turning emblem for welcome and empty states. */
@Composable
fun BreathingAperture(modifier: Modifier = Modifier, size: Dp = 120.dp, color: Color = Niva.colors.brass) {
    val t = rememberInfiniteTransition(label = "aperture")
    val rot by t.animateFloat(0f, 60f, infiniteRepeatable(tween(24_000, easing = LinearEasing)), label = "rot")
    val open by t.animateFloat(0.18f, 0.42f, infiniteRepeatable(tween(4_200), RepeatMode.Reverse), label = "open")
    Aperture(modifier, size, open, rot, color)
}
