package com.classicmoments.studio

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.classicmoments.albums.EventStory
import kotlinx.coroutines.*

/** A bounded still-card preview from the same renderer used by the MP4 exporter. */
@Composable
internal fun StoryCardPreview(story: EventStory?, portrait: Boolean) {
    var closing by rememberSaveable { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = !closing, onClick = { closing = false }, label = { Text("Opening preview") })
        FilterChip(selected = closing, onClick = { closing = true }, label = { Text("Closing preview") })
    }
    val preview by produceState<Bitmap?>(null, story, closing, portrait) {
        value = null
        if (story != null) {
            delay(180) // Avoid a full native text layout on every keystroke.
            var produced: Bitmap? = null; var accepted = false
            try {
                val image = withContext(Dispatchers.Default) { StoryTitleRenderer.render(story, closing, portrait, 480).also { produced = it } }
                currentCoroutineContext().ensureActive(); value = image; accepted = true
            } catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { value = null }
            catch (_: OutOfMemoryError) { value = null }
            finally { if (!accepted) produced?.recycle() }
        }
    }
    val image = preview
    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
        if (image != null && story != null) Image(remember(image) { image.asImageBitmap() },
            contentDescription = "${if (closing) "Closing" else "Opening"} card preview for ${story.template.label}",
            contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        else Text(if (story == null) "Add an opening title and closing message to preview the card." else "Preparing card preview...",
            style = MaterialTheme.typography.bodySmall)
    }
    // Completed bounded UI bitmaps follow Compose/GC ownership; never recycle a bitmap still being drawn.
    Text("Still title-card preview. Create MP4 to check the complete moving story and sound.", style = MaterialTheme.typography.bodySmall)
}
