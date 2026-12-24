package app.niva.vault.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.niva.vault.storage.ImportEngine
import app.niva.vault.ui.formatCount
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space

enum class NavTab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Library("Library", Icons.Outlined.PhotoLibrary, Icons.Filled.PhotoLibrary),
    Files("Files", Icons.Outlined.Folder, Icons.Filled.Folder),
    Albums("Albums", Icons.Outlined.Collections, Icons.Filled.Collections),
    Privacy("Privacy", Icons.Outlined.Shield, Icons.Filled.Shield),
}

/** Floating pill navigation. The selected tab expands to show its label. */
@Composable
fun FloatingNavBar(selected: NavTab, onSelect: (NavTab) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .shadow(18.dp, Shapes.pill, ambientColor = Niva.colors.scrim, spotColor = Niva.colors.scrim)
            .clip(Shapes.pill)
            .background(Niva.colors.raised)
            .border(1.dp, Niva.colors.line.copy(alpha = 0.7f), Shapes.pill)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavTab.entries.forEach { tab ->
            val isSel = tab == selected
            val bg by animateColorAsState(if (isSel) Niva.colors.text else Niva.colors.raised, Motion.standard(), label = "tabbg")
            val fg by animateColorAsState(if (isSel) Niva.colors.background else Niva.colors.textSecondary, Motion.standard(), label = "tabfg")
            val source = remember { MutableInteractionSource() }
            Row(
                Modifier
                    .height(48.dp)
                    .pressScale(source, 0.94f)
                    .clip(Shapes.pill)
                    .background(bg)
                    .clickable(source, null, role = Role.Tab) { onSelect(tab) }
                    .semantics { this.selected = isSel; contentDescription = tab.label }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (isSel) tab.selectedIcon else tab.icon, null, tint = fg, modifier = Modifier.size(22.dp))
                AnimatedVisibility(isSel, enter = expandHorizontally(Motion.enter()) + fadeIn(), exit = shrinkHorizontally(Motion.exit()) + fadeOut()) {
                    Row {
                        Spacer(Modifier.width(8.dp))
                        Text(tab.label, style = Niva.type.label, color = fg)
                    }
                }
            }
        }
    }
}

/** Compact floating card showing import progress, and a clear summary when it finishes. */
@Composable
fun ImportProgressCard(importer: ImportEngine, modifier: Modifier = Modifier) {
    val p by importer.progress.collectAsStateWithLifecycle()
    AnimatedVisibility(p != null, modifier = modifier, enter = fadeIn(Motion.enter()) + expandHorizontally(), exit = fadeOut(Motion.exit())) {
        val prog = p ?: return@AnimatedVisibility
        Column(
            Modifier
                .padding(horizontal = Space.page)
                .padding(bottom = Space.s)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .shadow(14.dp, Shapes.large, ambientColor = Niva.colors.scrim, spotColor = Niva.colors.scrim)
                .clip(Shapes.large)
                .background(Niva.colors.raised)
                .border(1.dp, Niva.colors.line.copy(alpha = 0.7f), Shapes.large)
                .padding(Space.m),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    !prog.finished -> Aperture(size = 22.dp, openness = 0.2f + 0.6f * prog.fraction, rotation = prog.fraction * 120f, ring = false)
                    prog.failed > 0 || prog.stoppedForSpace -> Icon(Icons.Outlined.ErrorOutline, null, tint = Niva.colors.warning, modifier = Modifier.size(22.dp))
                    else -> Icon(Icons.Outlined.CheckCircle, null, tint = Niva.colors.success, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(Space.s))
                Column(Modifier.weight(1f)) {
                    val title = when {
                        !prog.finished -> "Encrypting ${prog.processed + 1} of ${prog.total}"
                        prog.stoppedForSpace -> "Stopped: phone storage is full"
                        else -> "${formatCount(prog.imported, "item")} added to your vault"
                    }
                    Text(title, style = Niva.type.bodyStrong, color = Niva.colors.text)
                    val sub = if (!prog.finished) {
                        prog.currentName ?: "Preparing…"
                    } else buildList {
                        if (prog.duplicates > 0) add("${prog.duplicates} already here")
                        if (prog.failed > 0) add("${prog.failed} couldn't be read")
                        add("originals are untouched")
                    }.joinToString(" · ")
                    Text(sub, style = Niva.type.caption, color = Niva.colors.textSecondary, maxLines = 2)
                }
                if (prog.finished) {
                    IconAction(Icons.Outlined.Close, "Dismiss", { importer.dismiss() }, tint = Niva.colors.textSecondary, size = 36.dp)
                } else {
                    QuietButton("Stop", { importer.cancel() })
                }
            }
            if (!prog.finished) {
                Spacer(Modifier.height(Space.s))
                ProgressLine(prog.fraction)
            }
        }
    }
}

