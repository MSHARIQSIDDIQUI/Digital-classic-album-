package com.classicmoments.studio

import android.content.Context
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import java.io.File

/** No service: music is owned by the visible album player and released on exit. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun AlbumMusicControls(file: File?, allowed: Boolean,
    volumePercent: Int = 35, closing: Boolean = false, showControls: Boolean = true,
    playerFactory: (Context) -> ExoPlayer = { ExoPlayer.Builder(it).build() }) {
    if (file == null || !file.isFile) {
        if (showControls) Text("Album music copy is missing. Replace it from the album screen.")
        return
    }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var enabled by rememberSaveable(file.path) { mutableStateOf(false) }
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var failed by remember(file.path) { mutableStateOf(false) }
    var playing by remember(file.path) { mutableStateOf(false) }
    var fading by remember(file.path) { mutableStateOf(false) }
    val player = remember(file.path) {
        playerFactory(context).apply {
            setAudioAttributes(AudioAttributes.DEFAULT, true)
            setHandleAudioBecomingNoisy(true)
            repeatMode = Player.REPEAT_MODE_ONE
            volume = volumePercent.coerceIn(0, 100) / 100f
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
                override fun onPlayerError(error: PlaybackException) { failed = true }
            })
            prepare()
        }
    }
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> foreground = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> { foreground = false; player.pause() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); player.release() }
    }
    LaunchedEffect(player, enabled, foreground, allowed, failed, volumePercent, closing) {
        val savedVolume = volumePercent.coerceIn(0, 100) / 100f
        fading = false
        if (!enabled || !foreground || !allowed || failed || savedVolume == 0f) {
            player.pause()
            player.volume = savedVolume
        } else if (closing) {
            // A restored ending never starts a new player solely to fade it out.
            if (player.playWhenReady && player.volume > 0f) {
                fading = true
                try {
                    Animatable(player.volume).animateTo(0f, tween(1000, easing = LinearEasing)) {
                        player.volume = value
                    }
                    player.pause()
                } finally { fading = false }
            } else { player.pause(); player.volume = 0f }
        } else {
            player.volume = savedVolume
            player.playWhenReady = true
        }
    }
    if (showControls) {
    Text(when {
        failed -> "Music playback unavailable. Replace the audio from the album screen."
        !enabled -> "Music is off"
        fading -> "Fading album music"
        closing -> "Music paused for ending"
        !allowed -> "Music paused for video or ending"
        volumePercent == 0 -> "Music volume is 0%"
        playing -> "Playing album music"
        else -> "Music paused or loading"
    }, style = MaterialTheme.typography.bodySmall)
    Row {
        TextButton(onClick = { enabled = !enabled }, enabled = !failed) {
            Text(if (enabled) "Mute music" else "Play music")
        }
    }
    }
}
