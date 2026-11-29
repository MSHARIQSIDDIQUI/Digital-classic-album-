package com.classicmoments.studio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun VideoTrimHelp(onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text("How to trim a video") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("1. Open Trim video. Move Start to where you want the clip to begin.")
            Text("2. Move End to where it should finish. Keep at least 0.5 seconds between Start and End.")
            Text("3. Tap Preview selection to watch and listen to the chosen part. Adjust the sliders if needed.")
            Text("4. Tap Save trimmed copy and keep the app open until export finishes. Find the new video in the same album.")
            Text("Your original video stays unchanged. Reset selection restores the full range; Cancel export stops an export before the final save.")
            Text("Save button disabled? Shorten the selection by moving Start forward or End backward.", style = MaterialTheme.typography.bodySmall)
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } })
}
