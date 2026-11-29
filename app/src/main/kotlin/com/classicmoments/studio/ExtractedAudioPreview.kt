package com.classicmoments.studio

import android.media.AudioManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.io.File

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun ExtractedAudioPreview(file: File, enabled: Boolean) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val manager = context.getSystemService(android.content.Context.AUDIO_SERVICE) as AudioManager
    var playing by remember(file.path) { mutableStateOf(false) }
    var failed by remember(file.path) { mutableStateOf(false) }
    var status by remember(file.path) { mutableStateOf("Ready to listen") }
    var elapsed by remember(file.path) { mutableLongStateOf(0) }
    var muted by remember { mutableStateOf(false) }
    val player = remember(file.path) { ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
        setHandleAudioBecomingNoisy(true)
        volume = 1f
    } }
    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                status = when (state) {
                    Player.STATE_BUFFERING -> "Loading extracted audio"
                    Player.STATE_ENDED -> "Audio playback complete"
                    Player.STATE_READY -> "Audio ready"
                    else -> "Audio paused"
                }
            }
            override fun onPlayerError(error: PlaybackException) { failed = true; status = "Audio preview failed. Tap Retry audio preview." }
        }
        player.addListener(listener)
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) player.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); player.removeListener(listener); player.release() }
    }
    // Prepare only after listeners are attached, so early decoder errors are reported too.
    LaunchedEffect(player) { player.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(file))); player.prepare() }
    LaunchedEffect(enabled, player) { if (!enabled) player.pause() }
    LaunchedEffect(player) {
        while (true) {
            elapsed = player.currentPosition.coerceAtLeast(0) / 1000
            muted = manager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
            delay(500)
        }
    }
    TextButton(enabled = enabled && !failed, onClick = {
        if (playing) player.pause() else { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); player.play() }
    }) { Text(if (playing) "Pause extracted audio" else "Listen to extracted audio") }
    Text(if (playing) "Playing extracted audio: ${elapsed}s" else status, style = MaterialTheme.typography.bodySmall)
    if (muted) Text("Phone media volume is muted. Raise media volume to listen.")
    else Text("If sound is quiet, check media volume and the connected speaker or Bluetooth device.", style = MaterialTheme.typography.bodySmall)
    if (failed) TextButton(enabled = enabled, onClick = { failed = false; player.seekTo(0); player.prepare(); player.play() }) { Text("Retry audio preview") }
}
