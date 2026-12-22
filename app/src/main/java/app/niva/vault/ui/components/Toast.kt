package app.niva.vault.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.delay

@Stable
class ToastState {
    var message by mutableStateOf<String?>(null)
        private set
    private var serial by mutableStateOf(0)
    fun show(text: String) { message = text; serial++ }
    internal val key get() = serial
    internal fun clear() { message = null }
}

@Composable
fun rememberToast() = remember { ToastState() }

@Composable
fun ToastHost(state: ToastState, modifier: Modifier = Modifier) {
    LaunchedEffect(state.key) {
        if (state.message != null) { delay(3200); state.clear() }
    }
    AnimatedVisibility(
        state.message != null, modifier,
        enter = slideInVertically(Motion.enter()) { it / 2 } + fadeIn(),
        exit = slideOutVertically(Motion.exit()) { it / 2 } + fadeOut(),
    ) {
        Text(
            state.message.orEmpty(),
            style = Niva.type.label,
            color = Niva.colors.background,
            modifier = Modifier
                .padding(horizontal = Space.page)
                .widthIn(max = 420.dp)
                .clip(Shapes.medium)
                .background(Niva.colors.text)
                .padding(horizontal = Space.m, vertical = 14.dp),
        )
    }
}
