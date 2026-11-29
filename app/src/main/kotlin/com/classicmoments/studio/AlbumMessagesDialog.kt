package com.classicmoments.studio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.classicmoments.albums.Album
import com.classicmoments.albums.AlbumMessages

@Composable
internal fun AlbumMessagesDialog(album: Album, enabled: Boolean, onDismiss: () -> Unit,
    onSave: (String?, String?) -> Unit) {
    var opening by rememberSaveable(album.id) { mutableStateOf(album.messages.opening.orEmpty()) }
    var closing by rememberSaveable(album.id) { mutableStateOf(album.messages.closing.orEmpty()) }
    val normalized = AlbumMessages(opening.trim().takeIf { it.isNotEmpty() }, closing.trim().takeIf { it.isNotEmpty() })
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Album messages") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Leave a message blank to use the default text. Changes apply when you save.")
            OutlinedTextField(value = opening, onValueChange = { if (it.length <= AlbumMessages.MAX_LENGTH) opening = it },
                enabled = enabled, label = { Text("Opening message") }, minLines = 2, maxLines = 4,
                supportingText = { Text("${opening.length}/${AlbumMessages.MAX_LENGTH}") })
            OutlinedTextField(value = closing, onValueChange = { if (it.length <= AlbumMessages.MAX_LENGTH) closing = it },
                enabled = enabled, label = { Text("Closing message") }, minLines = 2, maxLines = 4,
                supportingText = { Text("${closing.length}/${AlbumMessages.MAX_LENGTH}") })
            TextButton(enabled = enabled, onClick = { opening = ""; closing = "" }) { Text("Use default messages") }
        }
    }, confirmButton = { TextButton(enabled = enabled && normalized != album.messages,
        onClick = { onSave(normalized.opening, normalized.closing) }) { Text("Save messages") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}
