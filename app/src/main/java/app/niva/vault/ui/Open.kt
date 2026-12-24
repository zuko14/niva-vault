package app.niva.vault.ui

import androidx.navigation.NavController
import app.niva.vault.data.MediaEntity

/**
 * Opens any vault item in the right place: photos and videos in the swipeable viewer (paging through the
 * visual items of [list]), audio in the player (with the audio items of [list] as its queue), and documents
 * or other files in the document screen.
 */
fun openItem(nav: NavController, queue: ViewerQueue, list: List<MediaEntity>, item: MediaEntity) {
    when {
        item.isVisual -> {
            val visual = list.filter { it.isVisual }.ifEmpty { listOf(item) }
            queue.set(visual.map { it.id }, visual.indexOfFirst { it.id == item.id }.coerceAtLeast(0))
            nav.navigate(Routes.VIEWER)
        }
        item.isAudio -> {
            val audio = list.filter { it.isAudio }.ifEmpty { listOf(item) }
            queue.set(audio.map { it.id }, audio.indexOfFirst { it.id == item.id }.coerceAtLeast(0))
            nav.navigate(Routes.AUDIO)
        }
        else -> nav.navigate(Routes.document(item.id))
    }
}
