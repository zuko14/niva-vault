package app.niva.vault.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.niva.vault.data.MediaEntity
import app.niva.vault.data.MediaKind
import app.niva.vault.storage.FileTypes
import app.niva.vault.ui.formatBytes
import app.niva.vault.ui.formatDate
import app.niva.vault.ui.formatDuration
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space

/** Icon and accent colour for a non-visual item, chosen from the Niva palette. */
data class FileVisual(val icon: ImageVector, val tint: Color)

@Composable
fun fileVisual(item: MediaEntity): FileVisual {
    val c = Niva.colors
    val ext = item.extension
    return when {
        item.kind == MediaKind.AUDIO -> FileVisual(Icons.Outlined.GraphicEq, c.brass)
        FileTypes.isPdf(item) -> FileVisual(Icons.Outlined.PictureAsPdf, c.danger)
        ext in setOf("xls", "xlsx", "ods", "csv", "tsv") -> FileVisual(Icons.Outlined.TableChart, c.success)
        ext in setOf("ppt", "pptx", "odp") -> FileVisual(Icons.Outlined.Slideshow, c.warning)
        ext == "epub" -> FileVisual(Icons.AutoMirrored.Outlined.MenuBook, c.brass)
        ext in setOf("zip", "7z", "rar", "tar", "gz") -> FileVisual(Icons.Outlined.FolderZip, c.textSecondary)
        item.kind == MediaKind.DOCUMENT -> FileVisual(Icons.Outlined.Description, c.text)
        else -> FileVisual(Icons.Outlined.InsertDriveFile, c.textSecondary)
    }
}

/** Typographic tile for items without a picture: a tinted field, the type icon and its extension. */
@Composable
fun FileTypeArt(item: MediaEntity, modifier: Modifier = Modifier, iconSize: Dp = 26.dp, showLabel: Boolean = true) {
    val v = fileVisual(item)
    Box(modifier.background(v.tint.copy(alpha = if (Niva.colors.isDark) 0.13f else 0.10f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(v.icon, null, tint = v.tint, modifier = Modifier.size(iconSize))
            if (showLabel) {
                val label = item.extension.uppercase().ifEmpty { FileTypes.label(item).uppercase() }
                Spacer(Modifier.size(4.dp))
                Text(label, style = Niva.type.overline, color = v.tint.copy(alpha = 0.85f), maxLines = 1)
            }
        }
    }
}

/** Second line under a file's name: type, length or size, and date added. */
fun fileSubtitle(item: MediaEntity): String = buildList {
    add(FileTypes.label(item))
    if (item.kind == MediaKind.AUDIO && item.durationMs > 0) add(formatDuration(item.durationMs))
    add(formatBytes(item.sizeBytes))
    add(formatDate(item.importedAt))
}.joinToString(" · ")

/** A row in the Files list: picture or type tile, name, details, favourite and selection state. */
@Composable
fun FileRow(
    item: MediaEntity,
    selected: Boolean,
    selectionMode: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bmp = if (item.hasThumbnail) rememberThumbnail(item) else null
    Row(
        modifier
            .fillMaxWidth()
            .clip(Shapes.medium)
            .background(if (selected) Niva.colors.brass.copy(alpha = 0.12f) else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = Space.s, vertical = Space.xs)
            .semantics { contentDescription = "${item.displayName}, ${fileSubtitle(item)}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(Shapes.small).background(Niva.colors.raised)) {
            if (bmp != null) {
                Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                FileTypeArt(item, Modifier.fillMaxSize(), iconSize = 22.dp, showLabel = false)
            }
        }
        Spacer(Modifier.width(Space.m))
        Column(Modifier.weight(1f)) {
            Text(
                FileTypes.baseName(item.displayName), style = Niva.type.bodyStrong, color = Niva.colors.text,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(fileSubtitle(item), style = Niva.type.caption, color = Niva.colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Space.xs))
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            AnimatedVisibility(selectionMode, enter = fadeIn() + scaleIn(initialScale = 0.6f), exit = fadeOut() + scaleOut(targetScale = 0.6f)) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(if (selected) Niva.colors.brass else Color.Transparent)
                        .border(1.5.dp, if (selected) Niva.colors.brass else Niva.colors.textTertiary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Icon(Icons.Filled.Check, "Selected", tint = Niva.colors.onBrass, modifier = Modifier.size(15.dp))
                }
            }
            if (!selectionMode && item.favorite) {
                Icon(Icons.Filled.Favorite, "Favourite", tint = Niva.colors.brass, modifier = Modifier.size(16.dp))
            }
        }
    }
}
