package com.classicmoments.studio

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.classicmoments.albums.*
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun AlbumMovieScreen(album: Album, mediaFile: (AlbumMedia) -> File?, musicFile: (AlbumMusic) -> File?, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable(album.id) { mutableStateOf(ArrayList(album.media.map { it.id })) }
    var fade by rememberSaveable(album.id) { mutableStateOf(true) }
    var cinema by rememberSaveable(album.id) { mutableStateOf(true) }
    var templateName by rememberSaveable(album.id) { mutableStateOf(StoryTemplate.CLASSIC.name) }
    val template = StoryTemplate.entries.find { it.name == templateName } ?: StoryTemplate.CLASSIC
    var storyTitle by rememberSaveable(album.id) { mutableStateOf(album.title) }
    var storySubtitle by rememberSaveable(album.id) { mutableStateOf(album.eventLabel) }
    var storyClosing by rememberSaveable(album.id) { mutableStateOf(album.messages.closing?.take(120) ?: "Moments become memories.") }
    var photoMotion by rememberSaveable(album.id) { mutableStateOf(true) }
    var portrait by rememberSaveable(album.id) { mutableStateOf(true) }
    var useMusic by rememberSaveable(album.id) { mutableStateOf(album.music != null) }
    var resultName by rememberSaveable(album.id) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Int?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val result = resultName.takeIf { it.isNotEmpty() }?.let { AlbumMovieEngine.file(context, it) }?.takeIf { it.isFile }
    val chosen = album.media.filter { it.id in selected }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val activeJob by rememberUpdatedState(job)
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) activeJob?.cancel() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    Dialog(onDismissRequest = { job?.cancel(); onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val view = LocalView.current
        DisposableEffect(view, busy) {
            val previous = view.keepScreenOn
            if (busy) view.keepScreenOn = true
            onDispose { view.keepScreenOn = previous }
        }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Create album video", style = MaterialTheme.typography.headlineSmall)
                if (result != null) {
                    Text(if (cinema) "${template.label} ready. Play this exact MP4 preview, then save or share it before closing."
                        else "MP4 ready. Preview, then save or share before closing.")
                    Text("The result is temporary and is not added to your album.", style = MaterialTheme.typography.bodySmall)
                    VideoPlayer(result, Modifier.fillMaxWidth().weight(1f))
                    val media = AlbumMedia(result.nameWithoutExtension, "${album.title}.mp4", "video/mp4", result.name, result.length(), 0)
                    MediaExportActions(media, result, true)
                    TextButton(onClick = { resultName = ""; message = null }) { Text("Change selection / create another") }
                } else {
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            Text("Choose your presentation", style = MaterialTheme.typography.titleMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = cinema, enabled = !busy, onClick = { cinema = true }, label = { Text("Story templates") }, modifier = Modifier.weight(1f))
                                FilterChip(selected = !cinema, enabled = !busy, onClick = { cinema = false }, label = { Text("Simple sequence") }, modifier = Modifier.weight(1f))
                            }
                            if (cinema) {
                                Text("Choose a story style", style = MaterialTheme.typography.titleMedium)
                                StoryTemplate.entries.chunked(2).forEach { pair ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        pair.forEach { choice -> FilterChip(selected = template == choice, enabled = !busy,
                                            onClick = {
                                                val current = EventStory(storyTitle.ifBlank { album.title }, storySubtitle, storyClosing.ifBlank { template.draft(album).closing }, photoMotion, template)
                                                val next = choice.applyTo(current, album)
                                                // Preserve intentionally blank/edited fields; refresh only untouched suggestions.
                                                storySubtitle = next.subtitle
                                                if (storyClosing.isNotBlank()) storyClosing = next.closing
                                                templateName = choice.name
                                            }, label = { Text(choice.label) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("story-template-${choice.name}")) }
                                    }
                                }
                                Text(template.description)
                                Text("Use any style for any occasion. Your edited text is kept when switching styles.", style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(storyTitle, { if (it.length <= 80) storyTitle = it }, label = { Text("Opening title") }, placeholder = { Text("e.g. Our beautiful day") },
                                    enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("story-title"))
                                OutlinedTextField(storySubtitle, { if (it.length <= 120) storySubtitle = it }, label = { Text("Subtitle / occasion") }, placeholder = { Text("e.g. Celebrating together") },
                                    enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("story-subtitle"))
                                OutlinedTextField(storyClosing, { if (it.length <= 120) storyClosing = it }, label = { Text("Closing message") }, placeholder = { Text("e.g. Memories to treasure") },
                                    enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("story-closing"))
                                val cardStory = if (storyTitle.isNotBlank() && storyClosing.isNotBlank())
                                    EventStory(storyTitle.trim(), storySubtitle.trim(), storyClosing.trim(), photoMotion, template) else null
                                StoryCardPreview(cardStory, portrait)
                                Row { Switch(photoMotion, { photoMotion = it }, enabled = !busy); Text("Gentle photo movement", Modifier.padding(12.dp)) }
                                Text("Opening and closing cards last 3 seconds each. Photos gently move from a slightly inset frame to full size; complete photos stay visible. Videos retain their full length.", style = MaterialTheme.typography.bodySmall)
                            } else Text("Simple sequence combines selected memories with cuts or fades through black, without title cards or photo movement.")
                            Text("Photos use ${album.photoDuration.seconds} seconds each. Memories follow album order. Use Arrange media or save trimmed copies first to change order or length.")
                            Text("Whole frames fit within 720p portrait or landscape output, with black margins where needed. Create MP4 renders the exact preview used for saving/sharing.", style = MaterialTheme.typography.bodySmall)
                            Row { Switch(portrait, { portrait = it }, enabled = !busy); Text(if (portrait) "Portrait 720 x 1280" else "Landscape 1280 x 720", Modifier.padding(12.dp)) }
                            if (!cinema) Row { Switch(fade, { fade = it }, enabled = !busy); Text(if (fade) "Fade through black" else "Straight cuts", Modifier.padding(12.dp)) }
                            Row { Switch(useMusic, { useMusic = it }, enabled = !busy && album.music != null); Text("Use album music", Modifier.padding(12.dp)) }
                            Text(if (useMusic && album.music != null) "Album music loops at ${album.music?.volumePercent ?: 0}% until the movie ends.${if (cinema) " A one-second fade softens the start and finish." else ""} Clip sound is removed in this new MP4."
                                else "Export is silent. Add album music on the album page to include a soundtrack. Original videos keep their sound.")
                            Text("Keep this screen open while rendering. Backgrounding or leaving cancels unfinished work. Output limit: 500 MB; choose fewer/shorter clips if needed.", style = MaterialTheme.typography.bodySmall)
                            Row {
                                TextButton(enabled = !busy, onClick = { selected = ArrayList(album.media.map { it.id }) }) { Text("Select all") }
                                TextButton(enabled = !busy, onClick = { selected = arrayListOf() }) { Text("Clear selection") }
                            }
                            Text("${chosen.size} memories selected")
                        }
                        items(album.media, key = { it.id }) { media ->
                            val checked = media.id in selected
                            Row(Modifier.fillMaxWidth().toggleable(checked, enabled = !busy, role = Role.Checkbox) { checkedNow ->
                                selected = ArrayList(selected).apply { if (checkedNow) add(media.id) else remove(media.id) }
                            }.padding(vertical = 8.dp)) {
                                Checkbox(checked, null)
                                Text("${if (media.isVideo) "Video" else "Photo"}: ${media.displayName}", Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                    if (resultName.isNotEmpty()) Text("Temporary result is unavailable. Create the video again.")
                    if (busy) {
                        Text(progress?.let { "Rendering $it%" } ?: "Preparing album video...")
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    message?.let { Text(it) }
                    Button(enabled = !busy && chosen.isNotEmpty() && (!cinema || (storyTitle.isNotBlank() && storyClosing.isNotBlank())), modifier = Modifier.fillMaxWidth(), onClick = {
                        val snapshot = chosen.toList()
                        val selectedMusic = if (useMusic) album.music else null
                        val story = if (cinema) EventStory(storyTitle.trim(), storySubtitle.trim(), storyClosing.trim(), photoMotion, template) else null
                        busy = true; progress = null; message = null
                        job = scope.launch {
                            var generated: File? = null
                            var accepted = false
                            try {
                                val files = snapshot.map { it to (mediaFile(it) ?: error("A selected private copy is missing.")) }
                                val track = selectedMusic?.let { musicFile(it) ?: error("Album music is missing. Replace it or turn music off.") }
                                val output = AlbumMovieEngine.export(context.applicationContext, files, album.photoDuration.seconds * 1000L,
                                    track, selectedMusic?.volumePercent ?: 0, fade, portrait, story) { progress = it }.also { generated = it }
                                resultName = output.name; accepted = true
                            } catch (error: CancellationException) { message = "Rendering canceled. Your album is unchanged."; throw error }
                            catch (_: OutOfMemoryError) { message = "Not enough memory. Select fewer files and try again." }
                            catch (error: Exception) { message = "Could not create MP4. Check storage and try a shorter selection of supported media. " + (error.message ?: "") }
                            finally {
                                if (!accepted) withContext(NonCancellable + Dispatchers.IO) { generated?.delete() }
                                busy = false
                            }
                        }
                    }) { Text("Create MP4") }
                }
                TextButton(onClick = { job?.cancel(); onClose() }) { Text(if (busy) "Cancel and close" else "Close video creator") }
            }
        }
    }
}
