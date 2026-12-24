package app.niva.vault.ui.files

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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import app.niva.vault.LocalContainer
import app.niva.vault.session.LocalSession
import app.niva.vault.storage.FileTypes
import app.niva.vault.ui.LocalImportActions
import app.niva.vault.ui.LocalViewerQueue
import app.niva.vault.ui.components.AlbumPickerSheet
import app.niva.vault.ui.components.EmptyState
import app.niva.vault.ui.components.FileRow
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.NivaDialog
import app.niva.vault.ui.components.NivaTextField
import app.niva.vault.ui.components.PageHeader
import app.niva.vault.ui.components.Pill
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.SelectionBar
import app.niva.vault.ui.components.SelectionTray
import app.niva.vault.ui.components.SheetOption
import app.niva.vault.ui.components.ToastHost
import app.niva.vault.ui.components.rememberExportFlow
import app.niva.vault.ui.components.rememberToast
import app.niva.vault.ui.formatBytes
import app.niva.vault.ui.formatCount
import app.niva.vault.ui.openItem
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.launch

/**
 * The Files tab: audio, documents and every other kind of file, kept apart from the photo Library.
 * Same encryption, selection, albums, export and trash as photos.
 */
@Composable
fun FilesScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val container = LocalContainer.current
    val vm: FilesViewModel = viewModel { FilesViewModel(session) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val section by vm.section.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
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

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 132.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
        ) {
            item(key = "header", contentType = "header") {
                Column(Modifier.statusBarsPadding()) {
                    Spacer(Modifier.height(if (selecting) 64.dp else Space.m))
                    AnimatedContent(searching, transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) }, label = "hdr") { s ->
                        if (s) {
                            Row(Modifier.padding(horizontal = Space.page, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                                NivaTextField(
                                    value = query, onValueChange = { vm.query.value = it }, placeholder = "Search by name or type",
                                    leading = Icons.Outlined.Search, modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(Space.xs))
                                IconAction(Icons.Outlined.Close, "Close search", { searching = false; vm.query.value = "" })
                            }
                        } else {
                            PageHeader(
                                title = "Files",
                                subtitle = if (ui.loading) " " else filesSubtitle(ui),
                                actions = {
                                    IconAction(Icons.Outlined.Search, "Search", { searching = true })
                                    Box {
                                        IconAction(Icons.AutoMirrored.Outlined.Sort, "Sort", { sortMenu = true })
                                        DropdownMenu(sortMenu, { sortMenu = false }, containerColor = Niva.colors.raised) {
                                            FileSort.entries.forEach { o ->
                                                DropdownMenuItem(
                                                    text = { Text(o.label, style = Niva.type.body, color = if (o == sort) Niva.colors.brass else Niva.colors.text) },
                                                    onClick = { vm.sort.value = o; sortMenu = false },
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
                            FileSection.entries.forEach { s ->
                                val n = ui.count(s)
                                Pill(if (n != null && n > 0) "${s.label} $n" else s.label, s == section, { vm.section.value = s })
                            }
                        }
                    }
                }
            }

            items(ui.rows, key = { it.key }, contentType = { if (it is FileListRow.Header) "h" else "f" }) { row ->
                when (row) {
                    is FileListRow.Header -> Row(
                        Modifier.fillMaxWidth().animateItem().padding(start = Space.page, end = Space.page, top = Space.l, bottom = Space.xs),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Text(row.label, style = Niva.type.headline, color = Niva.colors.text, modifier = Modifier.weight(1f))
                        Text(row.count.toString(), style = Niva.type.caption, color = Niva.colors.textTertiary)
                    }
                    is FileListRow.Item -> {
                        val m = row.item
                        FileRow(
                            item = m,
                            selected = m.id in selection,
                            selectionMode = selecting,
                            onClick = { if (selecting) vm.toggle(m.id) else openItem(nav, queue, ui.items, m) },
                            onLongClick = { vm.toggle(m.id) },
                            modifier = Modifier.animateItem().padding(horizontal = Space.xs),
                        )
                    }
                }
            }

            if (!ui.loading && ui.items.isEmpty()) {
                item(key = "empty") {
                    Box(Modifier.fillMaxWidth().padding(top = 72.dp), contentAlignment = Alignment.Center) {
                        if (ui.totalCount == 0) {
                            EmptyState(
                                title = "No files yet",
                                body = "Keep voice notes, music, PDFs, documents and any other file here. Niva encrypts a copy on this phone and leaves the original where it is.",
                                action = { PrimaryButton("Add files", { addSheet = true }, icon = Icons.Outlined.Add) },
                            )
                        } else {
                            EmptyState(
                                title = "Nothing here",
                                body = if (query.isNotBlank()) "No files match “$query”." else "No ${section.label.lowercase()} yet.",
                                art = {},
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(selecting, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            Box(Modifier.background(Niva.colors.background.copy(alpha = 0.96f))) {
                SelectionBar(selection.size, onClose = vm::clearSelection, onSelectAll = { vm.select(ui.items.map { it.id }) })
            }
        }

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
        AddFilesSheet(
            onDismiss = { addSheet = false },
            onAudio = { imports.fromDocuments(FileTypes.pickerAudio) },
            onDocuments = { imports.fromDocuments(FileTypes.pickerDocuments) },
            onAny = { imports.fromDocuments(FileTypes.pickerAny) },
        )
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
            title = "Move ${formatCount(n, "file")} to Recently deleted?",
            body = "You can restore them for 30 days from Privacy › Recently deleted. After that they're erased for good.",
            actions = {
                QuietButton("Cancel", { confirmDelete = false })
                PrimaryButton("Move", { vm.trash(selection.toList()); confirmDelete = false; toast.show("Moved to Recently deleted") }, color = Niva.colors.danger, contentColor = Niva.colors.background)
            },
        )
    }
}

@Composable
private fun AddFilesSheet(onDismiss: () -> Unit, onAudio: () -> Unit, onDocuments: () -> Unit, onAny: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) = scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); then() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Niva.colors.raised, scrimColor = Niva.colors.scrim) {
        Column(Modifier.padding(horizontal = Space.page).padding(bottom = Space.xl).navigationBarsPadding()) {
            Text("Add files", style = Niva.type.title, color = Niva.colors.text)
            Spacer(Modifier.height(Space.xs))
            Text(
                "Niva encrypts a copy. The original stays where it is until you delete it yourself.",
                style = Niva.type.caption, color = Niva.colors.textSecondary,
            )
            Spacer(Modifier.height(Space.l))
            SheetOption(Icons.Outlined.GraphicEq, "Audio", "Voice notes, recordings, music") { close(onAudio) }
            SheetOption(Icons.Outlined.Description, "Documents", "PDF, Word, Excel, slides, text") { close(onDocuments) }
            SheetOption(Icons.Outlined.InsertDriveFile, "Any file", "Anything else, from any folder") { close(onAny) }
        }
    }
}

private fun filesSubtitle(ui: FilesUi): String {
    if (ui.totalCount == 0) return "Audio, documents and other files"
    return buildList {
        if (ui.audioCount > 0) add("${ui.audioCount} audio")
        if (ui.documentCount > 0) add(formatCount(ui.documentCount, "document"))
        if (ui.otherCount > 0) add("${ui.otherCount} other")
        add(formatBytes(ui.totalBytes))
    }.joinToString(" · ")
}
