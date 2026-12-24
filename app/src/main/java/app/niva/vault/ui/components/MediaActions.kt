package app.niva.vault.ui.components

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.result.contract.ActivityResultContracts
import app.niva.vault.data.MediaEntity
import app.niva.vault.session.LocalSession
import app.niva.vault.ui.formatCount
import app.niva.vault.ui.rememberExternalLauncher
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.launch

/** Top bar shown while items are selected. */
@Composable
fun SelectionBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.Outlined.Close, "Cancel selection", onClose)
        Spacer(Modifier.width(Space.xs))
        AnimatedContent(count, transitionSpec = { fadeIn(Motion.enter()) togetherWith fadeOut(Motion.exit()) }, label = "count") { c ->
            Text(if (c == 0) "Select items" else "$c selected", style = Niva.type.title.copy(fontSize = Niva.type.headline.fontSize * 1.25f), color = Niva.colors.text)
        }
        Spacer(Modifier.weight(1f))
        IconAction(Icons.Outlined.SelectAll, "Select all", onSelectAll)
    }
}

/** Floating action tray for a selection. */
@Composable
fun SelectionTray(
    enabled: Boolean,
    onFavorite: () -> Unit,
    onAddToAlbum: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    extra: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .navigationBarsPadding()
            .padding(bottom = 12.dp)
            .clip(Shapes.pill)
            .background(Niva.colors.raised)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconAction(Icons.Outlined.FavoriteBorder, "Favourite", onFavorite, enabled = enabled)
        IconAction(Icons.Outlined.LibraryAdd, "Add to album", onAddToAlbum, enabled = enabled)
        extra?.invoke()
        IconAction(Icons.Outlined.IosShare, "Export decrypted copies", onExport, enabled = enabled)
        IconAction(Icons.Outlined.DeleteOutline, "Move to Recently deleted", onDelete, enabled = enabled, tint = Niva.colors.danger)
    }
}

/** Bottom sheet: where to add new items from. */
@Composable
fun AddSourceSheet(
    onDismiss: () -> Unit,
    onGallery: () -> Unit,
    onFiles: () -> Unit,
    onVault: (() -> Unit)? = null,
    filesSubtitle: String = "Any folder, SD card or USB drive, no limit",
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) = scope.launch { state.hide() }.invokeOnCompletion { onDismiss(); then() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Niva.colors.raised, scrimColor = Niva.colors.scrim) {
        Column(Modifier.padding(horizontal = Space.page).padding(bottom = Space.xl).navigationBarsPadding()) {
            Text("Add to your vault", style = Niva.type.title, color = Niva.colors.text)
            Spacer(Modifier.height(Space.xs))
            Text(
                "Niva encrypts a copy. Your originals stay in the gallery until you delete them yourself.",
                style = Niva.type.caption, color = Niva.colors.textSecondary,
            )
            Spacer(Modifier.height(Space.l))
            if (onVault != null) SheetOption(Icons.Outlined.Add, "From your vault", "Pick items already in Niva") { close(onVault) }
            SheetOption(Icons.Outlined.PhotoLibrary, "From photos", "The system photo picker, up to 100 at a time") { close(onGallery) }
            SheetOption(Icons.Outlined.Folder, "From files", filesSubtitle) { close(onFiles) }
        }
    }
}

@Composable
fun SheetOption(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, tint: androidx.compose.ui.graphics.Color = Niva.colors.text, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Shapes.medium).clickable(onClick = onClick).padding(vertical = Space.s, horizontal = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(44.dp).clip(Shapes.medium).background(Niva.colors.overlay), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(title, style = Niva.type.bodyStrong, color = tint)
            Text(subtitle, style = Niva.type.caption, color = Niva.colors.textSecondary)
        }
    }
}

/** Bottom sheet listing albums, with "New album". */
@Composable
fun AlbumPickerSheet(onDismiss: () -> Unit, onPick: (albumId: String) -> Unit, onCreate: (name: String) -> Unit) {
    val session = LocalSession.current ?: return
    val albums by session.repo.albumSummaries().collectAsStateWithLifecycle(emptyList())
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Niva.colors.raised, scrimColor = Niva.colors.scrim) {
        Column(Modifier.padding(horizontal = Space.page).padding(bottom = Space.xl).navigationBarsPadding()) {
            Text("Add to album", style = Niva.type.title, color = Niva.colors.text)
            Spacer(Modifier.height(Space.m))
            if (creating) {
                NivaTextField(name, { name = it.take(80) }, "Album name", Modifier.fillMaxWidth())
                Spacer(Modifier.height(Space.m))
                PrimaryButton("Create and add", { onCreate(name); onDismiss() }, Modifier.fillMaxWidth(), enabled = name.isNotBlank())
            } else {
                SheetOption(Icons.Outlined.Add, "New album", "Create one and add these items", tint = Niva.colors.brass) { creating = true }
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(albums, key = { it.id }) { a ->
                        Row(
                            Modifier.fillMaxWidth().clip(Shapes.medium).clickable { onPick(a.id); onDismiss() }.padding(vertical = Space.xs, horizontal = Space.xs),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(44.dp).clip(Shapes.small).background(Niva.colors.overlay)) {
                                val cover = remember(a.coverId) { a.coverId }
                                if (cover != null) AlbumCoverThumb(cover)
                            }
                            Spacer(Modifier.width(Space.m))
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = Niva.type.bodyStrong, color = Niva.colors.text)
                                Text(formatCount(a.itemCount, "item"), style = Niva.type.caption, color = Niva.colors.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Loads a media row by id to show its thumbnail (used for album covers). */
@Composable
fun AlbumCoverThumb(mediaId: String, modifier: Modifier = Modifier) {
    val session = LocalSession.current ?: return
    val item by session.repo.item(mediaId).collectAsStateWithLifecycle(null)
    item?.let { MediaThumbnail(it, modifier) }
}

/**
 * Shared export flow: a warning dialog, then the system folder picker, then decrypted copies are written.
 * Returns a function that starts it for a list of items.
 */
@Composable
fun rememberExportFlow(onDone: (String) -> Unit): (List<MediaEntity>) -> Unit {
    val session = LocalSession.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<List<MediaEntity>>(emptyList()) }
    var confirm by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    val launcher = rememberExternalLauncher(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        val s = session
        if (uri != null && s != null && pending.isNotEmpty()) {
            running = true
            scope.launch {
                val r = runCatching { s.exporter.exportToTree(pending, uri) { done = it } }.getOrNull()
                running = false
                onDone(
                    when {
                        r == null -> "Export failed. Nothing was changed in your vault."
                        r.failed == 0 -> "Exported ${formatCount(r.exported, "decrypted copy", "decrypted copies")}."
                        else -> "Exported ${r.exported}, ${r.failed} failed."
                    }
                )
                pending = emptyList()
            }
        }
    }
    if (confirm) {
        NivaDialog(
            onDismiss = { confirm = false },
            title = "Export ${formatCount(pending.size, "item")}?",
            body = "This saves normal, unencrypted copies to a folder you choose. Anyone with access to that folder can see them, and other apps may back them up. Items stay in your vault.",
            icon = Icons.Outlined.FileOpen,
            iconTint = Niva.colors.warning,
            actions = {
                QuietButton("Cancel", { confirm = false })
                PrimaryButton("Choose folder", { confirm = false; launcher(null) })
            },
        )
    }
    if (running) {
        NivaDialog(onDismiss = {}, title = "Exporting…", body = "$done of ${pending.size}", content = {
            Spacer(Modifier.height(Space.m))
            ProgressLine(if (pending.isEmpty()) 0f else done.toFloat() / pending.size)
        }, actions = {})
    }
    return { items -> if (items.isNotEmpty()) { pending = items; done = 0; confirm = true } }
}
