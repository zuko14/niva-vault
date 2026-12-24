package app.niva.vault.ui

import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import app.niva.vault.LocalContainer

val LocalSharedScope = compositionLocalOf<SharedTransitionScope?> { null }
val LocalAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/** Shared-element hook so a thumbnail grows into the viewer (and back) with continuous geometry. */
@Composable
fun Modifier.sharedMedia(id: String, enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val shared = LocalSharedScope.current ?: return this
    val animated = LocalAnimatedScope.current ?: return this
    return with(shared) {
        this@sharedMedia.sharedElement(rememberSharedContentState(key = "media-$id"), animatedVisibilityScope = animated)
    }
}

/** What the viewer should page through, set right before navigating to it. */
class ViewerQueue {
    var ids by mutableStateOf<List<String>>(emptyList())
        private set
    var start by mutableStateOf(0)
        private set

    fun set(ids: List<String>, start: Int) {
        this.ids = ids
        this.start = start.coerceIn(0, (ids.size - 1).coerceAtLeast(0))
    }
}

val LocalViewerQueue = staticCompositionLocalOf { ViewerQueue() }

/** Imports from the system photo picker or file browser, optionally into an album. */
interface ImportActions {
    fun fromGallery(albumId: String? = null)
    /** Photos and videos from any folder. */
    fun fromFiles(albumId: String? = null)
    /** Any files matching [mimeTypes] (audio, documents, or everything). */
    fun fromDocuments(mimeTypes: Array<String>, albumId: String? = null)
}

val LocalImportActions = staticCompositionLocalOf<ImportActions> { error("No import actions") }

/**
 * Activity-result launcher that tells the session a system screen is in front, so leaving the app
 * to pick files does not trigger auto-lock.
 */
@Composable
fun <I, O> rememberExternalLauncher(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): (I) -> Unit {
    val sessions = LocalContainer.current.sessions
    val launcher: ManagedActivityResultLauncher<I, O> = rememberLauncherForActivityResult(contract) { result ->
        sessions.endExternal()
        onResult(result)
    }
    return { input ->
        sessions.beginExternal()
        runCatching { launcher.launch(input) }.onFailure { sessions.endExternal() }
    }
}
