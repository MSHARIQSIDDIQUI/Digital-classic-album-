package com.classicmoments.studio

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.PhotoEdits
import kotlin.math.min

@Composable
internal fun CropPositionPreview(bitmap: Bitmap, edits: PhotoEdits, enabled: Boolean, modifier: Modifier,
    onMove: (Float, Float) -> Unit, onFinish: () -> Unit) {
    var viewport by remember { mutableStateOf(Size.Zero) }
    val latestEdits by rememberUpdatedState(edits)
    val move by rememberUpdatedState(onMove)
    val finish by rememberUpdatedState(onFinish)
    Box(modifier.clipToBounds().onSizeChanged { viewport = it.toSize() }) {
        Image(bitmap.asImageBitmap(), "Full photo for crop positioning", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        Canvas(Modifier.fillMaxSize().testTag("crop-position-preview")
            .semantics { contentDescription = "Drag crop frame to choose the photo area" }
            .pointerInput(bitmap, edits.crop, viewport, enabled) {
                var positionX = latestEdits.cropX
                var positionY = latestEdits.cropY
                if (enabled) detectDragGestures(onDragStart = {
                    positionX = latestEdits.cropX; positionY = latestEdits.cropY
                }, onDragEnd = { finish() }, onDragCancel = { finish() }) { change, delta ->
                    change.consume()
                    val fit = min(viewport.width / bitmap.width, viewport.height / bitmap.height)
                    val bounds = latestEdits.cropBounds(bitmap.width, bitmap.height)
                    val travelX = (bitmap.width - bounds.width) * fit
                    val travelY = (bitmap.height - bounds.height) * fit
                    positionX = if (travelX > 0) (positionX + delta.x / travelX).coerceIn(0f, 1f) else 0.5f
                    positionY = if (travelY > 0) (positionY + delta.y / travelY).coerceIn(0f, 1f) else 0.5f
                    move(positionX, positionY)
                }
            }) {
            val fit = min(size.width / bitmap.width, size.height / bitmap.height)
            val bounds = edits.cropBounds(bitmap.width, bitmap.height)
            val left = (size.width - bitmap.width * fit) / 2 + bounds.left * fit
            val top = (size.height - bitmap.height * fit) / 2 + bounds.top * fit
            val right = left + bounds.width * fit
            val bottom = top + bounds.height * fit
            val shade = Color.Black.copy(alpha = 0.55f)
            drawRect(shade, size = Size(size.width, top.coerceAtLeast(0f)))
            drawRect(shade, Offset(0f, bottom), Size(size.width, (size.height - bottom).coerceAtLeast(0f)))
            drawRect(shade, Offset(0f, top), Size(left.coerceAtLeast(0f), bottom - top))
            drawRect(shade, Offset(right, top), Size((size.width - right).coerceAtLeast(0f), bottom - top))
            drawRect(Color.White, Offset(left, top), Size(right - left, bottom - top), style = Stroke(2.dp.toPx()))
        }
    }
}
