package app.niva.vault.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import app.niva.vault.LocalContainer
import app.niva.vault.session.LocalSession
import app.niva.vault.ui.LocalImportActions
import app.niva.vault.ui.LocalViewerQueue
import app.niva.vault.ui.Routes
import app.niva.vault.ui.components.AddSourceSheet
import app.niva.vault.ui.components.AlbumPickerSheet
import app.niva.vault.ui.components.EmptyState
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.MediaThumbnail
import app.niva.vault.ui.components.NivaDialog
import app.niva.vault.ui.components.NivaTextField
import app.niva.vault.ui.components.PageHeader
import app.niva.vault.ui.components.Pill
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.SelectionBar
import app.niva.vault.ui.components.SelectionTray
import app.niva.vault.ui.components.ToastHost
import app.niva.vault.ui.components.pinchColumns
import app.niva.vault.ui.components.rememberExportFlow
import app.niva.vault.ui.components.rememberToast
import app.niva.vault.ui.formatBytes
import app.niva.vault.ui.formatCount
import app.niva.vault.ui.sharedMedia
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Space

@Composable
fun LibraryScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val container = LocalContainer.current
    val vm: LibraryViewModel = viewModel { LibraryViewModel(session) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val filter by vm.filter.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val prefs by container.settings.state.collectAsStateWithLifecycle()
    val queue = LocalViewerQueue.current
    val imports = LocalImportActions.current
    val toast = rememberToast()

    var searching by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var addSheet by remember { mutableStateOf(false) }
    var albumSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val selecting = selection.isNotEmpty()
    val export = rememberExportFlow { toast.show(it) }

    BackHandler(enabled = selecting) { vm.clearSelection() }
    BackHandler(enabled = searching && !selecting) { searching = false; vm.query.value = "" }

    val gridState = rememberLazyGridState()
    val columns = prefs.gridColumns

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier
                .fillMaxSize()
                .pinchColumns(
                    onFewer = { container.settings.update { it.copy(gridColumns = (it.gridColumns - 1).coerceAtLeast(2)) } },
                    onMore = { container.settings.update { it.copy(gridColumns = (it.gridColumns + 1).coerceAtMost(6)) } },
                ),
            contentPadding = PaddingValues(bottom = 132.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header", contentType = "header") {
                Column(Modifier.statusBarsPadding()) {
                    Spacer(Modifier.height(if (selecting) 64.dp else Space.m))
                    AnimatedContent(searching, transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) }, label = "hdr") { s ->
                        if (s) {
                            Row(Modifier.padding(horizontal = Space.page, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                                NivaTextField(
                                    value = query, onValueChange = { vm.query.value = it }, placeholder = "Search by name or date",
                                    leading = Icons.Outlined.Search, modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(Space.xs))
                                IconAction(Icons.Outlined.Close, "Close search", { searching = false; vm.query.value = "" })
                            }
                        } else {
                            PageHeader(
                                title = "Library",
                                subtitle = if (ui.loading) " " else librarySubtitle(ui),
                                actions = {
                                    IconAction(Icons.Outlined.Search, "Search", { searching = true })
                                    Box {
                                        IconAction(Icons.AutoMirrored.Outlined.Sort, "Sort", { sortMenu = true })
                                        DropdownMenu(sortMenu, { sortMenu = false }, containerColor = Niva.colors.raised) {
                                            LibrarySort.entries.forEach { s ->
                                                DropdownMenuItem(
                                                    text = { Text(s.label, style = Niva.type.body, color = if (s == sort) Niva.colors.brass else Niva.colors.text) },
                                                    onClick = { vm.sort.value = s; sortMenu = false },
                                                )
                                            }
                                        }
                                    }
                                    IconAction(Icons.Outlined.Lock, "Lock now", { container.sessions.lock() })
                                },
                            )
                        }
                    }
                    AnimatedVisibility(ui.totalCount > 0, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Space.page, vertical = Space.s),
                            horizontalArrangement = Arrangement.spacedBy(Space.xs),
                        ) {
                            LibraryFilter.entries.forEach { f -> Pill(f.label, f == filter, { vm.filter.value = f }) }
                        }
                    }
                }
            }

            ui.rows.forEach { row ->
                when (row) {
                    is GridRow.Header -> item(span = { GridItemSpan(maxLineSpan) }, key = row.key, contentType = "section") {
                        Row(
                            Modifier.fillMaxWidth().padding(start = Space.page, end = Space.page, top = Space.l, bottom = Space.xs),
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Text(row.label, style = Niva.type.headline, color = Niva.colors.text, modifier = Modifier.weight(1f))
                            Text(row.count.toString(), style = Niva.type.caption, color = Niva.colors.textTertiary)
                        }
                    }
                    is GridRow.Cell -> item(key = row.key, contentType = "cell") {
                        val item = row.item
                        MediaThumbnail(
                            item = item,
                            modifier = Modifier.animateItem().sharedMedia(item.id, enabled = !selecting),
                            selected = item.id in selection,
                            selectionMode = selecting,
                            onClick = {
                                if (selecting) vm.toggle(item.id) else {
                                    queue.set(ui.items.map { it.id }, row.index)
                                    nav.navigate(Routes.VIEWER)
                                }
                            },
                            onLongClick = { vm.toggle(item.id) },
                        )
                    }
                }
            }

            if (!ui.loading && ui.items.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    Box(Modifier.fillMaxWidth().padding(top = 72.dp), contentAlignment = Alignment.Center) {
                        if (ui.totalCount == 0) {
                            EmptyState(
                                title = "Your vault is empty",
                                body = "Add photos and videos and Niva encrypts them on this phone. Originals stay in your gallery until you remove them.",
                                action = { PrimaryButton("Add photos and videos", { addSheet = true }, icon = Icons.Outlined.Add) },
                            )
                        } else {
                            EmptyState(
                                title = "Nothing here",
                                body = if (query.isNotBlank()) "No items match “$query”." else "No ${filter.label.lowercase()} yet.",
                                art = {},
                            )
                        }
                    }
                }
            }
        }

        // Selection chrome
        AnimatedVisibility(selecting, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            Box(Modifier.background(Niva.colors.background.copy(alpha = 0.96f))) {
                SelectionBar(selection.size, onClose = vm::clearSelection, onSelectAll = { vm.select(ui.items.map { it.id }) })
            }
        }

        // Add button (hidden while selecting; the floating nav sits under it)
        AnimatedVisibility(
            !selecting && ui.totalCount > 0,
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = Space.page, bottom = 84.dp),
            enter = scaleIn(Motion.enter()) + fadeIn(), exit = scaleOut(Motion.exit()) + fadeOut(),
        ) {
            PrimaryButton("Add", { addSheet = true }, icon = Icons.Outlined.Add)
        }

        AnimatedVisibility(
            selecting,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(Motion.enter()) { it } + fadeIn(), exit = slideOutVertically(Motion.exit()) { it } + fadeOut(),
        ) {
            val selectedItems = ui.items.filter { it.id in selection }
            SelectionTray(
                enabled = selection.isNotEmpty(),
                onFavorite = {
                    val allFav = selectedItems.all { it.favorite }
                    vm.setFavorite(selection.toList(), !allFav)
                    toast.show(if (allFav) "Removed from favourites" else "Added to favourites")
                    vm.clearSelection()
                },
                onAddToAlbum = { albumSheet = true },
                onExport = { export(selectedItems); vm.clearSelection() },
                onDelete = { confirmDelete = true },
            )
        }

        ToastHost(toast, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 150.dp))
    }

    if (addSheet) {
        AddSourceSheet(onDismiss = { addSheet = false }, onGallery = { imports.fromGallery() }, onFiles = { imports.fromFiles() })
    }
    if (albumSheet) {
        val ids = selection.toList()
        AlbumPickerSheet(
            onDismiss = { albumSheet = false },
            onPick = { vm.addToAlbum(it, ids); toast.show("Added to album") },
            onCreate = { vm.createAlbum(it, ids); toast.show("Album created") },
        )
    }
    if (confirmDelete) {
        val n = selection.size
        NivaDialog(
            onDismiss = { confirmDelete = false },
            title = "Move ${formatCount(n, "item")} to Recently deleted?",
            body = "You can restore them for 30 days from Privacy › Recently deleted. After that they're erased for good.",
            actions = {
                QuietButton("Cancel", { confirmDelete = false })
                PrimaryButton("Move", { vm.trash(selection.toList()); confirmDelete = false; toast.show("Moved to Recently deleted") }, color = Niva.colors.danger, contentColor = Niva.colors.background)
            },
        )
    }
}

private fun librarySubtitle(ui: LibraryUi): String {
    if (ui.totalCount == 0) return "Encrypted on this phone"
    val parts = buildList {
        if (ui.photoCount > 0) add(formatCount(ui.photoCount, "photo"))
        if (ui.videoCount > 0) add(formatCount(ui.videoCount, "video"))
        add(formatBytes(ui.totalBytes))
    }
    return parts.joinToString(" · ")
}
