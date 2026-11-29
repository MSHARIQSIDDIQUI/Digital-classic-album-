package com.classicmoments.studio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.classicmoments.albums.AlbumMedia
import java.io.File

@Composable
fun MediaViewer(media: AlbumMedia, file: File?, enabled: Boolean, isCover: Boolean,
    onClose: () -> Unit, onCover: () -> Unit, onRemove: () -> Unit, onEdit: () -> Unit = {}, onTrim: () -> Unit = {},
    onAudio: () -> Unit = {}, onExtractAudio: () -> Unit = {},
    mediaItems: List<AlbumMedia> = listOf(media), mediaFile: (AlbumMedia) -> File? = { file },
    onSelect: (AlbumMedia) -> Unit = {}, onHome: () -> Unit = onClose, onBackground: () -> Unit = {}, onCreative: () -> Unit = {}) {
    FullscreenMediaViewer(media, file, enabled, isCover, onClose, onCover, onRemove, onEdit,
        onTrim, onAudio, onExtractAudio, mediaItems, mediaFile, onSelect, onHome, onBackground, onCreative)
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VideoPlayer(file: File, modifier: Modifier, showControls: Boolean = true, fillScreen: Boolean = false,
    overlayNavigation: Boolean = false, autoPlay: Boolean = false, onEnded: () -> Unit = {}, onFailure: () -> Unit = {},
    onManualPlay: () -> Unit = {}, playerFactory: (android.content.Context) -> ExoPlayer = { ExoPlayer.Builder(it).build() }) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var error by remember(file.path) { mutableStateOf<String?>(null) }
    var playing by remember(file.path) { mutableStateOf(false) }
    var playRequested by remember(file.path) { mutableStateOf(false) }
    var state by remember(file.path) { mutableIntStateOf(Player.STATE_IDLE) }
    var suppression by remember(file.path) { mutableIntStateOf(Player.PLAYBACK_SUPPRESSION_REASON_NONE) }
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val completed by rememberUpdatedState(onEnded)
    val failed by rememberUpdatedState(onFailure)
    val manualPlay by rememberUpdatedState(onManualPlay)
    val player = remember(file.path) {
        playerFactory(context).apply {
            setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
        }
    }
    var wasAutoPlaying by remember(file.path) { mutableStateOf(false) }
    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) { playRequested = playWhenReady }
            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) { suppression = playbackSuppressionReason }
            override fun onPlaybackStateChanged(playbackState: Int) {
                state = playbackState
                if (playbackState == Player.STATE_ENDED) completed()
            }
            override fun onPlayerError(playbackError: PlaybackException) {
                error = "This video cannot be played on this device. Its original copy has been kept."
                failed()
            }
        }
        player.addListener(listener)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> foreground = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> { foreground = false; player.pause() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); player.removeListener(listener); player.release() }
    }
    // Attach listeners before preparation, including fast local-file decoder failures.
    LaunchedEffect(player) { player.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file))); player.prepare() }
    LaunchedEffect(player, autoPlay, error, foreground) {
        if (!foreground) { player.pause(); return@LaunchedEffect }
        if (autoPlay && error != null) { failed(); return@LaunchedEffect }
        if (autoPlay) {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            player.play()
        } else if (wasAutoPlaying) player.pause()
        wasAutoPlaying = autoPlay
    }
    Box(modifier.testTag("video-player")) {
        AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = showControls } },
            modifier = Modifier.fillMaxSize(), update = {
                it.useController = showControls
                it.resizeMode = if (fillScreen) androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    else androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                it.findViewById<android.view.View>(androidx.media3.ui.R.id.exo_controller)?.setPadding(0, 0, 0,
                    if (overlayNavigation) (80 * it.resources.displayMetrics.density).toInt() else 0)
            }, onRelease = { it.player = null })
        if (error == null && !playing && (!playRequested || state == Player.STATE_ENDED || suppression != Player.PLAYBACK_SUPPRESSION_REASON_NONE)) {
            val label = if (state == Player.STATE_ENDED) "Replay video" else "Play video"
            Button(enabled = foreground && file.isFile, modifier = Modifier.align(Alignment.Center)
                .testTag("video-play-button").semantics { contentDescription = label },
                colors = ButtonDefaults.buttonColors(containerColor = Color.Black.copy(alpha = 0.78f), contentColor = Color.White),
                shape = RoundedCornerShape(24.dp), contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
                onClick = {
                    if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
                    player.play()
                    manualPlay()
                }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("\u25B6", fontSize = 32.sp)
                    Text(label, style = MaterialTheme.typography.labelLarge)
                }
            }
        } else if (error == null && !playing && playRequested && state == Player.STATE_BUFFERING) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp).semantics { contentDescription = "Loading video" })
        }
        if (showControls) {
            val status = when {
                error != null -> "Playback unavailable"
                playing -> "Playing video"
                state == Player.STATE_ENDED -> "Playback complete"
                state == Player.STATE_BUFFERING -> "Loading video..."
                else -> "Ready to play"
            }
            Column(Modifier.align(Alignment.BottomStart).padding(bottom = 80.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))) {
                Text(status, style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}
