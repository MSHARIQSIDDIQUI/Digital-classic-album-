package com.classicmoments.studio

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun CameraAdjustmentControls(state: CameraInteractionState, enabled: Boolean,
    onZoom: (Float) -> Unit, onExposure: (Int) -> Unit, onFocusCentre: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val limits = state.limits
    fun ratio(value: Float) = String.format(Locale.ROOT, "%.1fx", value)
    FilledTonalButton(enabled = enabled, onClick = { open = true }, modifier = Modifier.testTag("camera-adjustments")) {
        Text("${ratio(state.zoom)} | Adjust")
    }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Camera adjustments") },
        text = { Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Tap the camera image to focus. Pinch it to zoom, or use these controls.")
            Text("Zoom: ${ratio(state.zoom)}", style = MaterialTheme.typography.titleMedium)
            if (limits.canZoom) Slider(state.zoom.coerceIn(limits.minZoom, limits.maxZoom), onZoom, enabled = enabled,
                valueRange = limits.minZoom..limits.maxZoom, modifier = Modifier.testTag("camera-zoom-slider"))
            else Text("Zoom adjustment is unavailable on this camera.")
            OutlinedButton(enabled = enabled && limits.canZoom, onClick = { onZoom(limits.resetZoom) }) {
                Text(if (limits.resetZoom == 1f) "1x reset" else "Reset zoom to ${ratio(limits.resetZoom)}")
            }
            Text("Brightness: " + String.format(Locale.ROOT, "%+.1f EV", state.exposure * limits.exposureStep), style = MaterialTheme.typography.titleMedium)
            if (limits.canExpose) {
                val width = limits.maxExposure.toLong() - limits.minExposure
                Slider(state.exposure.toFloat().coerceIn(limits.minExposure.toFloat(), limits.maxExposure.toFloat()),
                    { onExposure(it.roundToInt()) }, enabled = enabled, valueRange = limits.minExposure.toFloat()..limits.maxExposure.toFloat(),
                    steps = if (width <= 100) (width - 1).toInt().coerceAtLeast(0) else 0, modifier = Modifier.testTag("camera-exposure-slider"))
            } else Text("Exposure adjustment is unavailable on this camera.")
            OutlinedButton(enabled = enabled && limits.canExpose, onClick = { onExposure(limits.neutralExposure) }) { Text("Reset brightness") }
            OutlinedButton(enabled = enabled, onClick = onFocusCentre) { Text("Focus centre") }
            if (state.adjusting) Text("Applying camera settings...")
            state.feedback?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Text("Zoom and exposure affect the actual photo/video. Limits depend on the camera. Settings reset when the camera closes or changes.", style = MaterialTheme.typography.bodySmall)
        } }, confirmButton = { TextButton(onClick = { open = false }) { Text("Done") } })
}

@Composable
internal fun CameraFocusIndicator(mark: FocusMark?) {
    if (mark == null) return
    val color = when (mark.phase) { FocusPhase.SEARCHING -> Color(0xFFFFD36E); FocusPhase.READY -> Color(0xFF91D5A0)
        FocusPhase.UNCONFIRMED -> Color(0xFFFFAE91); FocusPhase.UNAVAILABLE -> Color.White }
    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val side = minOf(56.dp.toPx(), size.width, size.height)
            val x = (mark.x * size.width - side / 2).coerceIn(0f, (size.width - side).coerceAtLeast(0f))
            val y = (mark.y * size.height - side / 2).coerceIn(0f, (size.height - side).coerceAtLeast(0f))
            drawRoundRect(color, Offset(x, y), Size(side, side), CornerRadius(8.dp.toPx()), style = Stroke(2.dp.toPx()))
        }
        Surface(Modifier.align(Alignment.TopCenter).padding(4.dp), color = Color(0xBB111820), shape = MaterialTheme.shapes.small) {
            Text(mark.text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp).testTag("camera-focus-status"), color = Color.White,
                style = MaterialTheme.typography.labelMedium)
        }
    }
}
