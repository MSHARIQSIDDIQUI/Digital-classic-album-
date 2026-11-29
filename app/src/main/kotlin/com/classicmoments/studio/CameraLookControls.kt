package com.classicmoments.studio

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.CameraLook

@Composable
internal fun CameraLookControls(selected: CameraLook, enabled: Boolean, compact: Boolean = false, onSelect: (CameraLook) -> Unit) {
    if (compact) {
        var expanded by rememberSaveable { mutableStateOf(false) }
        Box {
            FilledTonalButton(enabled = enabled, onClick = { expanded = true }) { Text("Photo look: ${selected.label}") }
            DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
                CameraLook.entries.forEach { look -> DropdownMenuItem(text = { Text(look.label) },
                    modifier = Modifier.testTag("camera-look-${look.name}"), onClick = { expanded = false; onSelect(look) }) }
            }
        }
        return
    }
    Text("Photo looks", style = MaterialTheme.typography.titleSmall)
    CameraLook.entries.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { look -> FilterChip(selected = selected == look, enabled = enabled, onClick = { onSelect(look) },
                label = { Text(look.label) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("camera-look-${look.name}")) }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    Text(if (selected == CameraLook.ORIGINAL) "Saves one original photo. Choose a look to preview its colour."
        else "Saves original + ${selected.label} copy. Filtered copy up to 2048 px; original resolution is kept.", style = MaterialTheme.typography.bodySmall)
}
