package com.classicmoments.studio

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.*
import kotlin.math.*

internal enum class BeautyInteraction { RETOUCH, SAMPLE, MOVE }

@Composable
internal fun BeautyRetouchPreview(bitmap: Bitmap, zoom: Float, centreX: Float, centreY: Float,
    radius: Float, cursor: BeautyPoint, sample: BeautyPoint?, mode: BeautyInteraction, enabled: Boolean,
    modifier: Modifier, onCentre: (Float, Float) -> Unit, onCursor: (BeautyPoint) -> Unit,
    onSample: (BeautyPoint) -> Unit, onStroke: (List<BeautyPoint>) -> Unit) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var path by remember { mutableStateOf<List<BeautyPoint>>(emptyList()) }
    val strokeCallback by rememberUpdatedState(onStroke); val sampleCallback by rememberUpdatedState(onSample)
    val cursorCallback by rememberUpdatedState(onCursor); val centreCallback by rememberUpdatedState(onCentre)
    val mapping = if (viewport.width > 0 && viewport.height > 0) BeautyViewport(bitmap.width, bitmap.height,
        viewport.width.toFloat(), viewport.height.toFloat(), zoom, centreX, centreY) else null
    val latestMapping by rememberUpdatedState(mapping)
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    Canvas(modifier.clipToBounds().onSizeChanged { viewport = it }.testTag("beauty-preview")
        .semantics { contentDescription = "Retouch photo. Use the precision point controls below as an alternative to touch." }
        .pointerInput(viewport, zoom, mode, enabled, bitmap.width, bitmap.height) {
            val view = latestMapping ?: return@pointerInput
            if (!enabled) return@pointerInput
            if (mode == BeautyInteraction.MOVE) {
                var x = centreX; var y = centreY
                detectDragGestures(onDragStart = {
                    x = latestMapping?.centreX ?: .5f; y = latestMapping?.centreY ?: .5f
                }) { change, delta ->
                    change.consume(); x = (x-delta.x/(view.imageWidth*view.scale)).coerceIn(0f,1f)
                    y = (y-delta.y/(view.imageHeight*view.scale)).coerceIn(0f,1f); centreCallback(x,y)
                }
            } else awaitEachGesture {
                val view = latestMapping ?: return@awaitEachGesture
                val down = awaitFirstDown(); down.consume()
                val points = mutableListOf<BeautyPoint>(); var cancelled = false
                fun add(position: Offset): Boolean {
                    val p = view.point(position.x, position.y) ?: return false
                    cursorCallback(p)
                    if (points.lastOrNull() != p) points += p
                    if (points.size > 128) { val compact = points.filterIndexed { i, _ -> i % 2 == 0 || i == points.lastIndex }; points.clear(); points.addAll(compact) }
                    path = points.toList(); return true
                }
                try {
                    if (!add(down.position)) return@awaitEachGesture
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.changes.size != 1) { cancelled = true; break }
                        val change = event.changes.first()
                        if (change.isConsumed) { cancelled = true; break }
                        if (!add(change.position)) { cancelled = true; break }; change.consume()
                        if (!change.pressed) break
                    }
                    if (!cancelled && points.isNotEmpty()) {
                        if (mode == BeautyInteraction.SAMPLE) sampleCallback(points.last())
                        else {
                            val bounded = if (points.size <= BeautyStroke.MAX_POINTS) points else (0 until BeautyStroke.MAX_POINTS).map {
                                points[(it.toFloat()*(points.size-1)/(BeautyStroke.MAX_POINTS-1)).roundToInt()]
                            }
                            strokeCallback(bounded)
                        }
                    }
                } finally { path = emptyList() }
            }
        }) {
        val view = mapping ?: return@Canvas
        drawRect(Color(0xFF111820))
        withTransform({ translate(view.left, view.top); scale(view.scale, view.scale, Offset.Zero) }) { drawImage(image) }
        fun position(point: BeautyPoint) = Offset(view.left + point.x/10000f*bitmap.width*view.scale,
            view.top + point.y/10000f*bitmap.height*view.scale)
        val brush = min(bitmap.width, bitmap.height)*radius*view.scale
        sample?.let { drawCircle(Color(0xFF83E5B0), 7.dp.toPx(), position(it), style = Stroke(2.dp.toPx())) }
        val p = position(path.lastOrNull() ?: cursor)
        drawCircle(Color.White, brush, p, style = Stroke(1.5.dp.toPx()))
        drawLine(Color.White, p-Offset(5.dp.toPx(),0f), p+Offset(5.dp.toPx(),0f), 1.dp.toPx())
        drawLine(Color.White, p-Offset(0f,5.dp.toPx()), p+Offset(0f,5.dp.toPx()), 1.dp.toPx())
        path.zipWithNext().forEach { (a,b) -> drawLine(Color.White.copy(alpha=.45f), position(a), position(b), 2.dp.toPx()) }
    }
}
