package app.niva.vault.ui.viewer

import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.niva.crypto.FileKeys
import app.niva.crypto.Secure
import app.niva.vault.data.MediaEntity
import app.niva.vault.media.MediaDecoding
import app.niva.vault.session.LocalSession
import app.niva.vault.session.VaultSession
import app.niva.vault.ui.LocalViewerQueue
import app.niva.vault.ui.components.AlbumPickerSheet
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.NivaDialog
import app.niva.vault.ui.components.PrimaryButton
import app.niva.vault.ui.components.QuietButton
import app.niva.vault.ui.components.ToastHost
import app.niva.vault.ui.components.rememberExportFlow
import app.niva.vault.ui.components.rememberThumbnail
import app.niva.vault.ui.components.rememberToast
import app.niva.vault.ui.formatBytes
import app.niva.vault.ui.formatDateTime
import app.niva.vault.ui.formatDuration
import app.niva.vault.ui.sharedMedia
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

@Composable
fun ViewerScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val queue = LocalViewerQueue.current
    val library by session.repo.library().collectAsStateWithLifecycle(initialValue = null)
    val byId = remember(library) { library?.associateBy { it.id } }
    // Keep the queue's order; drop items that were deleted while viewing.
    val items = remember(byId, queue.ids) { byId?.let { m -> queue.ids.mapNotNull { m[it] } } }
    if (items == null) return
    if (items.isEmpty()) {
        LaunchedEffect(Unit) { nav.popBackStack() }
        return
    }
    ViewerContent(nav, session, items, queue.start.coerceIn(0, items.size - 1), queue.ids.getOrNull(queue.start))
}

@Composable
private fun ViewerContent(nav: NavController, session: VaultSession, items: List<MediaEntity>, initialPage: Int, sharedId: String?) {
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage) { items.size }
    var chrome by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    var albumSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val dismiss = remember { Animatable(0f) }
    val toast = rememberToast()
    val export = rememberExportFlow { toast.show(it) }
    val current = items.getOrNull(pager.currentPage.coerceIn(0, items.size - 1)) ?: return

    ImmersiveMode(!chrome)

    val heightPx = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val progress = (abs(dismiss.value) / (heightPx * 0.5f)).coerceIn(0f, 1f)

    Box(
        Modifier
            .fillMaxSize()
            .background(Niva.colors.stage.copy(alpha = 1f - progress * 0.85f))
            .draggable(
                orientation = Orientation.Vertical,
                enabled = !zoomed,
                state = rememberDraggableState { d -> scope.launch { dismiss.snapTo(dismiss.value + d) } },
                onDragStopped = { velocity ->
                    if (abs(dismiss.value) > heightPx * 0.16f || abs(velocity) > 2400f) {
                        nav.popBackStack()
                    } else {
                        dismiss.animateTo(0f, Motion.standard())
                    }
                },
            )
    ) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            key = { items[it].id },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                translationY = dismiss.value
                val s = 1f - progress * 0.12f
                scaleX = s; scaleY = s
            },
        ) { page ->
            val item = items[page]
            val isShared = item.id == sharedId
            Box(Modifier.fillMaxSize().sharedMedia(item.id, enabled = isShared)) {
                if (item.isVideo) {
                    VideoPage(
                        session, item, active = pager.settledPage == page, chromeVisible = chrome,
                        onTap = { chrome = !chrome },
                        placeholder = { ThumbnailBackdrop(item) },
                    )
                } else {
                    PhotoPage(session, item, onTap = { chrome = !chrome }, onZoom = { if (pager.currentPage == page) zoomed = it }, active = pager.settledPage == page)
                }
            }
        }

        // Top chrome
        AnimatedVisibility(chrome && progress < 0.05f, Modifier.align(Alignment.TopCenter), enter = fadeIn(Motion.enter()), exit = fadeOut(Motion.exit())) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = Space.xs, vertical = Space.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconAction(Icons.AutoMirrored.Outlined.ArrowBack, "Back", { nav.popBackStack() }, tint = Color.White)
                Column(Modifier.weight(1f).padding(horizontal = Space.xs)) {
                    Text(formatDateTime(current.sortTime), style = Niva.type.bodyStrong, color = Color.White, maxLines = 1)
                    Text("${pager.currentPage + 1} of ${items.size}", style = Niva.type.caption, color = Color.White.copy(alpha = 0.7f))
                }
                IconAction(
                    if (current.favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    if (current.favorite) "Remove from favourites" else "Add to favourites",
                    { scope.launch { session.repo.setFavorite(listOf(current.id), !current.favorite) } },
                    tint = if (current.favorite) Niva.colors.brass else Color.White,
                )
                IconAction(Icons.Outlined.Info, "Details", { info = true }, tint = Color.White)
            }
        }

        // Bottom chrome (photos only; videos have their own controls)
        AnimatedVisibility(chrome && !current.isVideo && progress < 0.05f, Modifier.align(Alignment.BottomCenter), enter = fadeIn(Motion.enter()), exit = fadeOut(Motion.exit())) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                    .navigationBarsPadding()
                    .padding(vertical = Space.s),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
            ) {
                IconAction(Icons.Outlined.LibraryAdd, "Add to album", { albumSheet = true }, tint = Color.White)
                IconAction(Icons.Outlined.IosShare, "Export decrypted copy", { export(listOf(current)) }, tint = Color.White)
                IconAction(Icons.Outlined.DeleteOutline, "Move to Recently deleted", { confirmDelete = true }, tint = Color.White)
            }
        }
        ToastHost(toast, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 88.dp))
    }

    if (info) InfoSheet(current, onDismiss = { info = false }, onAlbum = { info = false; albumSheet = true }, onExport = { info = false; export(listOf(current)) }, onDelete = { info = false; confirmDelete = true })
    if (albumSheet) AlbumPickerSheet(
        onDismiss = { albumSheet = false },
        onPick = { id -> scope.launch { session.repo.addToAlbum(id, listOf(current.id)); toast.show("Added to album") } },
        onCreate = { name -> scope.launch { session.repo.createAlbum(name, listOf(current.id)); toast.show("Album created") } },
    )
    if (confirmDelete) NivaDialog(
        onDismiss = { confirmDelete = false },
        title = "Move to Recently deleted?",
        body = "You can restore it for 30 days from Privacy › Recently deleted.",
        actions = {
            QuietButton("Cancel", { confirmDelete = false })
            PrimaryButton("Move", {
                confirmDelete = false
                scope.launch { session.repo.moveToTrash(listOf(current.id)) }
            }, color = Niva.colors.danger, contentColor = Niva.colors.background)
        },
    )
}

@Composable
private fun ThumbnailBackdrop(item: MediaEntity) {
    val thumb = rememberThumbnail(item)
    if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
}

@Composable
private fun PhotoPage(session: VaultSession, item: MediaEntity, active: Boolean, onTap: () -> Unit, onZoom: (Boolean) -> Unit) {
    val maxSide = with(LocalConfiguration.current) { (maxOf(screenWidthDp, screenHeightDp) * LocalDensity.current.density * 2f).toInt().coerceIn(1600, 4096) }
    val thumb = rememberThumbnail(item)
    val full by produceState<ImageBitmap?>(null, item.id) {
        value = withContext(Dispatchers.IO) {
            if (session.isClosed) return@withContext null
            val fk = session.fileKey(item)
            val ck = FileKeys.contentKey(fk)
            try {
                MediaDecoding.decodeFull(session.objects.content(item.id), ck, maxSide, item.rotation)?.asImageBitmap()
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            } finally {
                Secure.wipe(fk, ck)
            }
        }
    }
    val shown = full ?: thumb
    if (shown != null) {
        ZoomableImage(shown, onTap = onTap, onZoomChanged = onZoom, resetKey = active to item.id)
    } else {
        Box(Modifier.fillMaxSize())
    }
}

@Composable
private fun InfoSheet(item: MediaEntity, onDismiss: () -> Unit, onAlbum: () -> Unit, onExport: () -> Unit, onDelete: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Niva.colors.raised, scrimColor = Niva.colors.scrim) {
        Column(Modifier.padding(horizontal = Space.page).padding(bottom = Space.xl).navigationBarsPadding()) {
            Text(item.displayName, style = Niva.type.title.copy(fontSize = Niva.type.headline.fontSize * 1.2f), color = Niva.colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(Space.m))
            InfoRow(if (item.takenAt != null) "Taken" else "Added", formatDateTime(item.sortTime))
            if (item.takenAt != null) InfoRow("Added to Niva", formatDateTime(item.importedAt))
            if (item.width > 0) InfoRow("Dimensions", if (item.rotation % 180 != 0) "${item.height} × ${item.width}" else "${item.width} × ${item.height}")
            if (item.isVideo) InfoRow("Length", formatDuration(item.durationMs))
            InfoRow("Size", formatBytes(item.sizeBytes))
            InfoRow("Type", item.mimeType)
            InfoRow("Protection", "AES-256-GCM, own key")
            Spacer(Modifier.height(Space.l))
            Row {
                QuietButton("Add to album", onAlbum, color = Niva.colors.text)
                QuietButton("Export", onExport, color = Niva.colors.text)
                Spacer(Modifier.weight(1f))
                QuietButton("Delete", onDelete, color = Niva.colors.danger)
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
        Text(label, style = Niva.type.body, color = Niva.colors.textSecondary, modifier = Modifier.width(132.dp))
        Text(value, style = Niva.type.body, color = Niva.colors.text, modifier = Modifier.weight(1f))
    }
}

/** Hides system bars while the viewer chrome is hidden. */
@Composable
private fun ImmersiveMode(hide: Boolean) {
    val activity = LocalContext.current as? Activity ?: return
    DisposableEffect(hide) {
        val ctrl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        val lightStatus = ctrl.isAppearanceLightStatusBars
        val lightNav = ctrl.isAppearanceLightNavigationBars
        ctrl.isAppearanceLightStatusBars = false
        ctrl.isAppearanceLightNavigationBars = false
        ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hide) ctrl.hide(WindowInsetsCompat.Type.systemBars()) else ctrl.show(WindowInsetsCompat.Type.systemBars())
        onDispose {
            ctrl.show(WindowInsetsCompat.Type.systemBars())
            ctrl.isAppearanceLightStatusBars = lightStatus
            ctrl.isAppearanceLightNavigationBars = lightNav
        }
    }
}
