package app.niva.vault.ui.albums

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.niva.vault.LocalContainer
import app.niva.vault.data.MediaEntity
import app.niva.vault.session.LocalSession
import app.niva.vault.ui.LocalImportActions
import app.niva.vault.ui.openItem
import app.niva.vault.storage.FileTypes
import app.niva.vault.ui.LocalViewerQueue
import app.niva.vault.ui.Routes
import app.niva.vault.ui.components.AddSourceSheet
import app.niva.vault.ui.components.AlbumPickerSheet
import app.niva.vault.ui.components.EmptyState
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.ImportProgressCard
import app.niva.vault.ui.components.MediaThumbnail
import app.niva.vault.ui.components.NivaDialog
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.SelectionBar
import app.niva.vault.ui.components.SelectionTray
import app.niva.vault.ui.components.ToastHost
import app.niva.vault.ui.components.pinchColumns
import app.niva.vault.ui.components.rememberExportFlow
import app.niva.vault.ui.components.rememberToast
import app.niva.vault.ui.formatCount
import app.niva.vault.ui.sharedMedia
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun AlbumDetailScreen(nav: NavController, albumId: String) {
    val session = LocalSession.current ?: return
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    val queue = LocalViewerQueue.current
    val imports = LocalImportActions.current
    val prefs by container.settings.state.collectAsStateWithLifecycle()
    val smart = albumId == SMART_FAVORITES || albumId == SMART_VIDEOS

    val itemsFlow = remember(albumId) {
        when (albumId) {
            SMART_FAVORITES -> session.repo.library().map { l -> l.filter { it.favorite } }
            SMART_VIDEOS -> session.repo.library().map { l -> l.filter { it.isVideo } }
            else -> session.repo.albumMedia(albumId)
        }
    }
    val items by itemsFlow.collectAsStateWithLifecycle(initialValue = null)
    val album by remember(albumId) { session.repo.album(albumId) }.collectAsStateWithLifecycle(initialValue = null)
    val title = when (albumId) { SMART_FAVORITES -> "Favourites"; SMART_VIDEOS -> "Videos"; else -> album?.name ?: "" }

    var selection by remember { mutableStateOf(setOf<String>()) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var addSheet by remember { mutableStateOf(false) }
    var albumSheet by remember { mutableStateOf(false) }
    var trashing by remember { mutableStateOf(false) }
    val toast = rememberToast()
    val export = rememberExportFlow { toast.show(it) }
    val selecting = selection.isNotEmpty()
    val list = items.orEmpty()

    BackHandler(enabled = selecting) { selection = emptySet() }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(prefs.gridColumns),
            modifier = Modifier.fillMaxSize().pinchColumns(
                onFewer = { container.settings.update { it.copy(gridColumns = (it.gridColumns - 1).coerceAtLeast(2)) } },
                onMore = { container.settings.update { it.copy(gridColumns = (it.gridColumns + 1).coerceAtMost(6)) } },
            ),
            contentPadding = PaddingValues(bottom = 120.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.statusBarsPadding().padding(bottom = Space.s)) {
                    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                        IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", { nav.popBackStack() })
                        Spacer(Modifier.weight(1f))
                        if (!smart) {
                            IconAction(Icons.Outlined.Add, "Add items", { addSheet = true })
                            Box {
                                IconAction(Icons.Outlined.MoreVert, "More", { menu = true })
                                DropdownMenu(menu, { menu = false }, containerColor = Niva.colors.raised) {
                                    DropdownMenuItem(
                                        text = { Text("Rename", style = Niva.type.body) },
                                        leadingIcon = { Icon(Icons.Outlined.DriveFileRenameOutline, null) },
                                        onClick = { menu = false; renaming = true },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete album", style = Niva.type.body, color = Niva.colors.danger) },
                                        leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, tint = Niva.colors.danger) },
                                        onClick = { menu = false; deleting = true },
                                    )
                                }
                            }
                        }
                    }
                    Column(Modifier.padding(horizontal = Space.page)) {
                        Text(title, style = Niva.type.display, color = Niva.colors.text)
                        Text(if (items == null) " " else formatCount(list.size, "item"), style = Niva.type.caption, color = Niva.colors.textSecondary)
                    }
                }
            }
            itemsIndexed(list, key = { _, m -> m.id }) { _, m ->
                MediaThumbnail(
                    m,
                    Modifier.animateItem().sharedMedia(m.id, enabled = !selecting),
                    selected = m.id in selection,
                    selectionMode = selecting,
                    onClick = {
                        if (selecting) selection = selection.toggle(m.id) else openItem(nav, queue, list, m)
                    },
                    onLongClick = { selection = selection.toggle(m.id) },
                )
            }
            if (items != null && list.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        "An empty album", "Add photos and videos from your vault, or import new ones straight into this album.",
                        modifier = Modifier.padding(top = Space.huge),
                        action = if (!smart) ({ PrimaryButton("Add items", { addSheet = true }, icon = Icons.Outlined.Add) }) else null,
                    )
                }
            }
        }

        AnimatedVisibility(selecting, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            Box(Modifier.background(Niva.colors.background.copy(alpha = 0.96f))) {
                SelectionBar(selection.size, onClose = { selection = emptySet() }, onSelectAll = { selection = list.map { it.id }.toSet() })
            }
        }
        AnimatedVisibility(
            selecting, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(Motion.enter()) { it } + fadeIn(), exit = slideOutVertically(Motion.exit()) { it } + fadeOut(),
        ) {
            val chosen: List<MediaEntity> = list.filter { it.id in selection }
            SelectionTray(
                enabled = true,
                onFavorite = {
                    val allFav = chosen.all { it.favorite }
                    scope.launch { session.repo.setFavorite(selection.toList(), !allFav) }
                    selection = emptySet()
                },
                onAddToAlbum = { albumSheet = true },
                onExport = { export(chosen); selection = emptySet() },
                onDelete = { trashing = true },
                extra = if (!smart) ({
                    if (selection.size == 1) IconAction(Icons.Outlined.Image, "Use as album cover", {
                        val id = selection.first()
                        scope.launch { session.repo.setAlbumCover(albumId, id) }
                        selection = emptySet(); toast.show("Album cover updated")
                    })
                    IconAction(Icons.Outlined.RemoveCircleOutline, "Remove from album", {
                        val ids = selection.toList()
                        scope.launch { session.repo.removeFromAlbum(albumId, ids) }
                        selection = emptySet(); toast.show("Removed from album. Still in your library.")
                    })
                }) else null,
            )
        }
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp)) {
            if (!selecting) ImportProgressCard(session.importer)
            ToastHost(toast, Modifier.padding(bottom = if (selecting) 72.dp else 0.dp))
        }
    }

    if (addSheet) AddSourceSheet(
        onDismiss = { addSheet = false },
        onGallery = { imports.fromGallery(albumId) },
        onFiles = { imports.fromDocuments(FileTypes.pickerAny, albumId) },
        filesSubtitle = "Photos, videos, audio, documents or any file",
        onVault = { nav.navigate(Routes.pick(albumId)) },
    )
    if (albumSheet) {
        val ids = selection.toList()
        AlbumPickerSheet(
            onDismiss = { albumSheet = false },
            onPick = { id -> scope.launch { session.repo.addToAlbum(id, ids) }; selection = emptySet(); toast.show("Added to album") },
            onCreate = { name -> scope.launch { session.repo.createAlbum(name, ids) }; selection = emptySet(); toast.show("Album created") },
        )
    }
    if (renaming) NewAlbumDialog(onDismiss = { renaming = false }, initial = title, title = "Rename album", confirm = "Save") { name ->
        renaming = false
        scope.launch { session.repo.renameAlbum(albumId, name) }
    }
    if (deleting) NivaDialog(
        onDismiss = { deleting = false },
        title = "Delete “$title”?",
        body = "Only the album is removed. Its photos and videos stay in your library.",
        actions = {
            QuietButton("Cancel", { deleting = false })
            PrimaryButton("Delete album", {
                deleting = false
                scope.launch { session.repo.deleteAlbum(albumId) }
                nav.popBackStack()
            }, color = Niva.colors.danger, contentColor = Niva.colors.background)
        },
    )
    if (trashing) NivaDialog(
        onDismiss = { trashing = false },
        title = "Move ${formatCount(selection.size, "item")} to Recently deleted?",
        body = "They leave every album and your library. You can restore them for 30 days.",
        actions = {
            QuietButton("Cancel", { trashing = false })
            PrimaryButton("Move", {
                val ids = selection.toList()
                trashing = false; selection = emptySet()
                scope.launch { session.repo.moveToTrash(ids) }
                toast.show("Moved to Recently deleted")
            }, color = Niva.colors.danger, contentColor = Niva.colors.background)
        },
    )
}

internal fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id
