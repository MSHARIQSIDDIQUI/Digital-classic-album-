package com.classicmoments.studio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.classicmoments.albums.AlbumMedia
import java.io.File

/** Full-size viewing layer with optional tools overlaid, never sized by the tool panel. */
@Composable
internal fun FullscreenMediaViewer(media: AlbumMedia, file: File?, enabled: Boolean, isCover: Boolean,
    onClose: () -> Unit, onCover: () -> Unit, onRemove: () -> Unit, onEdit: () -> Unit,
    onTrim: () -> Unit = {}, onAudio: () -> Unit = {}, onExtractAudio: () -> Unit = {},
    items: List<AlbumMedia> = listOf(media), mediaFile: (AlbumMedia) -> File? = { file },
    onSelect: (AlbumMedia) -> Unit = {}, onHome: () -> Unit = onClose, onBackground: () -> Unit = {}, onCreative: () -> Unit = {}) {
    val missing = file?.isFile != true
    var controls by rememberSaveable(media.id) { mutableStateOf(missing) }
    var fillScreen by rememberSaveable(media.id) { mutableStateOf(true) }
    var removing by rememberSaveable(media.id) { mutableStateOf(false) }
    var failed by remember(media.id, file?.path) { mutableStateOf(false) }
    var panorama by rememberSaveable(media.id) { mutableStateOf(false) }
    var trimHelp by rememberSaveable(media.id) { mutableStateOf(false) }
    var zoomed by remember(media.id) { mutableStateOf(false) }
    var reset by remember(media.id) { mutableIntStateOf(0) }
    LaunchedEffect(missing) { if (missing) controls = true }
    Dialog(onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        AlbumImmersiveWindow(true)
        BackHandler(onBack = onClose)
        Surface(Modifier.fillMaxSize().testTag("single-photo-surface"), color = Color.Black) {
            Box(Modifier.fillMaxSize()) {
                SwipeMediaPager(items, media.id, Modifier.fillMaxSize().testTag("viewer-media-pager"),
                    enabled = !zoomed, onSelected = onSelect, onDrag = { controls = false }) { item, active, modifier ->
                    val source = mediaFile(item)
                    when {
                        source?.isFile != true -> {
                            LaunchedEffect(item.id, active) { if (active) controls = true }
                            Box(modifier, contentAlignment = Alignment.Center) {
                                if (!controls) Text("This private copy is missing. Remove it and import the original again.", Modifier.padding(24.dp), color = Color.White)
                            }
                        }
                        !active -> AsyncImage(model = source, contentDescription = null,
                            contentScale = if (fillScreen) ContentScale.Crop else ContentScale.Fit, modifier = modifier)
                        item.isVideo -> VideoPlayer(source, modifier, showControls = controls, fillScreen = fillScreen,
                            onFailure = { failed = true; controls = true })
                        else -> key(item.id, reset) {
                            ZoomableAlbumPhoto(item, source, modifier.testTag("single-photo-media"),
                                showControls = false, fillScreen = fillScreen,
                                onTap = { controls = !controls }, onLoadFailure = { failed = true; controls = true },
                                onZoomChanged = { zoomed = it })
                        }
                    }
                }
                if (controls) {
                    Surface(Modifier.align(if (media.isVideo) Alignment.TopCenter else Alignment.BottomCenter).fillMaxWidth()
                        .padding(top = if (media.isVideo) 56.dp else 0.dp).fillMaxHeight(0.60f)
                        .testTag("single-photo-controls"), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)) {
                        Column(Modifier.safeDrawingPadding().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(onClick = onClose) { Text("Close viewer") }
                                TextButton(onClick = { controls = false }) { Text("Hide controls") }
                            }
                            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Item ${items.indexOfFirst { it.id == media.id } + 1} of ${items.size} - swipe left/right to browse", style = MaterialTheme.typography.labelSmall)
                            Text(media.displayName, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                            if (missing) Text("This private copy is missing. Remove it and import the original again.", color = MaterialTheme.colorScheme.error)
                            Text(if (fillScreen) "Fill screen may crop edges. Choose Fit whole frame to see the entire image."
                                else if (media.isVideo) "Showing the whole video. Use playback controls below. Swipe to browse other memories."
                                else "Showing the whole image. Pinch to zoom or drag to inspect it.", style = MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(enabled = !missing && !failed, onClick = { fillScreen = !fillScreen }) {
                                    Text(if (fillScreen) "Fit whole frame" else "Fill screen")
                                }
                                if (!media.isVideo) TextButton(enabled = !missing && !failed, onClick = { reset++ }) { Text("Reset view") }
                            }
                            if (failed) Text("This media cannot be displayed. Try importing its original again.", color = MaterialTheme.colorScheme.error)
                            MediaExportActions(media, file, enabled)
                            OutlinedButton(onClick = onCreative, enabled = enabled && !missing,
                                modifier = Modifier.fillMaxWidth()) { Text("Creative Prompt Studio") }
                            if (!media.isVideo) OutlinedButton(onClick = { panorama = true }, enabled = enabled && !missing,
                                modifier = Modifier.fillMaxWidth().testTag("view-360-photo")) { Text("View 360 photo") }
                            if (!media.isVideo) OutlinedButton(onClick = onEdit, enabled = enabled && !missing && !failed,
                                modifier = Modifier.fillMaxWidth()) { Text("Edit photo") }
                            if (!media.isVideo) OutlinedButton(onClick = onBackground, enabled = enabled && !missing && !failed,
                                modifier = Modifier.fillMaxWidth()) { Text("Remove background") }
                            if (media.isVideo) {
                                OutlinedButton(onClick = onTrim, enabled = enabled && !missing, modifier = Modifier.fillMaxWidth()) { Text("Trim video") }
                                TextButton(onClick = { trimHelp = true }) { Text("How to trim") }
                                OutlinedButton(onClick = onAudio, enabled = enabled && !missing, modifier = Modifier.fillMaxWidth()) { Text("Video editor - captions & audio") }
                                OutlinedButton(onClick = onExtractAudio, enabled = enabled && !missing, modifier = Modifier.fillMaxWidth()) { Text("Extract audio") }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = onCover, enabled = enabled && !isCover && !missing && !failed) {
                                    Text(if (isCover) "Album cover" else "Use as cover")
                                }
                                TextButton(onClick = { removing = true }, enabled = enabled) { Text("Remove item") }
                            }
                            }
                        }
                    }
                } else Surface(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
                    TextButton(onClick = { controls = true }) { Text("Show controls", style = MaterialTheme.typography.labelMedium) }
                }
                Surface(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
                    TextButton(onClick = onHome, modifier = Modifier.testTag("viewer-home")) {
                        Text("Home", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        if (panorama && !media.isVideo && file != null && !missing) Panorama360Screen(media.id,file,
            onClose = { panorama = false },onHome = { panorama = false;onHome() })
        if (trimHelp) VideoTrimHelp(onDismiss = { trimHelp = false })
        if (removing) AlertDialog(onDismissRequest = { removing = false }, title = { Text("Remove this item?") },
            text = { Text("Only the album's private copy will be deleted. Your gallery original is unchanged.") },
            confirmButton = { TextButton(enabled = enabled, onClick = { removing = false; onRemove() }) { Text("Remove copy") } },
            dismissButton = { TextButton(onClick = { removing = false }) { Text("Cancel") } })
    }
}
