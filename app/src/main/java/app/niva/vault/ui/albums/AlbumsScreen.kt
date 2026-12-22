package app.niva.vault.ui.albums

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.niva.vault.data.AlbumSummary
import app.niva.vault.session.LocalSession
import app.niva.vault.ui.Routes
import app.niva.vault.ui.components.AlbumCoverThumb
import app.niva.vault.ui.components.EmptyState
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.NivaDialog
import app.niva.vault.ui.components.NivaTextField
import app.niva.vault.ui.components.PageHeader
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.SectionLabel
import app.niva.vault.ui.components.pressScale
import app.niva.vault.ui.formatCount
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.launch

@Composable
fun AlbumsScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val scope = rememberCoroutineScope()
    val albums by session.repo.albumSummaries().collectAsStateWithLifecycle(initialValue = null)
    val library by session.repo.library().collectAsStateWithLifecycle(initialValue = emptyList())
    var creating by remember { mutableStateOf(false) }

    val favorites = remember(library) { library.filter { it.favorite } }
    val videos = remember(library) { library.filter { it.isVideo } }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Space.page, end = Space.page, bottom = 120.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(Space.m),
        verticalArrangement = Arrangement.spacedBy(Space.l),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.statusBarsPadding()) {
                Spacer(Modifier.height(Space.m))
                PageHeader(
                    title = "Albums",
                    subtitle = albums?.let { if (it.isEmpty()) "Group what belongs together" else formatCount(it.size, "album") } ?: " ",
                    modifier = Modifier.padding(start = 0.dp),
                    actions = { IconAction(Icons.Outlined.Add, "New album", { creating = true }) },
                )
            }
        }
        if (favorites.isNotEmpty() || videos.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Smart collections") }
            if (favorites.isNotEmpty()) item {
                SmartCard("Favourites", favorites.size, Icons.Outlined.Favorite, favorites.first().id) { nav.navigate(Routes.album(SMART_FAVORITES)) }
            }
            if (videos.isNotEmpty()) item {
                SmartCard("Videos", videos.size, Icons.Outlined.Videocam, videos.first().id) { nav.navigate(Routes.album(SMART_VIDEOS)) }
            }
        }
        val list = albums
        if (list != null) {
            item(span = { GridItemSpan(maxLineSpan) }) { SectionLabel("Your albums", Modifier.padding(top = Space.xs)) }
            items(list, key = { it.id }) { a -> AlbumCard(a) { nav.navigate(Routes.album(a.id)) } }
            item { NewAlbumCard { creating = true } }
            if (list.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        "No albums yet", "Albums are private collections inside your vault, like trips, people or documents.",
                        art = { Icon(Icons.Outlined.Collections, null, tint = Niva.colors.brass, modifier = Modifier.size(48.dp)) },
                        modifier = Modifier.padding(top = Space.xl),
                    )
                }
            }
        }
    }

    if (creating) {
        NewAlbumDialog(onDismiss = { creating = false }) { name ->
            creating = false
            scope.launch {
                val id = session.repo.createAlbum(name)
                nav.navigate(Routes.album(id))
            }
        }
    }
}

const val SMART_FAVORITES = "smart-favorites"
const val SMART_VIDEOS = "smart-videos"

@Composable
fun NewAlbumDialog(onDismiss: () -> Unit, initial: String = "", title: String = "New album", confirm: String = "Create", onConfirm: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    NivaDialog(
        onDismiss = onDismiss,
        title = title,
        content = {
            Spacer(Modifier.height(Space.m))
            NivaTextField(name, { name = it.take(80) }, "Album name", Modifier.fillMaxWidth())
        },
        actions = {
            QuietButton("Cancel", onDismiss)
            PrimaryButton(confirm, { onConfirm(name.trim()) }, enabled = name.isNotBlank())
        },
    )
}

@Composable
private fun AlbumCard(a: AlbumSummary, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(Modifier.pressScale(source).clickable(source, null, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(Shapes.large).background(Niva.colors.surface)) {
            if (a.coverId != null) {
                AlbumCoverThumb(a.coverId, Modifier.fillMaxSize())
            } else {
                Icon(Icons.Outlined.Collections, null, tint = Niva.colors.textTertiary, modifier = Modifier.align(Alignment.Center).size(32.dp))
            }
        }
        Spacer(Modifier.height(Space.xs))
        Text(a.name, style = Niva.type.headline, color = Niva.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(formatCount(a.itemCount, "item"), style = Niva.type.caption, color = Niva.colors.textSecondary)
    }
}

@Composable
private fun SmartCard(title: String, count: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, coverId: String, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(Modifier.pressScale(source).clickable(source, null, onClick = onClick)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(Shapes.large).background(Niva.colors.surface)) {
            AlbumCoverThumb(coverId, Modifier.fillMaxSize())
            Box(
                Modifier.align(Alignment.TopStart).padding(10.dp).size(32.dp).clip(Shapes.pill).background(Niva.colors.background.copy(alpha = 0.8f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = Niva.colors.brass, modifier = Modifier.size(17.dp)) }
        }
        Spacer(Modifier.height(Space.xs))
        Text(title, style = Niva.type.headline, color = Niva.colors.text)
        Text(formatCount(count, "item"), style = Niva.type.caption, color = Niva.colors.textSecondary)
    }
}

@Composable
private fun NewAlbumCard(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(Modifier.pressScale(source).clickable(source, null, onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(Shapes.large).border(1.5.dp, Niva.colors.line, Shapes.large),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Add, null, tint = Niva.colors.textSecondary, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(Space.xs))
        Text("New album", style = Niva.type.headline, color = Niva.colors.textSecondary)
        Text(" ", style = Niva.type.caption)
    }
}

