package com.classicmoments.studio

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.GeneratorGuide

@Composable
internal fun GeneratorGuidePanel(sourceVideo: Boolean, outputVideo: Boolean, referenceVideo: Boolean) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    Text("Required: ${GeneratorGuide.required(sourceVideo, outputVideo, referenceVideo)}", style = MaterialTheme.typography.titleSmall)
    Text("An app that can analyze a file may not be able to generate or edit it. A prompt cannot enable a missing capability. Check the exact mode before sharing.", style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide AI app options" else "Choose an AI app - free options first") }
    if (expanded) {
        GeneratorGuide.options(outputVideo).forEach { option ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(option.name, style = MaterialTheme.typography.titleMedium)
                    Text(option.capability, style = MaterialTheme.typography.bodyMedium)
                    Text(option.access, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(option.url))) }
                        catch (_: Exception) { message = "No browser is available. Open ${option.url} manually." }
                    }) { Text("Open ${option.name}") }
                }
            }
        }
        Text("Free allowances are not guaranteed or unlimited. Check current pricing and input support in your account. A post URL may be inaccessible; use your written description if needed. This app has not verified generation on your account.", style = MaterialTheme.typography.bodySmall)
        Text("Claude's standard chat is useful for prompt refinement, not direct photo/video generation. For video, use an actual video-generation or video-editing mode rather than an ordinary chat screen.", style = MaterialTheme.typography.bodySmall)
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}
