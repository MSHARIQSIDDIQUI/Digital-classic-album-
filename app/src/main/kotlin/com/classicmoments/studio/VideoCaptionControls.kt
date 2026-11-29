package com.classicmoments.studio

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.*
import kotlin.math.roundToLong

@Composable
internal fun VideoCaptionControls(captions: List<VideoCaption>, durationMs: Long?, enabled: Boolean,
    onChange: (List<VideoCaption>) -> Unit, onDraft: (Boolean) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var start by rememberSaveable { mutableStateOf("0") }
    var end by rememberSaveable { mutableStateOf("3") }
    var position by rememberSaveable { mutableStateOf(CaptionPosition.BOTTOM.name) }
    var size by rememberSaveable { mutableStateOf(CaptionSize.MEDIUM.name) }
    var color by rememberSaveable { mutableStateOf(CaptionColor.WHITE.name) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var exactTimes by rememberSaveable { mutableStateOf(false) }
    var showStyle by rememberSaveable { mutableStateOf(false) }
    var timingTouched by rememberSaveable { mutableStateOf(false) }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(durationMs) {
        if (!timingTouched && editing == null && durationMs != null && durationMs > 0) {
            start = "0"; end = captionSeconds(minOf(3000L, durationMs))
        }
    }
    LaunchedEffect(text, editing) { onDraft(text.isNotBlank() || editing != null) }
    fun clear() { text = ""; editing = null; error = null }
    fun seconds(ms: Long) = captionSeconds(ms)
    Text("Timed captions", style = MaterialTheme.typography.titleMedium)
    Text("Write a caption, choose when it appears, then tap Add caption. You can add up to 8 captions that do not overlap.", style = MaterialTheme.typography.bodySmall)
    captions.forEachIndexed { i, caption ->
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text(caption.text); Text("${seconds(caption.startMs)} - ${seconds(caption.endMs)} s | ${caption.position.label}", style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(enabled = enabled, onClick = {
                        editing = i; timingTouched = true; text = caption.text; start = seconds(caption.startMs); end = seconds(caption.endMs)
                        position = caption.position.name; size = caption.size.name; color = caption.color.name; error = null
                    }) { Text("Edit caption ${i + 1}") }
                    TextButton(enabled = enabled, onClick = { onChange(captions.filterIndexed { index, _ -> index != i }); clear() }) { Text("Remove caption ${i + 1}") }
                }
            }
        }
    }
    OutlinedTextField(text, { if (it.length <= 120) { text = it; error = null } }, enabled = enabled,
        label = { Text("Caption text") }, placeholder = { Text("e.g. A day to remember") }, supportingText = { Text("Your words on the video - ${text.length}/120 characters") }, modifier = Modifier.fillMaxWidth().testTag("video-caption-text"))
    val duration = durationMs?.takeIf { it > 0 }
    if (duration != null) {
        val from = (VideoStudioEdit.secondsToMs(start) ?: 0L).coerceIn(0L, duration - 1)
        val to = (VideoStudioEdit.secondsToMs(end) ?: minOf(3000L, duration)).coerceIn(from + 1, duration)
        Text("Shows from ${seconds(from)} s to ${seconds(to)} s", style = MaterialTheme.typography.labelLarge)
        Text("Drag the two handles to choose the start and end.", style = MaterialTheme.typography.bodySmall)
        RangeSlider(value = (from.toDouble() / duration).toFloat()..(to.toDouble() / duration).toFloat(), enabled = enabled,
            onValueChange = { range ->
                val left = (range.start.toDouble() * duration).roundToLong().coerceIn(0, duration - 1)
                val right = (range.endInclusive.toDouble() * duration).roundToLong().coerceIn(left + 1, duration)
                start = seconds(left); end = seconds(right); timingTouched = true; error = null
            }, modifier = Modifier.fillMaxWidth().testTag("video-caption-range"))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = enabled, onClick = {
                start = "0"; end = seconds(minOf(3000L, duration)); timingTouched = true; error = null
            }) { Text("First 3 seconds") }
            OutlinedButton(enabled = enabled, onClick = {
                start = "0"; end = seconds(duration); timingTouched = true; error = null
            }) { Text("Whole video") }
        }
        Text("First 3 seconds automatically fits shorter videos.", style = MaterialTheme.typography.bodySmall)
    } else Text("Reading video length...", style = MaterialTheme.typography.bodySmall)
    TextButton(enabled = enabled, onClick = { exactTimes = !exactTimes }) { Text(if (exactTimes) "Hide exact times" else "Enter exact times") }
    if (exactTimes) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(start, { if (it.length <= 11) { start = it; timingTouched = true; error = null } }, enabled = enabled, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), label = { Text("Start seconds") },
            placeholder = { Text("e.g. 0.5") }, supportingText = { Text("When text appears") }, modifier = Modifier.weight(1f).testTag("video-caption-start"))
        OutlinedTextField(end, { if (it.length <= 11) { end = it; timingTouched = true; error = null } }, enabled = enabled, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), label = { Text("End seconds") },
            placeholder = { Text("e.g. 2.5") }, supportingText = { Text("When text disappears") }, modifier = Modifier.weight(1f).testTag("video-caption-end"))
    }
    TextButton(enabled = enabled, onClick = { showStyle = !showStyle }) { Text(if (showStyle) "Hide caption style" else "Change caption style") }
    if (showStyle) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CaptionPosition.entries.forEach { choice -> FilterChip(selected = choice.name == position, enabled = enabled, onClick = { position = choice.name }, label = { Text(choice.label) }) }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CaptionSize.entries.forEach { choice -> FilterChip(selected = choice.name == size, enabled = enabled, onClick = { size = choice.name }, label = { Text(choice.label) }) }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CaptionColor.entries.forEach { choice -> FilterChip(selected = choice.name == color, enabled = enabled, onClick = { color = choice.name }, label = { Text(choice.label) }) }
    }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    Row {
        TextButton(enabled = enabled && text.isNotBlank() && durationMs != null && (captions.size < 8 || editing != null), onClick = {
            try {
                val from = VideoStudioEdit.secondsToMs(start) ?: kotlin.error("Enter valid start seconds, such as 0 or 1.250.")
                val to = VideoStudioEdit.secondsToMs(end) ?: kotlin.error("Enter valid end seconds, such as 2 or 2.500.")
                val caption = VideoCaption(text.trim(), from, to, CaptionPosition.valueOf(position), CaptionSize.valueOf(size), CaptionColor.valueOf(color))
                val result = captions.filterIndexed { index, _ -> index != editing }.plus(caption).sortedBy { it.startMs }
                VideoStudioEdit(captions = result).validateDuration(requireNotNull(durationMs)); onChange(result); clear(); keyboard?.hide()
            } catch (failure: Exception) { error = failure.message ?: "Check caption times." }
        }) { Text(if (editing == null) "Add caption" else "Apply caption") }
        TextButton(enabled = enabled && (text.isNotEmpty() || editing != null), onClick = { clear() }) { Text("Clear caption draft") }
    }
}

private fun captionSeconds(ms: Long): String {
    val fraction = (ms % 1000).toString().padStart(3, '0').trimEnd('0')
    return (ms / 1000).toString() + if (fraction.isEmpty()) "" else ".$fraction"
}
