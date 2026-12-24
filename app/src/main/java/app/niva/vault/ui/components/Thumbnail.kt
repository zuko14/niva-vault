package app.niva.vault.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import app.niva.vault.data.MediaEntity
import app.niva.vault.session.LocalSession
import app.niva.vault.ui.formatDuration
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva

/** Loads and decrypts a thumbnail off the main thread, from the in-memory cache when possible. */
@Composable
fun rememberThumbnail(item: MediaEntity): ImageBitmap? {
    val session = LocalSession.current
    val cached = session?.thumbnails?.peek(item.id)
    val state by produceState(initialValue = cached, item.id, session) {
        if (value == null && session != null) value = session.thumbnails.load(item)
    }
    return state
}

@Composable
fun MediaThumbnail(
    item: MediaEntity,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(0.dp),
) {
    val bmp = rememberThumbnail(item)
    val alpha by animateFloatAsState(if (bmp != null) 1f else 0f, Motion.enter(Motion.MEDIUM), label = "thumb")
    val inset by animateFloatAsState(if (selected) 0.86f else 1f, Motion.settle, label = "sel")
    Box(
        modifier
            .aspectRatio(1f)
            .background(Niva.colors.surface)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { scaleX = inset; scaleY = inset }
                .clip(if (selected) RoundedCornerShape(10.dp) else shape)
                .background(Niva.colors.raised)
        ) {
            if (bmp != null) {
                Image(bmp, null, Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }, contentScale = ContentScale.Crop)
            } else if (item.isFile && !item.hasThumbnail) {
                FileTypeArt(item, Modifier.fillMaxSize(), showLabel = !(item.isAudio && item.durationMs > 0))
            } else if (!item.hasThumbnail) {
                Icon(Icons.Outlined.BrokenImage, null, tint = Niva.colors.textTertiary, modifier = Modifier.align(Alignment.Center).size(22.dp))
            }
            if (item.isFile && item.hasThumbnail) {
                // Cover art or a document's first page: keep the type visible.
                Box(Modifier.align(Alignment.BottomStart).fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f))))
                Row(Modifier.align(Alignment.BottomStart).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(fileVisual(item).icon, null, tint = Color.White, modifier = Modifier.size(13.dp))
                    Spacer(Modifier.width(3.dp))
                    val label = if (item.isAudio && item.durationMs > 0) formatDuration(item.durationMs) else app.niva.vault.storage.FileTypes.label(item)
                    Text(label, style = Niva.type.caption.copy(fontSize = Niva.type.overline.fontSize), color = Color.White, maxLines = 1)
                }
            } else if (item.isAudio && item.durationMs > 0) {
                Text(
                    formatDuration(item.durationMs), style = Niva.type.caption.copy(fontSize = Niva.type.overline.fontSize),
                    color = Niva.colors.textSecondary, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
                )
            }
            if (item.isVideo) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxSize()
                        .background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f)))
                )
                Row(Modifier.align(Alignment.BottomStart).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(2.dp))
                    Text(formatDuration(item.durationMs), style = Niva.type.caption.copy(fontSize = Niva.type.overline.fontSize), color = Color.White)
                }
            }
            if (item.favorite && !selectionMode) {
                Icon(
                    Icons.Filled.Favorite, "Favourite", tint = Color.White,
                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(14.dp),
                )
            }
        }
        AnimatedVisibility(selectionMode, Modifier.align(Alignment.TopStart).padding(8.dp), enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut() + scaleOut(targetScale = 0.6f)) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) Niva.colors.brass else Color.Black.copy(alpha = 0.25f))
                    .border(1.5.dp, if (selected) Niva.colors.brass else Color.White.copy(alpha = 0.9f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(Icons.Filled.Check, "Selected", tint = Niva.colors.onBrass, modifier = Modifier.size(15.dp))
            }
        }
    }
}
