package app.niva.vault.ui.files

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.navigation.NavController
import app.niva.crypto.FileKeys
import app.niva.crypto.Secure
import app.niva.vault.data.MediaEntity
import app.niva.vault.media.EncryptedFileDataSource
import app.niva.vault.session.LocalSession
import app.niva.vault.session.VaultSession
import app.niva.vault.storage.FileTypes
import app.niva.vault.ui.LocalViewerQueue
import app.niva.vault.ui.components.FileTypeArt
import app.niva.vault.ui.components.IconAction
import app.niva.vault.ui.components.rememberThumbnail
import app.niva.vault.ui.formatBytes
import app.niva.vault.ui.formatDuration
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import app.niva.vault.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/**
 * Plays encrypted audio by decrypting on the fly, in memory, through the same data source as video.
 * The player lives only while this screen is open; it stops and its key is wiped when you leave or Niva locks.
 */
@Composable
fun AudioPlayerScreen(nav: NavController) {
    val session = LocalSession.current ?: return
    val queue = LocalViewerQueue.current
    val ids = queue.ids
    val items by produceState<List<MediaEntity>?>(null, ids) {
        val byId = session.repo.getAll(ids).associateBy { it.id }
        value = ids.mapNotNull { byId[it] }.filter { it.isAudio && it.trashedAt == null }
    }
    val list = items ?: return
    if (list.isEmpty()) { LaunchedEffect(Unit) { nav.popBackStack() }; return }
    var index by remember { mutableIntStateOf(queue.start.coerceIn(0, list.lastIndex)) }
    val current = list[index.coerceIn(0, list.lastIndex)]
    AudioPlayer(session, nav, list, current, index, onIndex = { index = it.coerceIn(0, list.lastIndex) })
}

@Composable
private fun AudioPlayer(
    session: VaultSession,
    nav: NavController,
    list: List<MediaEntity>,
    item: MediaEntity,
    index: Int,
    onIndex: (Int) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val live by session.repo.item(item.id).collectAsStateWithLifecycle(item)
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember(item.id) { mutableLongStateOf(item.durationMs.coerceAtLeast(1)) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var speedIndex by remember { mutableIntStateOf(1) }
    var error by remember(item.id) { mutableStateOf<String?>(null) }

    DisposableEffect(item.id) {
        val fileKey = session.fileKey(item)
        val contentKey = FileKeys.contentKey(fileKey)
        Secure.wipe(fileKey)
        val factory = EncryptedFileDataSource.Factory(session.objects.content(item.id), contentKey)
        Secure.wipe(contentKey)
        val exo = ExoPlayer.Builder(context).build().apply {
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            setHandleAudioBecomingNoisy(true)
            setMediaSource(ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri("niva://audio/${item.id}")))
            val resume = item.playbackPositionMs
            if (resume > 3_000 && (item.durationMs == 0L || resume < item.durationMs - 3_000)) seekTo(resume)
            playbackParameters = PlaybackParameters(SPEEDS[speedIndex])
            prepare()
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) duration = this@apply.duration.coerceAtLeast(1)
                    if (state == Player.STATE_ENDED) {
                        scope.launch { runCatching { session.repo.savePlayback(item.id, 0) } }
                        if (index < list.lastIndex) onIndex(index + 1)
                    }
                }
                override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                    error = "This audio format can't be played on this phone. You can still export it from Files."
                }
            })
        }
        player = exo
        onDispose {
            val pos = exo.currentPosition
            val ended = exo.playbackState == Player.STATE_ENDED
            scope.launch { runCatching { session.repo.savePlayback(item.id, if (ended) 0 else pos) } }
            exo.release()
            factory.wipe()
            player = null
            playing = false
        }
    }

    LaunchedEffect(player, scrubbing) {
        val p = player ?: return@LaunchedEffect
        while (true) {
            if (!scrubbing) position = p.currentPosition
            delay(250)
        }
    }

    val p = player
    Column(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Niva.colors.brass.copy(alpha = 0.10f), Niva.colors.background, Niva.colors.background)))
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Outlined.KeyboardArrowDown, "Close player", { nav.popBackStack() })
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("NOW PLAYING", style = Niva.type.overline, color = Niva.colors.textTertiary)
                if (list.size > 1) Text("${index + 1} of ${list.size}", style = Niva.type.caption, color = Niva.colors.textSecondary)
            }
            val fav = live?.favorite == true
            IconAction(
                if (fav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                if (fav) "Remove from favourites" else "Add to favourites",
                { scope.launch { session.repo.setFavorite(listOf(item.id), !fav) } },
                tint = if (fav) Niva.colors.brass else Niva.colors.text,
            )
        }

        Spacer(Modifier.height(Space.l))
        AnimatedContent(item.id, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "art") { _ ->
            Cover(item, Modifier.padding(horizontal = 40.dp).widthIn(max = 360.dp).fillMaxWidth().aspectRatio(1f))
        }
        Spacer(Modifier.height(Space.xl))

        Text(
            FileTypes.baseName(live?.displayName ?: item.displayName), style = Niva.type.title, color = Niva.colors.text,
            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = Space.xl),
        )
        Spacer(Modifier.height(Space.xxs))
        Text("${FileTypes.label(item)} · ${formatBytes(item.sizeBytes)}", style = Niva.type.caption, color = Niva.colors.textSecondary)

        Spacer(Modifier.height(Space.l))
        Column(Modifier.padding(horizontal = Space.xl).widthIn(max = 480.dp)) {
            Slider(
                value = if (scrubbing) scrubValue else (position.toFloat() / duration).coerceIn(0f, 1f),
                onValueChange = { scrubbing = true; scrubValue = it },
                onValueChangeFinished = { p?.seekTo((scrubValue * duration).toLong()); position = (scrubValue * duration).toLong(); scrubbing = false },
                enabled = p != null && error == null,
                colors = SliderDefaults.colors(thumbColor = Niva.colors.brass, activeTrackColor = Niva.colors.brass, inactiveTrackColor = Niva.colors.line),
                modifier = Modifier.semantics { contentDescription = "Playback position" },
            )
            Row {
                val shown = if (scrubbing) (scrubValue * duration).toLong() else position
                Text(formatDuration(shown), style = Niva.type.caption, color = Niva.colors.textSecondary)
                Spacer(Modifier.weight(1f))
                // Until the player knows the length (or for files without one), show no countdown.
                Text(if (duration > 1_000) "-" + formatDuration((duration - shown).coerceAtLeast(0)) else "--:--", style = Niva.type.caption, color = Niva.colors.textSecondary)
            }
        }

        Spacer(Modifier.height(Space.m))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Filled.SkipPrevious, "Previous", {
                val pl = p
                if (pl != null && pl.currentPosition > 3_000) pl.seekTo(0) else if (index > 0) onIndex(index - 1) else pl?.seekTo(0)
            }, size = 52.dp)
            IconAction(Icons.Outlined.Replay10, "Back 10 seconds", { p?.let { it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) } }, size = 52.dp)
            Box(
                Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(Niva.colors.brass)
                    .clickable(enabled = p != null && error == null) {
                        p?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_ENDED) it.seekTo(0); it.play() } }
                    }
                    .semantics { contentDescription = if (playing) "Pause" else "Play" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Niva.colors.onBrass, modifier = Modifier.size(36.dp))
            }
            IconAction(Icons.Outlined.Forward10, "Forward 10 seconds", { p?.let { it.seekTo((it.currentPosition + 10_000).coerceAtMost(duration)) } }, size = 52.dp)
            IconAction(Icons.Filled.SkipNext, "Next", { if (index < list.lastIndex) onIndex(index + 1) }, size = 52.dp, enabled = index < list.lastIndex)
        }

        Spacer(Modifier.height(Space.m))
        Text(
            "${SPEEDS[speedIndex].let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }}× speed",
            style = Niva.type.label, color = Niva.colors.text,
            modifier = Modifier
                .clip(Shapes.pill)
                .clickable {
                    speedIndex = (speedIndex + 1) % SPEEDS.size
                    p?.playbackParameters = PlaybackParameters(SPEEDS[speedIndex])
                }
                .background(Niva.colors.raised)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        )

        error?.let {
            Spacer(Modifier.height(Space.m))
            Text(it, style = Niva.type.body, color = Niva.colors.warning, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = Space.xl))
        }

        if (list.size > 1) {
            Spacer(Modifier.height(Space.xl))
            Column(Modifier.fillMaxWidth().padding(horizontal = Space.page)) {
                Text("Queue", style = Niva.type.headline, color = Niva.colors.text)
                Spacer(Modifier.height(Space.xs))
                list.forEachIndexed { i, m ->
                    QueueRow(m, current = i == index) { onIndex(i) }
                }
            }
        }

        Spacer(Modifier.height(Space.l))
        Text(
            "Decrypted in memory only. Playback stops when Niva locks.",
            style = Niva.type.caption, color = Niva.colors.textTertiary, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = Space.xl),
        )
        Spacer(Modifier.height(Space.l))
    }
}

@Composable
private fun Cover(item: MediaEntity, modifier: Modifier) {
    val bmp = if (item.hasThumbnail) rememberThumbnail(item) else null
    Box(modifier.clip(Shapes.large).background(Niva.colors.raised)) {
        if (bmp != null) {
            Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            FileTypeArt(item, Modifier.fillMaxSize(), iconSize = 72.dp, showLabel = false)
        }
    }
}

@Composable
private fun QueueRow(item: MediaEntity, current: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Shapes.medium)
            .background(if (current) Niva.colors.brass.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = Space.s, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (current) Icons.Outlined.GraphicEq else Icons.Filled.PlayArrow, null,
            tint = if (current) Niva.colors.brass else Niva.colors.textTertiary, modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(Space.s))
        Text(
            FileTypes.baseName(item.displayName), style = if (current) Niva.type.bodyStrong else Niva.type.body,
            color = if (current) Niva.colors.brass else Niva.colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (item.durationMs > 0) Text(formatDuration(item.durationMs), style = Niva.type.caption, color = Niva.colors.textTertiary)
    }
}
