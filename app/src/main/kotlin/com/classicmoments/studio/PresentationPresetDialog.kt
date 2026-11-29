package com.classicmoments.studio

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.classicmoments.albums.*

@Composable
internal fun PresentationPresetDialog(album: Album, enabled: Boolean, onDismiss: () -> Unit,
    onApply: (PresentationPreset) -> Unit) {
    var selectedId by rememberSaveable(album.id) {
        mutableStateOf(PresentationPreset.entries.firstOrNull { it.matches(album) }?.storageId)
    }
    var replay by remember { mutableIntStateOf(0) }
    val selected = PresentationPreset.entries.firstOrNull { it.storageId == selectedId }
    val previewTheme = selected?.theme ?: album.theme
    val previewTransition = selected?.transition ?: album.transition
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BackHandler(onBack = onDismiss)
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Presentation presets", style = MaterialTheme.typography.headlineSmall)
                Text("Preview first. Apply changes the theme and page transition together.")
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (selected == null) Text("Current style: Custom")
                    PresentationPreset.entries.forEach { preset ->
                        Row(Modifier.fillMaxWidth().selectable(selected = selected == preset, enabled = enabled,
                            role = Role.RadioButton, onClick = { selectedId = preset.storageId }).padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            RadioButton(selected = selected == preset, onClick = null)
                            Column {
                                Text(preset.label, style = MaterialTheme.typography.titleMedium)
                                Text("${preset.theme.label} / ${preset.transition.label}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Text("Preview only — no changes saved", style = MaterialTheme.typography.labelLarge)
                    AlbumPresentationTheme(previewTheme) {
                        Surface(Modifier.fillMaxWidth().height(200.dp),
                            color = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface,
                            border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary)) {
                            key(selectedId, replay) {
                                AlbumPageMotion(previewTransition, 1, Modifier.fillMaxSize()) { modifier ->
                                    Column(modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(album.title, style = MaterialTheme.typography.titleLarge, maxLines = 2)
                                        Text(album.eventLabel, style = MaterialTheme.typography.bodyMedium)
                                        HorizontalDivider(color = MaterialTheme.colorScheme.primary)
                                        Text("Preview: ${previewTheme.label} / ${previewTransition.label}")
                                    }
                                }
                            }
                        }
                    }
                    TextButton(enabled = enabled, onClick = { replay++ }) { Text("Replay preview") }
                    Text("Your photos, videos, cover, messages and music stay unchanged.", style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                    Button(enabled = enabled && selected != null && !selected.matches(album),
                        onClick = { selected?.let(onApply) }, modifier = Modifier.weight(1f)) { Text("Apply preset") }
                }
            }
        }
    }
}
