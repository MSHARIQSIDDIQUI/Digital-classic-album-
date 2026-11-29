package com.classicmoments.studio

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import coil3.compose.AsyncImage
import com.classicmoments.albums.AlbumMedia
import java.io.File
import kotlin.math.min
import kotlin.math.max
import kotlin.math.roundToInt

/** Viewing transform only: no source pixels or album metadata are changed. */
@Composable
internal fun ZoomableAlbumPhoto(media: AlbumMedia, file: File, modifier: Modifier, showControls: Boolean = true,
    fillScreen: Boolean = false, onTap: () -> Unit = {}, onTransform: () -> Unit = {}, onLoadFailure: () -> Unit = {}, onZoomChanged: (Boolean) -> Unit = {}) {
    val currentTap by rememberUpdatedState(onTap)
    val currentTransform by rememberUpdatedState(onTransform)
    val currentLoadFailure by rememberUpdatedState(onLoadFailure)
    val currentZoomChanged by rememberUpdatedState(onZoomChanged)
    key(media.id, file.path) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        var viewport by remember { mutableStateOf(Size.Zero) }
        var image by remember { mutableStateOf(Size.Zero) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(scale) { currentZoomChanged(scale > 1.01f) }
        val ready = image.width > 0 && image.height > 0 && !failed
        fun bounded(candidate: Offset, zoom: Float): Offset {
            if (!ready || viewport.width <= 0 || viewport.height <= 0) return Offset.Zero
            val fit = if (fillScreen) max(viewport.width / image.width, viewport.height / image.height)
                else min(viewport.width / image.width, viewport.height / image.height)
            val x = ((image.width * fit * zoom - viewport.width) / 2).coerceAtLeast(0f)
            val y = ((image.height * fit * zoom - viewport.height) / 2).coerceAtLeast(0f)
            return Offset(candidate.x.coerceIn(-x, x), candidate.y.coerceIn(-y, y))
        }
        fun zoomTo(value: Float) {
            scale = value.coerceIn(1f, 4f)
            offset = bounded(offset, scale)
        }
        LaunchedEffect(viewport, image, fillScreen) { offset = bounded(offset, scale) }
        Box(modifier) {
            Box(Modifier.fillMaxSize().clipToBounds()
                .testTag("photo-viewport")
                .semantics { stateDescription = "Zoom ${(scale * 100).roundToInt()}%" }
                .onSizeChanged { viewport = it.toSize() }
                .pointerInput(Unit) { detectTapGestures(onTap = { currentTap() }) }
                .pointerInput(ready, viewport, image, fillScreen) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.isConsumed }) break
                            if (ready && (event.changes.count { it.pressed } > 1 || scale > 1.01f)) {
                                val zoom = event.calculateZoom()
                                val pan = event.calculatePan()
                                if (zoom != 1f || pan != Offset.Zero) {
                                    currentTransform()
                                    scale = (scale * zoom).coerceIn(1f, 4f)
                                    offset = bounded(offset + pan, scale)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }) {
                AsyncImage(model = file, contentDescription = media.displayName,
                    contentScale = if (fillScreen) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale
                        translationX = offset.x; translationY = offset.y
                    },
                    onSuccess = {
                        image = Size(it.result.image.width.toFloat(), it.result.image.height.toFloat())
                        failed = false
                    }, onError = { failed = true; image = Size.Zero; scale = 1f; offset = Offset.Zero; currentLoadFailure() })
                if (failed) Text("This photo cannot be displayed. You can continue to another item.",
                    color = MaterialTheme.colorScheme.error)
            }
            if (showControls) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 80.dp)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))) {
            Text("Zoom: ${(scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { zoomTo(scale - 0.5f) }, enabled = ready && scale > 1f,
                    modifier = Modifier.weight(1f)) { Text("Zoom out") }
                TextButton(onClick = { zoomTo(scale + 0.5f) }, enabled = ready && scale < 4f,
                    modifier = Modifier.weight(1f)) { Text("Zoom in") }
                TextButton(onClick = { scale = 1f; offset = Offset.Zero },
                    enabled = ready && (scale != 1f || offset != Offset.Zero),
                    modifier = Modifier.weight(1f)) { Text("Reset view") }
            }
            }
            }
        }
    }
}
