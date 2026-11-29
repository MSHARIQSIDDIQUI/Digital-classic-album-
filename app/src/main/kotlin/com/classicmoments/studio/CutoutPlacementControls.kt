package com.classicmoments.studio

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.classicmoments.albums.*
import kotlin.math.roundToInt

@Composable
internal fun CutoutPlacementControls(settings: PhotoCutout, enabled: Boolean, change: (PhotoCutout) -> Unit) {
    Text("Cutout placement", style = MaterialTheme.typography.titleSmall)
    Text("Cutout size: ${(settings.placement.scale * 100).roundToInt()}%")
    Slider(settings.placement.scale, { change(settings.copy(placement = settings.placement.copy(scale = it))) }, enabled = enabled,
        valueRange = 0.2f..2f, modifier = Modifier.testTag("cutout-scale").semantics { contentDescription = "Cutout size" })
    Text("Cutout horizontal position")
    Slider(settings.placement.x, { change(settings.copy(placement = settings.placement.copy(x = it))) }, enabled = enabled,
        valueRange = -1f..1f, modifier = Modifier.testTag("cutout-x").semantics { contentDescription = "Cutout horizontal position" })
    Text("Cutout vertical position")
    Slider(settings.placement.y, { change(settings.copy(placement = settings.placement.copy(y = it))) }, enabled = enabled,
        valueRange = -1f..1f, modifier = Modifier.testTag("cutout-y").semantics { contentDescription = "Cutout vertical position" })
    TextButton(enabled = enabled, onClick = { change(settings.copy(placement = CutoutPlacement())) }) { Text("Reset cutout placement") }
    if (settings.backgroundImageFileName != null) {
        Text("Background framing", style = MaterialTheme.typography.titleSmall)
        Text("Background zoom: ${(settings.backdrop.zoom * 100).roundToInt()}%")
        Slider(settings.backdrop.zoom, { change(settings.copy(backdrop = settings.backdrop.copy(zoom = it))) }, enabled = enabled,
            valueRange = 1f..3f, modifier = Modifier.testTag("backdrop-zoom").semantics { contentDescription = "Background zoom" })
        Text("Background horizontal position")
        Slider(settings.backdrop.x, { change(settings.copy(backdrop = settings.backdrop.copy(x = it))) }, enabled = enabled,
            valueRange = -1f..1f, modifier = Modifier.testTag("backdrop-x").semantics { contentDescription = "Background horizontal position" })
        Text("Background vertical position")
        Slider(settings.backdrop.y, { change(settings.copy(backdrop = settings.backdrop.copy(y = it))) }, enabled = enabled,
            valueRange = -1f..1f, modifier = Modifier.testTag("backdrop-y").semantics { contentDescription = "Background vertical position" })
        Text("The background fills the frame. Zoom in to allow more panning; cropped edges stay outside the frame.", style = MaterialTheme.typography.bodySmall)
        TextButton(enabled = enabled, onClick = { change(settings.copy(backdrop = CutoutBackdrop())) }) { Text("Reset background framing") }
    }
}
