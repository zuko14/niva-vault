package app.niva.vault.ui.albums

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.niva.vault.session.LocalSession
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.MediaThumbnail
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.formatCount
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.launch

/** Picks existing vault items to add to an album. Items already in it are shown as selected and locked. */
@Composable
fun PickFromVaultScreen(nav: NavController, albumId: String) {
    val session = LocalSession.current ?: return
    val scope = rememberCoroutineScope()
    val library by session.repo.library().collectAsStateWithLifecycle(initialValue = emptyList())
    val inAlbum by remember(albumId) { session.repo.albumMedia(albumId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val existing = remember(inAlbum) { inAlbum.map { it.id }.toSet() }
    var chosen by remember { mutableStateOf(setOf<String>()) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.statusBarsPadding().fillMaxWidth().height(64.dp).padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.Outlined.Close, "Cancel", { nav.popBackStack() })
                Text(
                    if (chosen.isEmpty()) "Choose items" else "${chosen.size} chosen",
                    style = Niva.type.title.copy(fontSize = Niva.type.headline.fontSize * 1.25f), color = Niva.colors.text,
                    modifier = Modifier.padding(start = Space.xs),
                )
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 120.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(library, key = { it.id }) { m ->
                    val already = m.id in existing
                    MediaThumbnail(
                        m,
                        selected = already || m.id in chosen,
                        selectionMode = true,
                        onClick = { if (!already) chosen = chosen.toggle(m.id) },
                    )
                }
            }
        }
        AnimatedVisibility(
            chosen.isNotEmpty(), Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(Space.page),
            enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
        ) {
            PrimaryButton("Add ${formatCount(chosen.size, "item")}", {
                val ids = chosen.toList()
                scope.launch { session.repo.addToAlbum(albumId, ids); nav.popBackStack() }
            }, Modifier.fillMaxWidth())
        }
    }
}
