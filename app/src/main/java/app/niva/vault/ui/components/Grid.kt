package app.niva.vault.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

/** Two-finger pinch on a grid changes its column count, one step per gesture. Single-finger scrolling is untouched. */
fun Modifier.pinchColumns(onFewer: () -> Unit, onMore: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var zoom = 1f
        var fired = false
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                zoom *= event.calculateZoom()
                event.changes.forEach { it.consume() }
                if (!fired && zoom > 1.22f) { onFewer(); fired = true }
                if (!fired && zoom < 0.82f) { onMore(); fired = true }
            }
        } while (event.changes.any { it.pressed })
    }
}
