package app.niva.vault.ui.files

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.niva.vault.data.MediaEntity
import app.niva.vault.media.DecryptedFiles
import app.niva.vault.session.LocalSession
import app.niva.vault.session.VaultSession
import app.niva.vault.storage.FileTypes
import app.niva.vault.storage.VaultFileProvider
import app.niva.vault.ui.components.FileTypeArt
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.NivaDialog
import app.niva.vault.ui.components.NivaTextField
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.SecondaryButton
import app.niva.vault.ui.components.ToastHost
import app.niva.vault.ui.components.fileSubtitle
import app.niva.vault.ui.components.rememberExportFlow
import app.niva.vault.ui.components.rememberToast
import app.niva.vault.ui.formatBytes
import app.niva.vault.ui.formatDateTime
import app.niva.vault.ui.rememberExternalLauncher
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space
import app.niva.vault.ui.viewer.ZoomableImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val TEXT_PREVIEW_BYTES = 1024 * 1024
private const val TEXT_MAX_LINES = 20_000

/**
 * One document or other file: a PDF reader, a plain-text reader, or a details card, with export,
 * "open with another app", rename, favourite and delete. Previews are decrypted in memory only.
 */
@Composable
fun DocumentScreen(nav: NavController, id: String) {
    val session = LocalSession.current ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast = rememberToast()
    val item by session.repo.item(id).collectAsStateWithLifecycle(null)
    var menu by remember { mutableStateOf(false) }
    var confirmOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val export = rememberExportFlow { toast.show(it) }
    val openWith = rememberExternalLauncher(ActivityResultContracts.StartActivityForResult()) { _ -> }

    val m = item ?: run {
        Box(Modifier.fillMaxSize().background(Niva.colors.background))
        return
    }
    fun startOpenWith() {
        val uri = VaultFileProvider.grant(context, m)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, m.mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(view, "Open ${m.displayName} with").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The system chooser says so itself when no installed app can open this type.
        openWith(chooser)
    }

    Box(Modifier.fillMaxSize().background(Niva.colors.background)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", { nav.popBackStack() })
                Column(Modifier.weight(1f).padding(horizontal = Space.xs)) {
                    Text(FileTypes.baseName(m.displayName), style = Niva.type.bodyStrong, color = Niva.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(fileSubtitle(m), style = Niva.type.caption, color = Niva.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconAction(
                    if (m.favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    if (m.favorite) "Remove from favourites" else "Add to favourites",
                    { scope.launch { session.repo.setFavorite(listOf(m.id), !m.favorite) } },
                    tint = if (m.favorite) Niva.colors.brass else Niva.colors.text,
                )
                Box {
                    IconAction(Icons.Outlined.MoreVert, "More", { menu = true })
                    DropdownMenu(menu, { menu = false }, containerColor = Niva.colors.raised) {
                        MenuRow(Icons.AutoMirrored.Outlined.OpenInNew, "Open with another app") { menu = false; confirmOpen = true }
                        MenuRow(Icons.Outlined.IosShare, "Export a copy") { menu = false; export(listOf(m)) }
                        MenuRow(Icons.Outlined.DriveFileRenameOutline, "Rename") { menu = false; renaming = true }
                        MenuRow(Icons.Outlined.DeleteOutline, "Move to Recently deleted", Niva.colors.danger) { menu = false; confirmDelete = true }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    FileTypes.isPdf(m) -> PdfReader(session, m, onOpenWith = { confirmOpen = true })
                    FileTypes.isText(m) -> TextReader(session, m)
                    else -> FileDetails(m, onOpenWith = { confirmOpen = true }, onExport = { export(listOf(m)) })
                }
            }
        }
        ToastHost(toast, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 32.dp))
    }

    if (confirmOpen) {
        NivaDialog(
            onDismiss = { confirmOpen = false },
            title = "Open in another app?",
            body = "Niva hands a decrypted copy to the app you choose. That app can read it, and it may keep or back up its own copy. Niva stays unlocked until you come back or the screen turns off.",
            icon = Icons.AutoMirrored.Outlined.OpenInNew,
            iconTint = Niva.colors.warning,
            actions = {
                QuietButton("Cancel", { confirmOpen = false })
                PrimaryButton("Choose app", { confirmOpen = false; startOpenWith() })
            },
        )
    }
    if (renaming) {
        var name by remember(m.id) { mutableStateOf(m.displayName) }
        NivaDialog(
            onDismiss = { renaming = false },
            title = "Rename",
            content = {
                Spacer(Modifier.height(Space.m))
                NivaTextField(name, { name = it.take(200) }, "Name", Modifier.fillMaxWidth())
            },
            actions = {
                QuietButton("Cancel", { renaming = false })
                PrimaryButton("Save", { scope.launch { session.repo.rename(m.id, name) }; renaming = false }, enabled = name.isNotBlank())
            },
        )
    }
    if (confirmDelete) {
        NivaDialog(
            onDismiss = { confirmDelete = false },
            title = "Move to Recently deleted?",
            body = "You can restore it for 30 days from Privacy › Recently deleted. After that it's erased for good.",
            actions = {
                QuietButton("Cancel", { confirmDelete = false })
                PrimaryButton("Move", {
                    confirmDelete = false
                    scope.launch { session.repo.moveToTrash(listOf(m.id)); nav.popBackStack() }
                }, color = Niva.colors.danger, contentColor = Niva.colors.background)
            },
        )
    }
}

@Composable
private fun MenuRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color = Niva.colors.text, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, style = Niva.type.body, color = tint) },
        leadingIcon = { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) },
        onClick = onClick,
    )
}

/** Details card for types Niva can't preview. */
@Composable
private fun FileDetails(item: MediaEntity, onOpenWith: () -> Unit, onExport: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(Space.page),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(Space.xl))
        FileTypeArt(item, Modifier.size(128.dp).clip(Shapes.large), iconSize = 48.dp)
        Spacer(Modifier.height(Space.l))
        Text(item.displayName, style = Niva.type.title, color = Niva.colors.text, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(Space.l))
        Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(Shapes.large).background(Niva.colors.surface).padding(Space.m)) {
            DetailRow("Type", "${FileTypes.label(item)} · ${item.mimeType}")
            DetailRow("Size", formatBytes(item.sizeBytes))
            DetailRow("Added", formatDateTime(item.importedAt))
            DetailRow("Stored as", "Encrypted, ${formatBytes(item.storedBytes)} on this phone")
        }
        Spacer(Modifier.height(Space.xl))
        PrimaryButton("Open with another app", onOpenWith, Modifier.widthIn(max = 420.dp).fillMaxWidth(), icon = Icons.AutoMirrored.Outlined.OpenInNew)
        Spacer(Modifier.height(Space.s))
        SecondaryButton("Export a copy", onExport, Modifier.widthIn(max = 420.dp).fillMaxWidth(), icon = Icons.Outlined.IosShare)
        Spacer(Modifier.height(Space.m))
        Text(
            "Niva can't show this type of file itself. Both options give a decrypted copy to something outside the vault.",
            style = Niva.type.caption, color = Niva.colors.textTertiary, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 360.dp),
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = Niva.type.caption, color = Niva.colors.textTertiary, modifier = Modifier.width(88.dp))
        Text(value, style = Niva.type.body, color = Niva.colors.text, modifier = Modifier.weight(1f))
    }
}

private sealed interface TextState {
    data object Loading : TextState
    data class Ready(val lines: List<String>, val truncated: Boolean) : TextState
    data object Failed : TextState
}

/** Shows the first megabyte of a text file. Not selectable, so nothing reaches the clipboard. */
@Composable
private fun TextReader(session: VaultSession, item: MediaEntity) {
    val state by produceState<TextState>(TextState.Loading, item.id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val prefix = DecryptedFiles.readPrefix(session, item, TEXT_PREVIEW_BYTES)
                val text = String(prefix.bytes, Charsets.UTF_8)
                prefix.bytes.fill(0)
                val lines = text.lineSequence().take(TEXT_MAX_LINES).toList()
                TextState.Ready(lines, prefix.truncated || lines.size >= TEXT_MAX_LINES)
            }.getOrElse { TextState.Failed }
        }
    }
    val mono = FileTypes.isCodeLike(item.displayName)
    when (val s = state) {
        TextState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Niva.colors.brass) }
        TextState.Failed -> Message("This file couldn't be read. It may be damaged.")
        is TextState.Ready -> LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Space.page, end = Space.page, top = Space.s, bottom = Space.huge),
        ) {
            itemsIndexed(s.lines) { _, line ->
                Text(
                    line.ifEmpty { " " },
                    style = if (mono) Niva.type.caption.copy(fontFamily = FontFamily.Monospace) else Niva.type.body,
                    color = Niva.colors.text,
                )
            }
            if (s.truncated) item {
                Spacer(Modifier.height(Space.l))
                Text("Showing the beginning of this file. Export it to read the rest.", style = Niva.type.caption, color = Niva.colors.textTertiary)
            }
        }
    }
}

private sealed interface PdfState {
    data object Loading : PdfState
    data class Ready(val renderer: PdfRenderer, val fd: ParcelFileDescriptor, val pages: Int) : PdfState
    data class Unavailable(val reason: String) : PdfState
}

/**
 * Renders a PDF with the system renderer from an in-memory copy (Android 11+). Pages are drawn on demand
 * at screen width; tap a page to zoom.
 */
@Composable
private fun PdfReader(session: VaultSession, item: MediaEntity, onOpenWith: () -> Unit) {
    val mutex = remember { Mutex() }
    var closed by remember { mutableStateOf(false) }
    val state by produceState<PdfState>(PdfState.Loading, item.id) {
        value = withContext(Dispatchers.IO) {
            when {
                !DecryptedFiles.canUseMemoryFiles -> PdfState.Unavailable("Reading PDFs inside Niva needs Android 11 or newer.")
                item.sizeBytes > DecryptedFiles.MEMORY_LIMIT_BYTES -> PdfState.Unavailable("This PDF is too large to open inside Niva.")
                else -> runCatching {
                    val fd = DecryptedFiles.toMemoryFile(session, item)
                    try {
                        val r = PdfRenderer(fd)
                        PdfState.Ready(r, fd, r.pageCount)
                    } catch (e: Exception) {
                        fd.close(); throw e
                    }
                }.getOrElse { PdfState.Unavailable("This PDF can't be shown here. It may be protected with a password or damaged.") }
            }
        }
    }
    DisposableEffect(state) {
        val s = state
        onDispose {
            if (s is PdfState.Ready) {
                closed = true
                kotlinx.coroutines.runBlocking { mutex.withLock { runCatching { s.renderer.close() }; runCatching { s.fd.close() } } }
            }
        }
    }
    var zoomPage by remember { mutableStateOf<Int?>(null) }
    when (val s = state) {
        PdfState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Niva.colors.brass) }
        is PdfState.Unavailable -> Column(Modifier.fillMaxSize().padding(Space.page), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            FileTypeArt(item, Modifier.size(112.dp).clip(Shapes.large), iconSize = 44.dp)
            Spacer(Modifier.height(Space.l))
            Text(s.reason, style = Niva.type.body, color = Niva.colors.textSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(Space.l))
            SecondaryButton("Open with another app", onOpenWith, icon = Icons.AutoMirrored.Outlined.OpenInNew)
        }
        is PdfState.Ready -> {
            val listState = rememberLazyListState()
            val current by remember { derivedStateOf { listState.firstVisibleItemIndex + 1 } }
            BoxWithConstraints(Modifier.fillMaxSize().background(Niva.colors.surface)) {
                val density = LocalDensity.current
                val targetPx = with(density) { (maxWidth - Space.m * 2).toPx() }.toInt().coerceIn(320, 1800)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(Space.m),
                    verticalArrangement = Arrangement.spacedBy(Space.s),
                ) {
                    items(s.pages, key = { it }) { i ->
                        PdfPageView(s.renderer, mutex, { closed }, i, targetPx, Modifier.fillMaxWidth()) { zoomPage = i }
                    }
                }
                if (s.pages > 1) {
                    Text(
                        "$current / ${s.pages}", style = Niva.type.label, color = Niva.colors.text,
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = Space.m)
                            .clip(Shapes.pill).background(Niva.colors.raised).padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
            zoomPage?.let { page ->
                Dialog(onDismissRequest = { zoomPage = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                    Box(Modifier.fillMaxSize().background(Niva.colors.stage)) {
                        val bmp by produceState<ImageBitmap?>(null, page) { value = renderPage(s.renderer, mutex, { closed }, page, 2400) }
                        bmp?.let { ZoomableImage(it, Modifier.fillMaxSize(), onTap = {}, onZoomChanged = {}, resetKey = page) }
                            ?: CircularProgressIndicator(Modifier.align(Alignment.Center), color = Niva.colors.brass)
                        IconAction(
                            Icons.Outlined.Close, "Close", { zoomPage = null },
                            Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(Space.xs),
                            tint = Color.White, background = Color.Black.copy(alpha = 0.35f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageView(renderer: PdfRenderer, mutex: Mutex, isClosed: () -> Boolean, index: Int, widthPx: Int, modifier: Modifier, onClick: () -> Unit) {
    val bmp by produceState<ImageBitmap?>(null, index, widthPx) { value = renderPage(renderer, mutex, isClosed, index, widthPx) }
    val ratio = bmp?.let { it.width.toFloat() / it.height } ?: (1f / 1.414f)
    Box(
        modifier.aspectRatio(ratio).clip(Shapes.small).background(Color.White).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        bmp?.let { Image(it, "Page ${index + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            ?: CircularProgressIndicator(Modifier.size(24.dp), color = Niva.colors.brass, strokeWidth = 2.dp)
    }
}

/** The system renderer handles one page at a time, so every render takes the lock. */
private suspend fun renderPage(renderer: PdfRenderer, mutex: Mutex, isClosed: () -> Boolean, index: Int, widthPx: Int): ImageBitmap? =
    withContext(Dispatchers.IO) {
        mutex.withLock {
            if (isClosed()) return@withLock null
            runCatching {
                renderer.openPage(index).use { page ->
                    val scale = widthPx.toFloat() / page.width.coerceAtLeast(1)
                    val w = widthPx.coerceAtLeast(1)
                    val h = (page.height * scale).toInt().coerceIn(1, 6000)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp.asImageBitmap()
                }
            }.getOrNull()
        }
    }

@Composable
private fun Message(text: String) {
    Box(Modifier.fillMaxSize().padding(Space.xl), contentAlignment = Alignment.Center) {
        Text(text, style = Niva.type.body, color = Niva.colors.textSecondary, textAlign = TextAlign.Center)
    }
}
