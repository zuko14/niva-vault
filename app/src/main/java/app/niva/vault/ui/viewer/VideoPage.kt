package app.niva.vault.ui.viewer

import android.view.SurfaceView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Replay10
import androidx.compose.material.icons.outlined.Forward10
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import app.niva.crypto.FileKeys
import app.niva.crypto.Secure
import app.niva.vault.data.MediaEntity
import app.niva.vault.media.EncryptedFileDataSource
import app.niva.vault.session.VaultSession
import app.niva.vault.ui.formatDuration
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.theme.Shapes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val SPEEDS = listOf(0.5f, 1f, 1.25f, 1.5f, 2f)

/**
 * Plays an encrypted video by decrypting on the fly in memory. The player exists only while this page
 * is the current one, and is released (with its key wiped) when you swipe away or the vault locks.
 */
@Composable
fun VideoPage(
    session: VaultSession,
    item: MediaEntity,
    active: Boolean,
    chromeVisible: Boolean,
    onTap: () -> Unit,
    placeholder: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var playing by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(item.durationMs) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubValue by remember { mutableFloatStateOf(0f) }
    var speedIndex by remember { mutableStateOf(1) }
    var muted by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    DisposableEffect(item.id, active) {
        if (!active) return@DisposableEffect onDispose { }
        val fileKey = session.fileKey(item)
        val contentKey = FileKeys.contentKey(fileKey)
        Secure.wipe(fileKey)
        val factory = EncryptedFileDataSource.Factory(session.objects.content(item.id), contentKey)
        Secure.wipe(contentKey)
        val exo = ExoPlayer.Builder(context).build().apply {
            val source = ProgressiveMediaSource.Factory(factory).createMediaSource(MediaItem.fromUri("niva://media/${item.id}"))
            setMediaSource(source)
            val resume = item.playbackPositionMs
            if (resume > 3_000 && (item.durationMs == 0L || resume < item.durationMs - 3_000)) seekTo(resume)
            prepare()
            playWhenReady = true
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) { ready = true; duration = this@apply.duration.coerceAtLeast(1) }
                    if (state == Player.STATE_ENDED) scope.launch { session.repo.savePlayback(item.id, 0) }
                }
                override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                    error = "This video can't be played on this phone."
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
            ready = false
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

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (!ready) placeholder()
        val p = player
        if (p != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        (videoSurfaceView as? SurfaceView)?.setSecure(true)
                        this.player = p
                    }
                },
                update = { it.player = p },
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Tap layer
        Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onTap))

        if (error != null) {
            Text(error!!, style = Niva.type.body, color = Color.White, modifier = Modifier.align(Alignment.Center).padding(32.dp))
        }

        AnimatedVisibility(chromeVisible && p != null && error == null, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                RoundControl(Icons.Outlined.Replay10, "Back 10 seconds", 52) { p?.let { it.seekTo((it.currentPosition - 10_000).coerceAtLeast(0)) } }
                RoundControl(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", 72) {
                    p?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_ENDED) it.seekTo(0); it.play() } }
                }
                RoundControl(Icons.Outlined.Forward10, "Forward 10 seconds", 52) { p?.let { it.seekTo((it.currentPosition + 10_000).coerceAtMost(duration)) } }
            }
        }

        AnimatedVisibility(chromeVisible && p != null, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Slider(
                    value = if (scrubbing) scrubValue else (position.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f),
                    onValueChange = { scrubbing = true; scrubValue = it },
                    onValueChangeFinished = { p?.seekTo((scrubValue * duration).toLong()); position = (scrubValue * duration).toLong(); scrubbing = false },
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Niva.colors.brass, inactiveTrackColor = Color.White.copy(alpha = 0.25f)),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val shown = if (scrubbing) (scrubValue * duration).toLong() else position
                    Text("${formatDuration(shown)} / ${formatDuration(duration)}", style = Niva.type.caption, color = Color.White.copy(alpha = 0.85f))
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${SPEEDS[speedIndex].let { if (it % 1f == 0f) it.toInt().toString() else it.toString() }}×",
                        style = Niva.type.label, color = Color.White,
                        modifier = Modifier.clip(Shapes.pill).clickable {
                            speedIndex = (speedIndex + 1) % SPEEDS.size
                            p?.playbackParameters = PlaybackParameters(SPEEDS[speedIndex])
                        }.background(Color.White.copy(alpha = 0.14f)).padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    RoundControl(if (muted) Icons.AutoMirrored.Outlined.VolumeOff else Icons.AutoMirrored.Outlined.VolumeUp, if (muted) "Unmute" else "Mute", 40) {
                        muted = !muted; p?.volume = if (muted) 0f else 1f
                    }
                }
                Spacer(Modifier.size(4.dp))
            }
        }
    }
}

@Composable
private fun RoundControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, sizeDp: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.35f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, label, tint = Color.White, modifier = Modifier.size((sizeDp * 0.46f).dp))
    }
}
