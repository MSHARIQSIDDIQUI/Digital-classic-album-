package com.classicmoments.studio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File
import java.util.Locale
import kotlin.math.roundToLong

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun VideoTrimScreen(media: AlbumMedia, file: File?, mediaCount: Int, busy: Boolean,
    progress: Int?, canCancel: Boolean, error: String?, onSave: (VideoTrim) -> Boolean,
    onCancel: () -> Unit, onRetry: () -> Unit, onClose: () -> Unit) {
    var duration by remember(file?.path) { mutableStateOf<Long?>(null) }
    var loadError by remember(file?.path) { mutableStateOf<String?>(null) }
    var start by rememberSaveable(media.id) { mutableLongStateOf(0L) }
    var end by rememberSaveable(media.id) { mutableLongStateOf(0L) }
    var submitted by rememberSaveable(media.id) { mutableStateOf(false) }
    val initialCount by rememberSaveable(media.id) { mutableIntStateOf(mediaCount) }
    var previewing by remember { mutableStateOf(false) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var trimHelp by rememberSaveable(media.id) { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val player = remember(file?.path) { ExoPlayer.Builder(context).build().apply {
        setAudioAttributes(androidx.media3.common.AudioAttributes.DEFAULT, true)
        setHandleAudioBecomingNoisy(true)
    } }
    LaunchedEffect(file?.path) {
        try {
            val length = withContext(Dispatchers.IO) { VideoTrimEngine.duration(file ?: throw java.io.IOException()) }
            require(length >= VideoTrim.MIN_DURATION_MS)
            duration = length
            if (end == 0L) end = length
            if (end > length || start > end - VideoTrim.MIN_DURATION_MS) { start = 0L; end = length }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) { loadError = "This video cannot be trimmed. Your source is unchanged." }
    }
    LaunchedEffect(start, end, busy, duration) {
        player.pause(); previewing = false; previewError = null
        if (busy) player.stop()
        if (!busy && file != null && duration != null && end > start) {
            delay(150)
            player.setMediaItem(VideoTrimEngine.item(file, VideoTrim(start, end)))
            player.prepare()
        }
    }
    LaunchedEffect(mediaCount, busy) {
        if (submitted && !busy) {
            if (mediaCount > initialCount) onClose() else submitted = false
        }
    }
    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { previewing = isPlaying }
            override fun onPlayerError(error: PlaybackException) { previewError = "Preview unavailable on this device." }
        }
        player.addListener(listener)
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) player.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); player.removeListener(listener); player.release() }
    }
    val editable = !busy && !submitted && duration != null && loadError == null
    fun time(ms: Long) = String.format(Locale.ROOT, "%.2f s", ms / 1000.0)
    Dialog(onDismissRequest = { if (!busy) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Trim video", style = MaterialTheme.typography.headlineSmall)
                    TextButton(enabled = !busy, onClick = onClose) { Text("Close trimmer") }
                }
                AndroidView(factory = { PlayerView(it).apply { this.player = player; useController = true } },
                    modifier = Modifier.fillMaxWidth().weight(1f), update = { it.useController = !busy }, onRelease = { it.player = null })
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                    TextButton(enabled = !busy, onClick = { player.pause(); trimHelp = true }) { Text("How to trim") }
                    Text("Choose at least 0.5 seconds. Export creates a separate MP4 in this album. Keep the app open until finished.", style = MaterialTheme.typography.bodySmall)
                    (loadError ?: error ?: previewError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (error != null) TextButton(enabled = !busy, onClick = onRetry) { Text("Retry loading") }
                    duration?.let { length ->
                        Text("Start: ${time(start)}")
                        Slider(start.toFloat(), onValueChange = { start = it.roundToLong().coerceIn(0, end - VideoTrim.MIN_DURATION_MS) },
                            enabled = editable && end > VideoTrim.MIN_DURATION_MS,
                            valueRange = 0f..(length - VideoTrim.MIN_DURATION_MS).toFloat().coerceAtLeast(1f), modifier = Modifier.testTag("trim-start"))
                        Text("End: ${time(end)}")
                        Slider(end.toFloat(), onValueChange = { end = it.roundToLong().coerceIn(start + VideoTrim.MIN_DURATION_MS, length) },
                            enabled = editable && length > VideoTrim.MIN_DURATION_MS,
                            valueRange = VideoTrim.MIN_DURATION_MS.toFloat()..length.toFloat().coerceAtLeast(VideoTrim.MIN_DURATION_MS + 1f), modifier = Modifier.testTag("trim-end"))
                        Text("Selected: ${time(end - start)} / ${time(length)}")
                        Row {
                            TextButton(enabled = editable && previewError == null, onClick = {
                                if (previewing) player.pause() else {
                                    player.setMediaItem(VideoTrimEngine.item(file!!, VideoTrim(start, end)))
                                    player.prepare(); player.play()
                                }
                            }) { Text(if (previewing) "Pause preview" else "Preview selection") }
                            TextButton(enabled = editable, onClick = { start = 0; end = length }) { Text("Reset selection") }
                        }
                    }
                }
                if (busy) {
                    Text(if (canCancel) progress?.let { "Exporting: $it%" } ?: "Preparing export…" else "Saving to album…")
                    if (progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else LinearProgressIndicator(progress = { progress / 100f }, modifier = Modifier.fillMaxWidth())
                    TextButton(enabled = canCancel, onClick = onCancel) { Text("Cancel export") }
                }
                Button(enabled = editable && error == null && (start > 0 || end < (duration ?: 0)),
                    modifier = Modifier.fillMaxWidth(), onClick = { player.pause(); submitted = onSave(VideoTrim(start, end)) }) { Text("Save trimmed copy") }
            }
        }
        if (trimHelp) VideoTrimHelp(onDismiss = { trimHelp = false })
    }
}
