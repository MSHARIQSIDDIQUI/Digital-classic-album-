package com.classicmoments.studio

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.classicmoments.albums.VideoStudioEdit
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VideoAudioPreview(video: File?, audio: File?, studio: VideoStudioEdit, videoDuration: Long?,
    audioDuration: Long?, enabled: Boolean, modifier: Modifier) {
    val edit = studio.audio
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val videoPlayer = remember(video?.path) { ExoPlayer.Builder(context).build().apply {
        volume = 0f // Never play the original audio in replacement preview.
        setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, false)
        setHandleAudioBecomingNoisy(true)
    } }
    val audioPlayer = remember(video?.path) { ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
        setHandleAudioBecomingNoisy(true)
    } }
    var playing by remember { mutableStateOf(false) }
    var failure by remember(audio?.path) { mutableStateOf<String?>(null) }
    val onFailure by rememberUpdatedState<(String) -> Unit>({ failure = it })
    LaunchedEffect(video?.path, audio?.path, enabled, studio.captions) {
        videoPlayer.pause(); audioPlayer.pause(); failure = null
        videoPlayer.setVideoEffects(VideoCaptionOverlay.effects(studio.captions))
        videoPlayer.volume = if (edit == null) 1f else 0f
        videoPlayer.setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, edit == null)
        if (!enabled) { videoPlayer.stop(); audioPlayer.stop() }
        else {
            video?.takeIf { it.isFile }?.let { videoPlayer.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(it))); videoPlayer.prepare() }
            audio?.takeIf { it.isFile }?.let { audioPlayer.setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(it))); audioPlayer.prepare() }
        }
    }
    LaunchedEffect(videoPlayer, audioPlayer, audio?.path, edit, audioDuration, videoDuration, enabled) {
        while (true) {
            if (enabled && edit != null && audioDuration != null && audioDuration > 0 && videoPlayer.isPlaying) {
                val videoPosition = videoPlayer.currentPosition.coerceAtLeast(0)
                val audibleEnd = if (edit.loopShortAudio) videoDuration ?: audioDuration else minOf(videoDuration ?: audioDuration, audioDuration)
                audioPlayer.volume = edit.volumePercent / 100f * edit.fadeGain(videoPosition, audibleEnd)
                val position = edit.audioPosition(videoPosition, audioDuration)
                if (position == null) audioPlayer.pause()
                else {
                    if (abs(audioPlayer.currentPosition - position) > 120 || audioPlayer.playbackState == Player.STATE_ENDED) audioPlayer.seekTo(position)
                    audioPlayer.play()
                }
            } else audioPlayer.pause()
            delay(100)
        }
    }
    DisposableEffect(videoPlayer, audioPlayer, lifecycle) {
        val videoListener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying; if (!isPlaying) audioPlayer.pause() }
            override fun onPlayerError(error: PlaybackException) { onFailure("Video preview unavailable on this device."); audioPlayer.pause() }
        }
        val audioListener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) { onFailure("Selected audio cannot be previewed on this device."); videoPlayer.pause() }
        }
        videoPlayer.addListener(videoListener); audioPlayer.addListener(audioListener)
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) { videoPlayer.pause(); audioPlayer.pause() } }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer); videoPlayer.removeListener(videoListener); audioPlayer.removeListener(audioListener)
            videoPlayer.release(); audioPlayer.release()
        }
    }
    Column(modifier) {
        AndroidView(factory = { PlayerView(it).apply { player = videoPlayer; useController = false } },
            modifier = Modifier.fillMaxWidth().weight(1f), onRelease = { it.player = null })
        TextButton(enabled = enabled && video?.isFile == true && videoDuration != null && (edit == null || (audio?.isFile == true && audioDuration != null)) && failure == null,
            onClick = {
                if (playing) { videoPlayer.pause(); audioPlayer.pause() }
                else { videoPlayer.seekTo(0); audioPlayer.seekTo(0); videoPlayer.play() }
            }) { Text(if (playing) "Pause video preview" else "Preview video edits") }
        failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}
