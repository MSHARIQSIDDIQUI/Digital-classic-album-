package com.classicmoments.studio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.classicmoments.albums.Album
import com.classicmoments.albums.AlbumMedia
import com.classicmoments.albums.AlbumMusic
import com.classicmoments.albums.AlbumTransition
import java.io.File

/** Manual story player. Page replacement disposes video before the next entrance transition. */
@Composable
internal fun AlbumPlayerScreen(
    album: Album,
    mediaFile: (AlbumMedia) -> File?,
    onClose: () -> Unit,
    musicFile: (AlbumMusic) -> File? = { null },
    awaitPhotoDelay: suspend (Long) -> Unit = { delay(it) },
    page: (@Composable (AlbumMedia, File?, Modifier) -> Unit)? = null,
    onHome: () -> Unit = onClose
) {
    var stage by rememberSaveable(album.id) { mutableStateOf("opening") }
    var direction by rememberSaveable(album.id) { mutableIntStateOf(1) }
    var currentId by rememberSaveable(album.id) { mutableStateOf(album.media.firstOrNull()?.id) }
    var autoAdvance by remember(album.id) { mutableStateOf(false) }
    var immersivePlaying by rememberSaveable(album.id) { mutableStateOf(false) }
    var controlsVisible by rememberSaveable(album.id) { mutableStateOf(true) }
    var autoHideArmed by remember(album.id) { mutableStateOf(false) }
    var fillScreen by rememberSaveable(album.id) { mutableStateOf(true) }
    val showControls = stage != "media" || controlsVisible
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val index = album.media.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
    val current = album.media.getOrNull(index)
    var zoomed by remember(current?.id) { mutableStateOf(false) }
    fun showAndPause() { autoHideArmed = false; controlsVisible = true; immersivePlaying = false; autoAdvance = false }
    fun hideAndPlay() { autoHideArmed = false; controlsVisible = false; immersivePlaying = true; autoAdvance = false }
    fun advance() {
        direction = 1
        if (index == album.media.lastIndex) { stage = "closing"; showAndPause() }
        else currentId = album.media[index + 1].id
    }
    LaunchedEffect(autoHideArmed, foreground, stage, currentId) {
        if (autoHideArmed && foreground && stage == "media") {
            delay(4000)
            hideAndPlay()
        }
    }
    fun revealTemporarily() { showAndPause(); autoHideArmed = true }
    // Keep selection by identity if the underlying list changes while this screen is restored.
    LaunchedEffect(current?.id) { currentId = current?.id }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) foreground = true
            else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                foreground = false; showAndPause()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(autoAdvance, immersivePlaying, foreground, stage, current?.id, album.photoDuration, album.media) {
        if (stage != "media" || current == null || current.isVideo) { autoAdvance = false; return@LaunchedEffect }
        if ((!autoAdvance && !immersivePlaying) || !foreground) return@LaunchedEffect
        awaitPhotoDelay(album.photoDuration.seconds * 1000L)
        if ((!autoAdvance && !immersivePlaying) || !foreground || stage != "media" || currentId != current.id) return@LaunchedEffect
        advance()
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AlbumPresentationTheme(album.theme) {
        AlbumImmersiveWindow(stage == "media")
        BackHandler(onBack = onClose)
        Surface(Modifier.fillMaxSize().testTag("album-player-surface")) {
          Box(Modifier.fillMaxSize()) {
            if (stage == "media" && current != null) {
                SwipeMediaPager(album.media, current.id, Modifier.fillMaxSize().testTag("album-media-pager"),
                    enabled = !zoomed, fadeProgrammatic = album.transition == AlbumTransition.FADE,
                    onSelected = { currentId = it.id },
                    onDrag = { autoAdvance = false; immersivePlaying = false; autoHideArmed = false; controlsVisible = false }) { item, active, contentModifier ->
                    val mediaModifier = contentModifier.testTag(if (active) "album-fullscreen-media" else "album-neighbor-media")
                        .pointerInput(item.id, active) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (active && !item.isVideo && event.changes.any { it.pressed }) { autoAdvance = false; immersivePlaying = false }
                                }
                            }
                        }
                    if (!active) AsyncImage(model = mediaFile(item), contentDescription = null,
                        contentScale = if (fillScreen) ContentScale.Crop else ContentScale.Fit, modifier = mediaModifier)
                    else if (page != null) page(item, mediaFile(item), mediaModifier)
                    else AlbumPlayerMedia(item, mediaFile(item), mediaModifier, controlsVisible, fillScreen,
                        onTap = { if (controlsVisible) hideAndPlay() else revealTemporarily() },
                        autoPlay = immersivePlaying && foreground && item.id == currentId,
                        onEnded = { if (immersivePlaying && foreground && stage == "media" && currentId == item.id) advance() },
                        onFailure = { showAndPause() }, onZoomChanged = { zoomed = it }, onManualPlay = { hideAndPlay() })
                }
            }
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Column(Modifier.fillMaxWidth().background(if (showControls) MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)
                  else androidx.compose.ui.graphics.Color.Transparent)) {
              if (showControls) {
                Row {
                    TextButton(onClick = onHome, modifier = Modifier.testTag("album-player-home")) { Text("Home") }
                    TextButton(onClick = onClose) { Text("Close album player") }
                }
                if (stage != "media") {
                    Text(album.title, style = MaterialTheme.typography.titleLarge, maxLines = 2)
                    Text("Theme: ${album.theme.label}", style = MaterialTheme.typography.labelSmall)
                }
                if (stage == "media" && autoHideArmed) TextButton(onClick = { autoHideArmed = false }) { Text("Keep controls visible") }
                if (stage == "media") Row {
                    TextButton(onClick = { hideAndPlay() }) { Text("Hide controls") }
                    TextButton(onClick = { fillScreen = !fillScreen }) { Text(if (fillScreen) "Fit whole frame" else "Fill screen") }
                }
              }
                if (current != null) album.music?.let { track ->
                    AlbumMusicControls(musicFile(track), allowed = !(stage == "media" && current.isVideo),
                        volumePercent = track.volumePercent, closing = stage == "closing", showControls = showControls)
                }
                    if (stage == "media" && showControls && current != null) {
                        Text("Item ${index + 1} of ${album.media.size}", style = MaterialTheme.typography.labelLarge)
                        Text("Swipe left/right to browse. Pinch back to 100% before changing pages.", style = MaterialTheme.typography.bodySmall)
                        if (!current.isVideo) TextButton(onClick = { autoAdvance = !autoAdvance }) {
                            Text(if (autoAdvance) "Pause photos" else "Play photos")
                        } else Text("Videos use manual controls.", style = MaterialTheme.typography.bodySmall)
                    }
              }
                if (current == null) {
                    Text("This album has no media yet.", Modifier.weight(1f))
                } else {
                    if (stage == "media") Spacer(Modifier.weight(1f)) else key(stage, current.id) {
                        AlbumPageMotion(album.transition, direction, Modifier.fillMaxWidth().weight(1f)) { contentModifier ->
                            when (stage) {
                                "opening" -> AlbumBookend(album, false, mediaFile, contentModifier)
                                "closing" -> AlbumBookend(album, true, mediaFile, contentModifier)
                                else -> Unit
                            }
                        }
                    }
                    if (showControls) Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (stage) {
                            "opening" -> Button(onClick = {
                                autoAdvance = false
                                direction = 1
                                currentId = album.media.first().id; stage = "media"; hideAndPlay()
                            }, modifier = Modifier.fillMaxWidth()) { Text("Begin album") }
                            "closing" -> {
                                OutlinedButton(onClick = {
                                    autoAdvance = false
                                    direction = -1
                                    currentId = album.media.last().id; stage = "media"
                                }, modifier = Modifier.weight(1f)) { Text("Previous") }
                                Button(onClick = {
                                    autoAdvance = false
                                    direction = -1
                                    currentId = album.media.first().id; stage = "opening"
                                }, modifier = Modifier.weight(1f)) { Text("Restart album") }
                            }
                            else -> {
                                OutlinedButton(onClick = {
                                    autoAdvance = false
                                    direction = -1
                                    if (index == 0) stage = "opening" else currentId = album.media[index - 1].id
                                }, modifier = Modifier.weight(1f)) { Text("Previous") }
                                Button(onClick = {
                                    autoAdvance = false
                                    direction = 1
                                    if (index == album.media.lastIndex) stage = "closing"
                                    else currentId = album.media[index + 1].id
                                }, modifier = Modifier.weight(1f)) { Text("Next") }
                            }
                        }
                    }
                }
            }
            if (!showControls) Surface(modifier = Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)) {
                TextButton(onClick = onHome, modifier = Modifier.testTag("album-player-home")) { Text("Home") }
            }
            if (!showControls) Surface(modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)) {
                TextButton(onClick = { revealTemporarily() }) { Text("Show controls") }
            }
          }
        }
        }
    }
}

@Composable
private fun AlbumBookend(album: Album, closing: Boolean, mediaFile: (AlbumMedia) -> File?, modifier: Modifier) {
    val cover = album.media.find { it.id == album.coverMediaId } ?: album.media.firstOrNull()
    var failed by remember(cover?.id) { mutableStateOf(false) }
    val file = cover?.let(mediaFile)
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (closing) "Until the next memory" else "A story to remember",
                style = MaterialTheme.typography.headlineSmall)
            HorizontalDivider(color = MaterialTheme.colorScheme.primary)
            Text(album.eventLabel, style = MaterialTheme.typography.titleMedium)
            if (!closing && cover != null && file?.isFile == true && !failed) {
                // A cover thumbnail never starts video playback.
                AsyncImage(model = file, contentDescription = "Opening cover: ${cover.displayName}",
                    contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(180.dp),
                    onError = { failed = true })
            }
            Text(if (closing) album.messages.closing ?: "Thank you for sharing these moments."
                else album.messages.opening ?: "${album.media.size} memories, one special story.",
                style = MaterialTheme.typography.bodyLarge)
            Text(if (closing) "Revisit your favorite moments whenever you like."
                else "Begin when you are ready. Move through each memory at your own pace.",
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AlbumPlayerMedia(media: AlbumMedia, file: File?, modifier: Modifier, showControls: Boolean,
    fillScreen: Boolean, onTap: () -> Unit, autoPlay: Boolean, onEnded: () -> Unit, onFailure: () -> Unit,
    onZoomChanged: (Boolean) -> Unit, onManualPlay: () -> Unit) {
    when {
        file == null || !file.isFile -> {
            LaunchedEffect(media.id, autoPlay) { if (autoPlay) onFailure() }
            Box(modifier, contentAlignment = Alignment.Center) {
                Text("This private copy is missing. You can continue to another item or import the original again.")
            }
        }
        media.isVideo -> VideoPlayer(file, modifier, showControls, fillScreen, overlayNavigation = true,
            autoPlay = autoPlay, onEnded = onEnded, onFailure = onFailure, onManualPlay = onManualPlay)
        else -> ZoomableAlbumPhoto(media, file, modifier, showControls, fillScreen, onTap, onTransform = onFailure, onZoomChanged = onZoomChanged)
    }
}

/** Only changes the dialog window; the underlying activity keeps its own system-bar state. */
@Composable
internal fun AlbumImmersiveWindow(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        val window = (view.parent as? DialogWindowProvider)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previousBehavior = controller?.systemBarsBehavior
        if (enabled) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (enabled) controller?.show(WindowInsetsCompat.Type.systemBars())
            previousBehavior?.let { controller?.systemBarsBehavior = it }
        }
    }
}
