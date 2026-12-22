package app.niva.vault.ui.viewer

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import app.niva.vault.ui.theme.Motion
import kotlinx.coroutines.launch

/**
 * Pinch, pan and double-tap zoom. When not zoomed, single-finger drags are left alone so the pager
 * (horizontal) and swipe-to-dismiss (vertical) keep working.
 */
@Composable
fun ZoomableImage(
    bitmap: ImageBitmap,
    modifier: Modifier = Modifier,
    onTap: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    resetKey: Any,
) {
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val offset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(resetKey) { scale.snapTo(1f); offset.snapTo(Offset.Zero) }
    LaunchedEffect(scale.value > 1.01f) { onZoomChanged(scale.value > 1.01f) }

    fun clamp(o: Offset, s: Float): Offset {
        val maxX = (size.width * (s - 1f)) / 2f
        val maxY = (size.height * (s - 1f)) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { tap ->
                        scope.launch {
                            if (scale.value > 1.05f) {
                                launch { scale.animateTo(1f, Motion.standard()) }
                                offset.animateTo(Offset.Zero, Motion.standard())
                            } else {
                                val target = 2.6f
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val newOffset = clamp((center - tap) * (target - 1f), target)
                                launch { scale.animateTo(target, Motion.standard()) }
                                offset.animateTo(newOffset, Motion.standard())
                            }
                        }
                    },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointers = event.changes.count { it.pressed }
                        val zoomed = scale.value > 1.01f
                        if (pointers >= 2 || zoomed) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = false)
                            val newScale = (scale.value * zoom).coerceIn(1f, 6f)
                            val center = Offset(size.width / 2f, size.height / 2f)
                            // Keep the point under the fingers stationary while scaling.
                            val focal = centroid - center
                            val o = (offset.value - focal) * (newScale / scale.value) + focal + pan
                            scope.launch {
                                scale.snapTo(newScale)
                                offset.snapTo(clamp(o, newScale))
                            }
                            // Only claim the gesture when we actually used it.
                            if (pointers >= 2 || (zoomed && newScale > 1.01f)) {
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (scale.value < 1.02f) scope.launch {
                        launch { scale.animateTo(1f, Motion.standard()) }
                        offset.animateTo(Offset.Zero, Motion.standard())
                    }
                }
            },
    ) {
        Image(
            bitmap, contentDescription = null, contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale.value; scaleY = scale.value
                translationX = offset.value.x; translationY = offset.value.y
            },
        )
    }
}
